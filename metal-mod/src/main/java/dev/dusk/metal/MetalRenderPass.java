package dev.dusk.metal;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.util.Collection;
import java.util.HashMap;
import java.util.function.Supplier;

/**
 * Bindings are kept by name, as GL does, and resolved to the current pipeline's slots at each draw. Metal keeps
 * encoder state between draws, so only what changed since the last draw is set again.
 */
final class MetalRenderPass implements RenderPass {
	private final MetalCommandEncoder encoder;
	private final long ctx;
	private final int colorFormat;
	private final int depthFormat;
	private final int width;
	private final int height;
	private boolean closed;

	private @Nullable MetalRenderPipeline pipeline;
	private final HashMap<String, GpuBufferSlice> uniforms = new HashMap<>();
	private final HashMap<String, ViewAndSampler> samplers = new HashMap<>();
	private @Nullable GpuBuffer vertexBuffer;
	private @Nullable GpuBuffer indexBuffer;
	private VertexFormat.IndexType indexType = VertexFormat.IndexType.INT;
	private boolean scissor;
	private int scissorX;
	private int scissorY;
	private int scissorWidth;
	private int scissorHeight;

	// What the native encoder holds now, to skip redundant calls.
	private @Nullable MetalRenderPipeline boundPipeline;
	private long boundState;
	private final long[] boundSlot = new long[ShaderTranslator.MAX_SLOTS];
	private final long[] boundSlotExtra = new long[ShaderTranslator.MAX_SLOTS];
	private long boundVertexBuffer;
	private long boundScissor = Long.MIN_VALUE;

	MetalRenderPass(MetalCommandEncoder encoder, int colorFormat, int depthFormat, int width, int height) {
		this.encoder = encoder;
		this.ctx = encoder.ctx;
		this.colorFormat = colorFormat;
		this.depthFormat = depthFormat;
		this.width = width;
		this.height = height;
	}

	@Override
	public void pushDebugGroup(Supplier<String> label) {
	}

	@Override
	public void popDebugGroup() {
	}

	@Override
	public void setPipeline(RenderPipeline info) {
		this.pipeline = this.encoder.device.getOrCompilePipeline(info);
	}

	@Override
	public void bindTexture(String name, @Nullable GpuTextureView view, @Nullable GpuSampler sampler) {
		if (sampler == null || view == null) {
			this.samplers.remove(name);
		} else {
			this.samplers.put(name, new ViewAndSampler((MetalTextureView) view, (MetalSampler) sampler));
		}
	}

	@Override
	public void setUniform(String name, GpuBuffer buffer) {
		this.uniforms.put(name, buffer.slice());
	}

	@Override
	public void setUniform(String name, GpuBufferSlice slice) {
		this.uniforms.put(name, slice);
	}

	@Override
	public void enableScissor(int x, int y, int width, int height) {
		this.scissor = true;
		this.scissorX = x;
		this.scissorY = y;
		this.scissorWidth = width;
		this.scissorHeight = height;
	}

	@Override
	public void disableScissor() {
		this.scissor = false;
	}

	@Override
	public void setVertexBuffer(int slot, GpuBuffer buffer) {
		if (slot != 0) {
			throw new IllegalArgumentException("Vertex buffer slot is out of range: " + slot);
		}
		this.vertexBuffer = buffer;
	}

	@Override
	public void setIndexBuffer(@Nullable GpuBuffer buffer, VertexFormat.IndexType type) {
		this.indexBuffer = buffer;
		this.indexType = type;
	}

	@Override
	public void drawIndexed(int baseVertex, int firstIndex, int count, int instances) {
		this.checkOpen();
		if (count <= 0 || this.indexBuffer == null || !this.prepare()) {
			return;
		}
		this.drawIndexedNow(this.indexBuffer, this.indexType, baseVertex, firstIndex, count, instances);
	}

