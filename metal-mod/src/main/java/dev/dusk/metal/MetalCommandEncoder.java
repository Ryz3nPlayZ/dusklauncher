package dev.dusk.metal;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.GpuFence;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuQuery;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.Supplier;

/**
 * Records into one native command buffer per submit. Work that must wait for the GPU (releasing objects, readback
 * callbacks, recycling staging memory) is tagged with the submit it belongs to and run once that submit completes.
 * Adapted from mine2metal's encoder (MIT, see NOTICE) for the 1.21.11 blaze3d API.
 */
final class MetalCommandEncoder implements CommandEncoder {
	private static final int MAX_FRAMES_IN_FLIGHT = 3;
	private static final long STAGING_CHUNK = 4L << 20;

	final long ctx;
	private final boolean labels;
	private final ArrayDeque<Deferred> deferred = new ArrayDeque<>();
	private long recordingIndex = 1L;
	private long cachedCompleted;
	private final ArrayDeque<Long> frameEnds = new ArrayDeque<>();
	private long gpuErrorsSeen;
	private final List<String> gpuErrors = new ArrayList<>();
	private boolean warnedPartialClear;
	private boolean inRenderPass;
	private final Map<MetalTexture, PendingClear> pendingClears = new IdentityHashMap<>();
	private final LinkedHashMap<TexelView, Long> texelViews = new LinkedHashMap<>(256, 0.75F, true);
	private static final int MAX_TEXEL_VIEWS = 512;

	// Staging: a bump allocator over shared buffers; a used-up chunk goes back to the pool once the GPU has read it.
	private final ArrayDeque<Chunk> freeChunks = new ArrayDeque<>();
	private @Nullable Chunk chunk;
	private long chunkOffset;

	/** Set once by the device right after it builds the encoder. */
	MetalDevice device;

	MetalCommandEncoder(long ctx, boolean labels) {
		this.ctx = ctx;
		this.labels = labels;
	}

	long recordingIndex() {
		return this.recordingIndex;
	}

	void releaseAfterGpu(long handle) {
		this.afterGpu(() -> MetalNative.resourceRelease(this.ctx, handle));
	}

	void afterGpu(Runnable action) {
		this.deferred.add(new Deferred(this.recordingIndex, action));
	}

	/** Ends the frame: commits, keeps at most a few frames in flight, runs finished work, reports GPU errors. */
	void endFrame() {
		this.retireChunk();
		this.commit();
		this.frameEnds.add(this.recordingIndex - 1L);
		while (this.frameEnds.size() >= MAX_FRAMES_IN_FLIGHT) {
			MetalNative.contextWait(this.ctx, this.frameEnds.poll());
		}
		this.runCompleted();
		this.checkGpuErrors();
	}

	private void checkGpuErrors() {
		long count = MetalNative.contextErrorCount(this.ctx);
		if (count == this.gpuErrorsSeen) {
			return;
		}
		this.gpuErrorsSeen = count;
		MetalNative.GpuErrors errors = MetalNative.contextTakeErrors(this.ctx);
		for (String message : errors.messages()) {
			DuskMetal.LOGGER.error("Metal: {}", message);
		}
		this.gpuErrors.addAll(errors.messages());
		if (this.gpuErrors.size() > 64) {
			this.gpuErrors.subList(0, this.gpuErrors.size() - 64).clear();
		}
		if (errors.deviceLost()) {
			throw new IllegalStateException("The Metal device was lost: " + String.join("; ", errors.messages()));
		}
	}

	List<String> takeGpuErrors() {
		List<String> messages = List.copyOf(this.gpuErrors);
		this.gpuErrors.clear();
		return messages;
	}

	private void commit() {
		this.flushPendingClears();
		this.recordingIndex = MetalNative.contextCommit(this.ctx) + 1;
	}

	private void runCompleted() {
		long completed = MetalNative.contextCompleted(this.ctx);
		this.cachedCompleted = completed;
		while (!this.deferred.isEmpty() && this.deferred.peek().index() <= completed) {
			this.deferred.poll().action().run();
		}
	}

	boolean isBufferIdle(MetalBuffer buffer) {
		if (buffer.isIdle(this.cachedCompleted)) {
			return true;
		}
		this.cachedCompleted = MetalNative.contextCompleted(this.ctx);
		return buffer.isIdle(this.cachedCompleted);
	}

