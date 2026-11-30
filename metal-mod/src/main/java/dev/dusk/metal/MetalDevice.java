package dev.dusk.metal;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Supplier;

/** The blaze3d device on Metal. Structure follows mine2metal's device (MIT, see NOTICE). */
public final class MetalDevice implements GpuDevice {
	private static final int FLAG_RENDER_TARGET = 1;
	private static final int FLAG_CUBE = 2;

	final long ctx;
	final MetalCommandEncoder encoder;
	private final String name;
	private final boolean validation;
	private final int metalVersion;
	private final ShaderSource defaultShaderSource;
	private final Map<RenderPipeline, MetalRenderPipeline> pipelines = new IdentityHashMap<>();
	private boolean closed;

	public MetalDevice(long ctx, String name, boolean validation, boolean labels, int metalVersion, ShaderSource defaultShaderSource) {
		this.ctx = ctx;
		this.name = name;
		this.validation = validation;
		this.metalVersion = metalVersion;
		this.defaultShaderSource = defaultShaderSource;
		this.encoder = new MetalCommandEncoder(ctx, labels);
		this.encoder.device = this;
		// Stands in for samplers a shader reads but the pass leaves unbound (GL samples whatever unit 0 holds).
		GpuTexture white = this.createTexture("duskmetal fallback", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, 1, 1,
				1, 1);
		ByteBuffer pixel = MemoryUtil.memAlloc(4);
		pixel.putInt(0, -1);
		this.encoder.writeToTexture(white, pixel, com.mojang.blaze3d.platform.NativeImage.Format.RGBA, 0, 0, 0, 0, 1, 1);
		MemoryUtil.memFree(pixel);
		this.fallbackView = (MetalTextureView) this.createTextureView(white);
		this.fallbackSampler = (MetalSampler) this.createSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST,
				FilterMode.NEAREST, 1, OptionalDouble.empty());
	}

	final MetalTextureView fallbackView;
	final MetalSampler fallbackSampler;

	public void endFrame() {
		this.encoder.endFrame();
	}

	@Override
	public CommandEncoder createCommandEncoder() {
		return this.encoder;
	}

	@Override
	public GpuSampler createSampler(AddressMode u, AddressMode v, FilterMode min, FilterMode mag, int maxAnisotropy, OptionalDouble maxLod) {
		return new MetalSampler(this.ctx, this.encoder, u, v, min, mag, maxAnisotropy, maxLod);
	}

	@Override
	public GpuTexture createTexture(@Nullable Supplier<String> label, int usage, TextureFormat format, int width, int height, int layers, int mips) {
		return this.createTexture(label == null ? null : label.get(), usage, format, width, height, layers, mips);
	}

	@Override
	public GpuTexture createTexture(@Nullable String label, int usage, TextureFormat format, int width, int height, int layers, int mips) {
		if (mips < 1) {
			throw new IllegalArgumentException("mipLevels must be at least 1");
		}
		if (layers < 1) {
			throw new IllegalArgumentException("depthOrLayers must be at least 1");
		}
		boolean cube = (usage & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0;
		if (cube) {
			if (width != height) {
				throw new IllegalArgumentException("Cubemap compatible textures must be square, but size is " + width + "x" + height);
			}
			if (layers % 6 != 0) {
				throw new IllegalArgumentException("Cubemap compatible textures must have a layer count with a multiple of 6, was " + layers);
			}
			if (layers > 6) {
				throw new UnsupportedOperationException("Array textures are not yet supported");
			}
		} else if (layers > 1) {
			throw new UnsupportedOperationException("Array or 3D textures are not yet supported");
		}
		// GL ignores levels past 1x1; Metal aborts on them, so keep only the levels the size allows
		mips = Math.min(mips, 32 - Integer.numberOfLeadingZeros(Math.max(1, Math.max(width, height))));
		int flags = 0;
		if ((usage & GpuTexture.USAGE_RENDER_ATTACHMENT) != 0 || format.hasDepthAspect()) {
			flags |= FLAG_RENDER_TARGET;
		}
		if (cube) {
			flags |= FLAG_CUBE;
		}
		long handle = MetalNative.textureCreate(this.ctx, MetalFormats.pixelFormat(format), width, height, layers, mips, flags);
		if (handle == 0L) {
			throw new IllegalStateException("Metal could not create texture " + label + " (" + width + "x" + height + ")");
		}
		return new MetalTexture(this.encoder, handle, usage, label == null ? "" : label, format, width, height, layers, mips);
	}

	@Override
	public GpuTextureView createTextureView(GpuTexture texture) {
		return this.createTextureView(texture, 0, texture.getMipLevels());
	}

	@Override
	public GpuTextureView createTextureView(GpuTexture texture, int baseMip, int mips) {
		if (texture.isClosed()) {
			throw new IllegalArgumentException("Can't create texture view with closed texture");
		}
		// callers may ask for the unclamped level count
		if (baseMip >= 0 && baseMip < texture.getMipLevels()) {
			mips = Math.min(mips, texture.getMipLevels() - baseMip);
		}
		if (baseMip < 0 || baseMip + mips > texture.getMipLevels()) {
			throw new IllegalArgumentException(mips + " mip levels starting from " + baseMip + " would be out of range for texture with only "
					+ texture.getMipLevels() + " mip levels");
		}
		return new MetalTextureView(this.encoder, (MetalTexture) texture, baseMip, mips);
	}

	@Override
	public GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, long size) {
		if (size <= 0L) {
			throw new IllegalArgumentException("Buffer size must be greater than zero");
		}
		long handle = MetalNative.bufferCreate(this.ctx, size);
		if (handle == 0L) {
			throw new IllegalStateException("Metal could not allocate a buffer of " + size + " bytes");
		}
		return new MetalBuffer(this.encoder, handle, usage, size);
	}

	@Override
	public GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, ByteBuffer data) {
		int size = data.remaining();
		MetalBuffer buffer = (MetalBuffer) this.createBuffer(label, usage, size);
		MemoryUtil.memCopy(MemoryUtil.memAddress(data), buffer.address, size);
		return buffer;
	}

	MetalRenderPipeline getOrCompilePipeline(RenderPipeline pipeline) {
		MetalRenderPipeline compiled = this.pipelines.get(pipeline);
		if (compiled == null) {
			compiled = this.compile(pipeline, this.defaultShaderSource);
			this.pipelines.put(pipeline, compiled);
		}
		return compiled;
	}

	@Override
	public CompiledRenderPipeline precompilePipeline(RenderPipeline pipeline, @Nullable ShaderSource source) {
		MetalRenderPipeline compiled = this.pipelines.get(pipeline);
		if (compiled == null) {
			compiled = this.compile(pipeline, source == null ? this.defaultShaderSource : source);
			this.pipelines.put(pipeline, compiled);
		}
		return compiled;
	}

	private MetalRenderPipeline compile(RenderPipeline pipeline, ShaderSource source) {
		String vertex = source.get(pipeline.getVertexShader(), ShaderType.VERTEX);
		String fragment = source.get(pipeline.getFragmentShader(), ShaderType.FRAGMENT);
		if (vertex == null || fragment == null) {
			DuskMetal.LOGGER.error("Missing shader source for pipeline {} ({} / {})", pipeline.getLocation(), pipeline.getVertexShader(),
					pipeline.getFragmentShader());
			return new MetalRenderPipeline(this.ctx, pipeline, null);
		}
		ShaderTranslator.Program program = null;
		try {
			program = ShaderTranslator.translate(vertex, fragment, pipeline.getShaderDefines(), pipeline.getVertexFormat().getElementAttributeNames(),
					pipeline.getLocation().toString());
		} catch (ShaderTranslator.TranslationException e) {
			DuskMetal.LOGGER.error("Could not translate pipeline {} to Metal: {}", pipeline.getLocation(), e.getMessage());
		}
		return new MetalRenderPipeline(this.ctx, pipeline, program);
	}

	@Override
	public void clearPipelineCache() {
		for (MetalRenderPipeline pipeline : this.pipelines.values()) {
			pipeline.close();
		}
		this.pipelines.clear();
	}

	@Override
	public String getImplementationInformation() {
		return this.name + " Metal " + this.metalVersion + " (DuskMetal)";
	}

	@Override
	public List<String> getLastDebugMessages() {
		return this.encoder.takeGpuErrors();
	}

	@Override
	public boolean isDebuggingEnabled() {
		return this.validation;
	}

	@Override
	public String getVendor() {
		return "Apple";
	}

	@Override
	public String getBackendName() {
		return "Metal";
	}

	@Override
	public String getVersion() {
		return "Metal " + this.metalVersion + " (DuskMetal)";
	}

	@Override
	public String getRenderer() {
		return this.name;
	}

	@Override
	public int getMaxTextureSize() {
		return 16384;
	}

	@Override
	public int getUniformOffsetAlignment() {
		return 256;
	}

	@Override
	public List<String> getEnabledExtensions() {
		return List.of();
	}

	@Override
	public int getMaxSupportedAnisotropy() {
		return 16;
	}

	@Override
	public void close() {
		if (this.closed) {
			return;
		}
		this.closed = true;
		this.clearPipelineCache();
		this.encoder.close();
		MetalNative.layerDetach(this.ctx);
		MetalNative.release(this.ctx);
	}
}