	@Override
	public <T> void drawMultipleIndexed(Collection<Draw<T>> draws, @Nullable GpuBuffer defaultIndexBuffer, VertexFormat.@Nullable IndexType defaultIndexType,
			Collection<String> dynamicUniforms, T userData) {
		this.checkOpen();
		VertexFormat.IndexType fallbackType = defaultIndexType == null ? VertexFormat.IndexType.SHORT : defaultIndexType;
		for (Draw<T> draw : draws) {
			GpuBuffer index = draw.indexBuffer() != null ? draw.indexBuffer() : defaultIndexBuffer;
			VertexFormat.IndexType type = draw.indexType() != null ? draw.indexType() : fallbackType;
			if (index == null) {
				continue;
			}
			this.setVertexBuffer(draw.slot(), draw.vertexBuffer());
			if (draw.uniformUploaderConsumer() != null) {
				draw.uniformUploaderConsumer().accept(userData, this.uniforms::put);
			}
			if (draw.indexCount() > 0 && this.prepare()) {
				this.drawIndexedNow(index, type, 0, draw.firstIndex(), draw.indexCount(), 1);
			}
		}
	}

	@Override
	public void draw(int first, int count) {
		this.checkOpen();
		if (count <= 0 || !this.prepare()) {
			return;
		}
		MetalRenderPipeline p = this.pipeline;
		if (p.info.getVertexFormatMode() == VertexFormat.Mode.TRIANGLE_FAN) {
			// Metal has no fans: expand to a triangle list over the same vertices
			if (count < 3) {
				return;
			}
			int triangles = count - 2;
			long[] scratch = this.encoder.stageScratch((long) triangles * 3 * 4);
			long address = scratch[2];
			for (int i = 0; i < triangles; i++) {
				MemoryUtil.memPutInt(address, first);
				MemoryUtil.memPutInt(address + 4, first + i + 1);
				MemoryUtil.memPutInt(address + 8, first + i + 2);
				address += 12;
			}
			MetalNative.renderDrawIndexed(this.ctx, MetalFormats.PRIMITIVE_TRIANGLE, 4, scratch[0], scratch[1], triangles * 3, 1, 0, 0);
			return;
		}
		MetalNative.renderDraw(this.ctx, p.primitive, first, count, 1, 0);
	}

	private void drawIndexedNow(GpuBuffer index, VertexFormat.IndexType type, int baseVertex, int firstIndex, int count, int instances) {
		MetalBuffer buffer = (MetalBuffer) index;
		MetalNative.renderDrawIndexed(this.ctx, this.pipeline.primitive, type.bytes, buffer.use(), (long) firstIndex * type.bytes, count,
				Math.max(1, instances), baseVertex, 0);
	}

	/** Brings the native encoder up to date for a draw; false when the draw has to be skipped. */
	static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.LongAdder> SKIPS = new java.util.concurrent.ConcurrentHashMap<>();

	private static boolean skip(@Nullable MetalRenderPipeline p, String why) {
		String key = (p == null ? "no pipeline" : p.info.getLocation().toString()) + ": " + why;
		SKIPS.computeIfAbsent(key, k -> new java.util.concurrent.atomic.LongAdder()).increment();
		return false;
	}