	boolean isBufferReadableOnCpu(MetalBuffer buffer) {
		if (buffer.isReadableOnCpu(this.cachedCompleted)) {
			return true;
		}
		this.cachedCompleted = MetalNative.contextCompleted(this.ctx);
		return buffer.isReadableOnCpu(this.cachedCompleted);
	}

	/** Waits until every GPU write to the buffer recorded so far has landed. */
	void waitUntilReadable(MetalBuffer buffer) {
		if (this.isBufferReadableOnCpu(buffer)) {
			return;
		}
		long target = this.recordingIndex;
		this.commit();
		MetalNative.contextWait(this.ctx, target);
		this.runCompleted();
	}

	void close() {
		this.retireChunk();
		this.commit();
		MetalNative.contextWait(this.ctx, this.recordingIndex - 1);
		this.runCompleted();
		for (Chunk c : this.freeChunks) {
			MetalNative.resourceRelease(this.ctx, c.handle());
		}
		this.freeChunks.clear();
	}

	// ---- staging ----

	private record Chunk(long handle, long address, long size) {
	}

	private record Staging(long handle, long offset, long address) {
	}

	private Staging stage(long size, long alignment) {
		long offset = this.chunk == null ? 0L : (this.chunkOffset + alignment - 1) / alignment * alignment;
		if (this.chunk == null || offset + size > this.chunk.size()) {
			this.retireChunk();
			Chunk next = null;
			for (Iterator<Chunk> it = this.freeChunks.iterator(); it.hasNext(); ) {
				Chunk c = it.next();
				if (c.size() >= size) {
					it.remove();
					next = c;
					break;
				}
			}
			if (next == null) {
				long chunkSize = Math.max(STAGING_CHUNK, (size + 0xFFFFL) & ~0xFFFFL);
				long handle = MetalNative.bufferCreate(this.ctx, chunkSize);
				next = new Chunk(handle, MetalNative.bufferContents(handle), chunkSize);
			}
			this.chunk = next;
			offset = 0L;
		}
		this.chunkOffset = offset + size;
		return new Staging(this.chunk.handle(), offset, this.chunk.address() + offset);
	}

	/** Staging memory for a draw's own data, such as converted indices: {buffer, offset, address}. */
	long[] stageScratch(long size) {
		Staging staging = this.stage(size, 16L);
		return new long[] {staging.handle(), staging.offset(), staging.address()};
	}

	private void retireChunk() {
		Chunk c = this.chunk;
		if (c == null) {
			return;
		}
		this.chunk = null;
		this.chunkOffset = 0L;
		this.afterGpu(() -> {
			if (c.size() > STAGING_CHUNK && this.freeChunks.size() > 4) {
				MetalNative.resourceRelease(this.ctx, c.handle());
			} else {
				this.freeChunks.add(c);
			}
		});
	}

	// ---- passes and clears ----

	@Override
	public RenderPass createRenderPass(Supplier<String> label, GpuTextureView color, OptionalInt clearColor) {
		return this.createRenderPass(label, color, clearColor, null, OptionalDouble.empty());
	}