	private boolean prepare() {
		MetalRenderPipeline p = this.pipeline;
		if (p == null || !p.isValid()) {
			return skip(p, "invalid pipeline");
		}
		if (this.vertexBuffer == null && p.info.getVertexFormat().getVertexSize() > 0) {
			return skip(p, "no vertex buffer");
		}
		long state = p.state(this.colorFormat, this.depthFormat);
		if (state == 0L) {
			return skip(p, "no pipeline state");
		}
		if (p != this.boundPipeline || state != this.boundState) {
			MetalNative.renderPipeline(this.ctx, state, p.depthState(this.depthFormat != 0), p.cull, p.wireframe, p.depthBiasConstant, p.depthBiasSlope);
			if (p != this.boundPipeline) {
				java.util.Arrays.fill(this.boundSlot, 0L);
				java.util.Arrays.fill(this.boundSlotExtra, 0L);
			}
			this.boundPipeline = p;
			this.boundState = state;
		}

		for (int slot = 0; slot < p.slotNames.length; slot++) {
			long bit = 1L << slot;
			boolean vertex = (p.vertexUsed & bit) != 0;
			boolean fragment = (p.fragmentUsed & bit) != 0;
			if (!vertex && !fragment) {
				continue;
			}
			String name = p.slotNames[slot];
			switch (p.slotKinds[slot]) {
				case ShaderTranslator.KIND_UBO -> {
					GpuBufferSlice slice = this.uniforms.get(name);
					if (slice == null) {
						return skip(p, "missing uniform " + name);
					}
					long handle = ((MetalBuffer) slice.buffer()).use();
					if (this.boundSlot[slot] != handle || this.boundSlotExtra[slot] != slice.offset()) {
						MetalNative.renderBuffer(this.ctx, slot, handle, slice.offset(), vertex, fragment);
						this.boundSlot[slot] = handle;
						this.boundSlotExtra[slot] = slice.offset();
					}
				}
				case ShaderTranslator.KIND_SAMPLER -> {
					ViewAndSampler bound = this.samplers.get(name);
					if (bound != null && bound.view.isClosed()) {
						return skip(p, "closed texture " + name);
					}
					MetalTextureView view = bound != null ? bound.view : this.encoder.device.fallbackView;
					MetalSampler sampler = bound != null ? bound.sampler : this.encoder.device.fallbackSampler;
					if (this.boundSlot[slot] != view.handle || this.boundSlotExtra[slot] != sampler.handle) {
						MetalNative.renderTexture(this.ctx, slot, view.handle, sampler.handle, vertex, fragment);
						this.boundSlot[slot] = view.handle;
						this.boundSlotExtra[slot] = sampler.handle;
					}
				}
				case ShaderTranslator.KIND_TEXEL_BUFFER -> {
					GpuBufferSlice slice = this.uniforms.get(name);
					TextureFormat format = texelFormat(p.info, name);
					if (slice == null || format == null) {
						return skip(p, "missing texel buffer " + name);
					}
					MetalBuffer buffer = (MetalBuffer) slice.buffer();
					long texture = this.encoder.texelView(buffer.use(), slice.offset(), slice.length(), MetalFormats.pixelFormat(format), format.pixelSize());
					if (this.boundSlot[slot] != texture) {
						MetalNative.renderTexture(this.ctx, slot, texture, 0L, vertex, fragment);
						this.boundSlot[slot] = texture;
						this.boundSlotExtra[slot] = 0L;
					}
				}
				default -> {
				}
			}
		}

		if (this.vertexBuffer != null) {
			long handle = ((MetalBuffer) this.vertexBuffer).use();
			if (handle != this.boundVertexBuffer) {
				MetalNative.renderVertexBuffer(this.ctx, MetalRenderPipeline.VERTEX_BUFFER_BASE, handle, 0L);
				this.boundVertexBuffer = handle;
			}
		}

		long scissorKey = this.scissor ? ((long) this.scissorX << 48) ^ ((long) this.scissorY << 32) ^ ((long) this.scissorWidth << 16) ^ this.scissorHeight
				: Long.MAX_VALUE;
		if (scissorKey != this.boundScissor) {
			if (this.scissor) {
				MetalNative.renderScissor(this.ctx, this.scissorX, this.scissorY, this.scissorWidth, this.scissorHeight);
			} else {
				MetalNative.renderScissor(this.ctx, 0, 0, this.width, this.height);
			}
			this.boundScissor = scissorKey;
		}
		return true;
	}

	private static @Nullable TextureFormat texelFormat(RenderPipeline info, String name) {
		for (RenderPipeline.UniformDescription uniform : info.getUniforms()) {
			if (uniform.name().equals(name)) {
				return uniform.textureFormat();
			}
		}
		return null;
	}

	private void checkOpen() {
		if (this.closed) {
			throw new IllegalStateException("Can't use a closed render pass");
		}
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			this.encoder.finishRenderPass();
		}
	}

	private record ViewAndSampler(MetalTextureView view, MetalSampler sampler) {
	}
}