	@Override
	public RenderPass createRenderPass(Supplier<String> label, GpuTextureView color, OptionalInt clearColor, @Nullable GpuTextureView depth,
			OptionalDouble clearDepth) {
		if (this.inRenderPass) {
			throw new IllegalStateException("Close the existing render pass before creating a new one!");
		}
		if (color.isClosed()) {
			throw new IllegalStateException("Color texture is closed");
		}
		PendingClear pendingColor = this.takePendingClear(color);
		float[] rgba = null;
		if (clearColor.isPresent()) {
			rgba = argb(clearColor.getAsInt());
		} else if (pendingColor != null && pendingColor.color() != null) {
			rgba = pendingColor.color();
		}
		double depthClear = Double.NaN;
		if (depth != null) {
			PendingClear pendingDepth = this.takePendingClear(depth);
			depthClear = clearDepth.isPresent() ? clearDepth.getAsDouble() : pendingDepth != null ? pendingDepth.depth() : Double.NaN;
		}
		this.flushPendingClears();

		MetalNative.passColor(this.ctx, 0, ((MetalTextureView) color).handle, rgba != null, rgba == null ? 0F : rgba[0], rgba == null ? 0F : rgba[1],
				rgba == null ? 0F : rgba[2], rgba == null ? 0F : rgba[3]);
		int depthFormat = 0;
		if (depth != null) {
			MetalTextureView view = (MetalTextureView) depth;
			MetalNative.passDepth(this.ctx, view.handle, false, !Double.isNaN(depthClear), Double.isNaN(depthClear) ? 1.0 : depthClear);
			depthFormat = MetalFormats.pixelFormat(view.texture().getFormat());
		}
		this.passLabel = STAGES ? label.get() : null;
		if (trace != null) {
			trace("PASS " + label.get() + (rgba != null || !Double.isNaN(depthClear) ? " (clears)" : "") + (depth != null ? " +depth" : ""));
		}
		if (this.labels) {
			MetalNative.passOpen(this.ctx, label.get());
		} else {
			MetalNative.passOpen(this.ctx);
		}
		this.inRenderPass = true;
		int colorFormat = MetalFormats.pixelFormat(color.texture().getFormat());
		return new MetalRenderPass(this, colorFormat, depthFormat, color.getWidth(0), color.getHeight(0));
	}

	void finishRenderPass() {
		this.inRenderPass = false;
		MetalNative.passClose(this.ctx);
		if (STAGES && this.passLabel != null) {
			// dev profiling: one command buffer per pass, so each pass's GPU time is reported under its label
			this.flushPendingClears();
			this.recordingIndex = MetalNative.contextCommit(this.ctx, this.passLabel) + 1;
		}
	}

	/** Dev: while non-null, every pass and blit of the frame is appended here with the game code that caused it. */
	static @Nullable StringBuilder trace;

	static void trace(String what) {
		StringBuilder t = trace;
		if (t != null) {
			String caller = StackWalker.getInstance().walk(frames -> frames.map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName())
					.filter(n -> !n.startsWith("MetalCommandEncoder") && !n.startsWith("MetalRenderPass") && !n.startsWith("MetalBuffer"))
					.limit(3).reduce((a, b) -> a + " < " + b).orElse("?"));
			t.append(what).append("    [").append(caller).append("]\n");
		}
	}

	/** Largest buffer whose untouched bytes are copied on the CPU to avoid a staged GPU write. */
	private static final long RENAME_COPY_LIMIT = 64L << 10;

	private static final boolean NO_RENAME = "1".equals(System.getenv("DUSKMETAL_NORENAME"));

	static final boolean STAGES = "1".equals(System.getenv("DUSKMETAL_STAGES"));
	private @Nullable String passLabel;

	static float[] argb(int argb) {
		return new float[] {((argb >> 16) & 0xFF) / 255F, ((argb >> 8) & 0xFF) / 255F, (argb & 0xFF) / 255F, ((argb >>> 24) & 0xFF) / 255F};
	}

	@Override
	public void clearColorTexture(GpuTexture texture, int argb) {
		this.pendingClears.put((MetalTexture) texture, new PendingClear(argb(argb), Double.NaN));
	}

	@Override
	public void clearColorAndDepthTextures(GpuTexture colorTexture, int argb, GpuTexture depthTexture, double depth) {
		this.pendingClears.put((MetalTexture) colorTexture, new PendingClear(argb(argb), Double.NaN));
		this.pendingClears.put((MetalTexture) depthTexture, new PendingClear(null, depth));
	}

	@Override
	public void clearColorAndDepthTextures(GpuTexture colorTexture, int argb, GpuTexture depthTexture, double depth, int x, int y, int width, int height) {
		if (x == 0 && y == 0 && width == colorTexture.getWidth(0) && height == colorTexture.getHeight(0)) {
			this.clearColorAndDepthTextures(colorTexture, argb, depthTexture, depth);
			return;
		}
		this.flushPendingClears();
		float[] c = argb(argb);
		MetalTexture target = (MetalTexture) colorTexture;
		MetalTexture depthTarget = (MetalTexture) depthTexture;
		if (!MetalNative.clearRegion(this.ctx, target.handle, c[0], c[1], c[2], c[3], depthTarget == null ? 0L : depthTarget.handle, false, depth, x, y, width,
				height, 0) && !this.warnedPartialClear) {
			this.warnedPartialClear = true;
			DuskMetal.LOGGER.warn("Could not create the pipeline for partial texture clears; skipping them");
		}
	}

	@Override
	public void clearDepthTexture(GpuTexture texture, double depth) {
		this.pendingClears.put((MetalTexture) texture, new PendingClear(null, depth));
	}

	private @Nullable PendingClear takePendingClear(GpuTextureView view) {
		if (this.pendingClears.isEmpty() || view.baseMipLevel() != 0) {
			return null;
		}
		return this.pendingClears.remove((MetalTexture) view.texture());
	}

	/** Runs every pending clear as its own pass; called before anything that could observe the cleared textures. */
	void flushPendingClears() {
		if (this.pendingClears.isEmpty()) {
			return;
		}
		for (Map.Entry<MetalTexture, PendingClear> entry : this.pendingClears.entrySet()) {
			MetalTexture texture = entry.getKey();
			PendingClear clear = entry.getValue();
			if (texture.isClosed()) {
				continue;
			}
			float[] color = clear.color();
			if (color != null) {
				MetalNative.passColor(this.ctx, 0, texture.handle, true, color[0], color[1], color[2], color[3]);
			} else {
				MetalNative.passDepth(this.ctx, texture.handle, false, true, clear.depth());
			}
			trace("CLEAR pass");
			if (this.labels) {
				MetalNative.passOpen(this.ctx, "Clear");
			} else {
				MetalNative.passOpen(this.ctx);
			}
			MetalNative.passClose(this.ctx);
		}
		this.pendingClears.clear();
	}

	// ---- buffers ----

	@Override
	public void writeToBuffer(GpuBufferSlice destination, ByteBuffer data) {
		MetalBuffer target = (MetalBuffer) destination.buffer();
		int length = data.remaining();
		if (length == 0) {
			return;
		}
		// Immediate draws write "the whole buffer" with shorter data; nothing reads past what they wrote.
		boolean replacesAll = destination.offset() == 0L && (length == target.size() || destination.length() == target.size()
				&& (target.usage() & (GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_INDEX)) != 0 && (target.usage() & (GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_MAP_WRITE)) == 0);
		boolean idle = this.isBufferIdle(target);
		if (NO_RENAME) {
			replacesAll = destination.offset() == 0L && length == target.size();
		}
		if (!idle && target.canRename() && (!NO_RENAME || replacesAll)) {
			if (replacesAll) {
				target.rename(this.ctx);
				idle = true;
			} else if (target.size() <= RENAME_COPY_LIMIT && this.isBufferReadableOnCpu(target)) {
				// A staged GPU copy would end the open render encoder, and the next pass would reload the full-size
				// attachments. Moving the buffer and carrying the untouched bytes over on the CPU avoids that.
				long oldAddress = target.address;
				long offset = destination.offset();
				target.rename(this.ctx);
				if (offset > 0L) {
					MemoryUtil.memCopy(oldAddress, target.address, offset);
				}
				long end = offset + length;
				if (end < target.size()) {
					MemoryUtil.memCopy(oldAddress + end, target.address + end, target.size() - end);
				}
				idle = true;
			}
		}
		if (idle) {
			MemoryUtil.memCopy(MemoryUtil.memAddress(data), target.address + destination.offset(), length);
			return;
		}
		Staging staging = this.stage(length, 16L);
		MemoryUtil.memCopy(MemoryUtil.memAddress(data), staging.address(), length);
		trace("BLIT blitBuffer");
		MetalNative.blitBuffer(this.ctx, staging.handle(), staging.offset(), target.useForWrite(), destination.offset(), length);
	}

	@Override
	public GpuBuffer.MappedView mapBuffer(GpuBuffer buffer, boolean read, boolean write) {
		return this.mapBuffer(buffer.slice(), read, write);
	}

	@Override
	public GpuBuffer.MappedView mapBuffer(GpuBufferSlice slice, boolean read, boolean write) {
		if (this.inRenderPass) {
			throw new IllegalStateException("Close the existing render pass before performing additional commands");
		}
		MetalBuffer buffer = (MetalBuffer) slice.buffer();
		if (read) {
			this.waitUntilReadable(buffer);
		}
		return buffer.map(slice.offset(), slice.length());
	}

	@Override
	public void copyToBuffer(GpuBufferSlice source, GpuBufferSlice target) {
		MetalBuffer from = (MetalBuffer) source.buffer();
		MetalBuffer to = (MetalBuffer) target.buffer();
		if (this.isBufferIdle(from) && this.isBufferIdle(to)) {
			MemoryUtil.memCopy(from.address + source.offset(), to.address + target.offset(), source.length());
			return;
		}
		trace("BLIT blitBuffer");
		MetalNative.blitBuffer(this.ctx, from.use(), source.offset(), to.useForWrite(), target.offset(), source.length());
	}

	// ---- textures ----

	@Override
	public void writeToTexture(GpuTexture texture, NativeImage image) {
		int width = texture.getWidth(0);
		int height = texture.getHeight(0);
		if (image.getWidth() != width || image.getHeight() != height) {
			throw new IllegalArgumentException("Cannot replace texture of size " + width + "x" + height + " with image of size " + image.getWidth() + "x"
					+ image.getHeight());
		}
		this.writeToTexture(texture, image, 0, 0, 0, 0, width, height, 0, 0);
	}

	@Override
	public void writeToTexture(GpuTexture texture, NativeImage image, int mipLevel, int layer, int x, int y, int width, int height, int sourceX, int sourceY) {
		int components = image.format().components();
		long rowBytes = (long) image.getWidth() * components;
		long first = image.getPointer() + sourceY * rowBytes + (long) sourceX * components;
		this.upload(texture, first, rowBytes, components, mipLevel, layer, x, y, width, height);
	}

	@Override
	public void writeToTexture(GpuTexture texture, ByteBuffer data, NativeImage.Format format, int mipLevel, int layer, int x, int y, int width, int height) {
		int components = format.components();
		this.upload(texture, MemoryUtil.memAddress(data), (long) width * components, components, mipLevel, layer, x, y, width, height);
	}

	/** Copies rows of source pixels into staging in the texture's format (as GL's unpack would expand them), then blits. */
	private void upload(GpuTexture texture, long source, long sourceRowBytes, int sourceComponents, int mipLevel, int layer, int x, int y, int width,
			int height) {
		if (this.inRenderPass) {
			throw new IllegalStateException("Close the existing render pass before performing additional commands");
		}
		if (width <= 0 || height <= 0 || mipLevel >= texture.getMipLevels()) {
			return;
		}
		this.flushPendingClears();
		TextureFormat format = texture.getFormat();
		int pixelSize = format.pixelSize();
		long rowBytes = (long) width * pixelSize;
		long size = rowBytes * height;
		Staging staging = this.stage(size, 16L);
		if (sourceComponents == pixelSize) {
			if (sourceRowBytes == rowBytes) {
				MemoryUtil.memCopy(source, staging.address(), size);
			} else {
				for (int row = 0; row < height; row++) {
					MemoryUtil.memCopy(source + row * sourceRowBytes, staging.address() + row * rowBytes, rowBytes);
				}
			}
		} else {
			for (int row = 0; row < height; row++) {
				long src = source + row * sourceRowBytes;
				long dst = staging.address() + row * rowBytes;
				for (int i = 0; i < width; i++) {
					long s = src + (long) i * sourceComponents;
					long d = dst + (long) i * pixelSize;
					if (pixelSize == 4) {
						byte r = MemoryUtil.memGetByte(s);
						byte g = sourceComponents >= 2 ? MemoryUtil.memGetByte(s + 1) : 0;
						byte b = sourceComponents >= 3 ? MemoryUtil.memGetByte(s + 2) : 0;
						MemoryUtil.memPutByte(d, r);
						MemoryUtil.memPutByte(d + 1, g);
						MemoryUtil.memPutByte(d + 2, b);
						MemoryUtil.memPutByte(d + 3, (byte) 0xFF);
					} else {
						for (int c = 0; c < pixelSize; c++) {
							MemoryUtil.memPutByte(d + c, c < sourceComponents ? MemoryUtil.memGetByte(s + c) : 0);
						}
					}
				}
			}
		}
		trace("BLIT blitBufferToTexture");
		MetalNative.blitBufferToTexture(this.ctx, staging.handle(), staging.offset(), rowBytes, size, ((MetalTexture) texture).handle, layer, mipLevel, x, y,
				width, height);
	}

	@Override
	public void copyTextureToBuffer(GpuTexture source, GpuBuffer destination, long offset, Runnable callback, int mipLevel) {
		this.copyTextureToBuffer(source, destination, offset, callback, mipLevel, 0, 0, source.getWidth(mipLevel), source.getHeight(mipLevel));
	}

	@Override
	public void copyTextureToBuffer(GpuTexture source, GpuBuffer destination, long offset, Runnable callback, int mipLevel, int x, int y, int width,
			int height) {
		if (this.inRenderPass) {
			throw new IllegalStateException("Close the existing render pass before performing additional commands");
		}
		this.flushPendingClears();
		trace("BLIT blitTextureToBuffer");
		MetalNative.blitTextureToBuffer(this.ctx, ((MetalTexture) source).handle, mipLevel, x, y, width, height, ((MetalBuffer) destination).useForWrite(),
				offset, (long) width * source.getFormat().pixelSize());
		this.afterGpu(callback);
	}

	@Override
	public void copyTextureToTexture(GpuTexture source, GpuTexture destination, int mipLevel, int destX, int destY, int sourceX, int sourceY, int width,
			int height) {
		if (this.inRenderPass) {
			throw new IllegalStateException("Close the existing render pass before performing additional commands");
		}
		if (mipLevel >= source.getMipLevels() || mipLevel >= destination.getMipLevels()) {
			return;
		}
		this.flushPendingClears();
		trace("BLIT blitTextureToTexture");
		MetalNative.blitTextureToTexture(this.ctx, ((MetalTexture) source).handle, ((MetalTexture) destination).handle, mipLevel, destX, destY, sourceX,
				sourceY, width, height);
	}

	/** Schedules the frame's present; the frame itself ends when the game flips (see {@link #endFrame}). */
	@Override
	public void presentTexture(GpuTextureView view) {
		if (this.inRenderPass) {
			throw new IllegalStateException("Close the existing render pass before performing additional commands");
		}
		this.flushPendingClears();
		trace("BLIT present");
		MetalNative.present(this.ctx, 0L, ((MetalTextureView) view).handle);
	}

	// ---- texel buffers ----

	long texelView(long buffer, long offset, long length, int pixelFormat, int bytesPerPixel) {
		TexelView key = new TexelView(buffer, offset, length, pixelFormat);
		Long cached = this.texelViews.get(key);
		if (cached != null) {
			return cached;
		}
		long texture = MetalNative.bufferTextureCreate(buffer, offset, length, pixelFormat, bytesPerPixel);
		this.texelViews.put(key, texture);
		if (this.texelViews.size() > MAX_TEXEL_VIEWS) {
			Iterator<Long> oldest = this.texelViews.values().iterator();
			this.releaseAfterGpu(oldest.next());
			oldest.remove();
		}
		return texture;
	}

	void dropTexelViews(long handle) {
		if (this.texelViews.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<TexelView, Long>> entries = this.texelViews.entrySet().iterator();
		while (entries.hasNext()) {
			Map.Entry<TexelView, Long> entry = entries.next();
			if (entry.getKey().buffer() == handle) {
				this.releaseAfterGpu(entry.getValue());
				entries.remove();
			}
		}
	}

	private record TexelView(long buffer, long offset, long length, int pixelFormat) {
	}

	// ---- sync ----

	@Override
	public GpuFence createFence() {
		long index = this.recordingIndex;
		return new GpuFence() {
			@Override
			public boolean awaitCompletion(long timeoutNanos) {
				MetalCommandEncoder self = MetalCommandEncoder.this;
				if (MetalNative.contextCompleted(self.ctx) >= index) {
					return true;
				}
				if (timeoutNanos == 0L) {
					return false;
				}
				if (index == self.recordingIndex) {
					self.commit();
				}
				MetalNative.contextWait(self.ctx, index);
				return true;
			}

			@Override
			public void close() {
			}
		};
	}

	@Override
	public GpuQuery timerQueryBegin() {
		return new GpuQuery() {
			@Override
			public OptionalLong getValue() {
				return OptionalLong.empty();
			}

			@Override
			public void close() {
			}
		};
	}

	@Override
	public void timerQueryEnd(GpuQuery query) {
	}

	private record Deferred(long index, Runnable action) {
	}

	private record PendingClear(float @Nullable [] color, double depth) {
	}
}
