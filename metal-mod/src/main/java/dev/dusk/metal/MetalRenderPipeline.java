package dev.dusk.metal;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.LogicOp;
import com.mojang.blaze3d.platform.PolygonMode;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One vanilla pipeline translated to Metal. Metal bakes the attachment formats into a pipeline state, so states are
 * made on first use per (color, depth) format pair.
 */
final class MetalRenderPipeline implements CompiledRenderPipeline {
	/** Vertex buffers sit after the uniform slots in Metal's buffer table. */
	static final int VERTEX_BUFFER_BASE = ShaderTranslator.MAX_SLOTS;

	final RenderPipeline info;
	final ShaderTranslator.@Nullable Program program;
	final String[] slotNames;
	final int[] slotKinds;
	final long vertexUsed;
	final long fragmentUsed;
	final int primitive;
	final boolean cull;
	final boolean wireframe;
	final float depthBiasConstant;
	final float depthBiasSlope;
	private final long ctx;
	private final long vertexLibrary;
	private final long fragmentLibrary;
	private final int[] layoutWithoutColor;
	private final int[] colorState;
	private final Int2LongOpenHashMap states = new Int2LongOpenHashMap();
	private long depthState;
	private long noDepthState;
	private boolean failed;

	MetalRenderPipeline(long ctx, RenderPipeline info, ShaderTranslator.@Nullable Program program) {
		this.ctx = ctx;
		this.info = info;
		this.program = program;
		this.slotNames = program != null ? program.slotNames() : new String[0];
		this.slotKinds = program != null ? program.slotKinds() : new int[0];
		this.vertexUsed = program != null ? program.vertexUsed() : 0L;
		this.fragmentUsed = program != null ? program.fragmentUsed() : 0L;
		this.primitive = MetalFormats.primitive(info.getVertexFormatMode());
		this.cull = info.isCull();
		this.wireframe = info.getPolygonMode() == PolygonMode.WIREFRAME;
		this.depthBiasConstant = info.getDepthBiasConstant();
		this.depthBiasSlope = info.getDepthBiasScaleFactor();
		this.layoutWithoutColor = vertexLayout(info.getVertexFormat());
		this.colorState = colorState(info);

		long vLib = 0L;
		long fLib = 0L;
		if (program != null) {
			try {
				vLib = MetalNative.libraryCreate(ctx, program.vertexSource());
				fLib = MetalNative.libraryCreate(ctx, program.fragmentSource());
			} catch (RuntimeException e) {
				DuskMetal.LOGGER.error("Metal could not compile the shaders of {}: {}", info.getLocation(), e.getMessage());
				if (vLib != 0L) {
					MetalNative.release(vLib);
				}
				vLib = 0L;
				fLib = 0L;
			}
		}
		this.vertexLibrary = vLib;
		this.fragmentLibrary = fLib;
	}

	@Override
	public boolean isValid() {
		return this.vertexLibrary != 0L && this.fragmentLibrary != 0L && !this.failed;
	}

	/** The pipeline state for a pass's attachments, or 0 when Metal refused it. */
	long state(int colorFormat, int depthFormat) {
		int key = colorFormat << 16 | depthFormat;
		long cached = this.states.getOrDefault(key, -1L);
		if (cached != -1L) {
			return cached;
		}
		int[] colors = this.colorState.clone();
		colors[1] = colorFormat;
		int[] layout = new int[this.layoutWithoutColor.length + colors.length];
		System.arraycopy(this.layoutWithoutColor, 0, layout, 0, this.layoutWithoutColor.length);
		System.arraycopy(colors, 0, layout, this.layoutWithoutColor.length, colors.length);
		long state = 0L;
		try {
			state = MetalNative.pipelineCreate(this.ctx, this.vertexLibrary, this.program.vertexEntry(), this.fragmentLibrary, this.program.fragmentEntry(),
				layout, depthFormat, 0, this.info.getLocation().toString());
		} catch (RuntimeException e) {
			DuskMetal.LOGGER.error("Metal refused pipeline {}: {}", this.info.getLocation(), e.getMessage());
			this.failed = true;
		}
		this.states.put(key, state);
		return state;
	}

	long depthState(boolean passHasDepth) {
		if (!passHasDepth) {
			if (this.noDepthState == 0L) {
				this.noDepthState = MetalNative.depthStateCreate(this.ctx, MetalFormats.compare(DepthTestFunction.NO_DEPTH_TEST), false);
			}
			return this.noDepthState;
		}
		if (this.depthState == 0L) {
			DepthTestFunction test = this.info.getDepthTestFunction();
			// GL leaves depth writes off when the test is disabled
			boolean write = this.info.isWriteDepth() && test != DepthTestFunction.NO_DEPTH_TEST;
			this.depthState = MetalNative.depthStateCreate(this.ctx, MetalFormats.compare(test), write);
		}
		return this.depthState;
	}

	int slotOf(String name) {
		for (int i = 0; i < this.slotNames.length; i++) {
			if (this.slotNames[i].equals(name)) {
				return i;
			}
		}
		return -1;
	}

	void close() {
		for (long state : this.states.values()) {
			if (state != 0L) {
				MetalNative.release(state);
			}
		}
		this.states.clear();
		if (this.depthState != 0L) {
			MetalNative.release(this.depthState);
		}
		if (this.noDepthState != 0L) {
			MetalNative.release(this.noDepthState);
		}
		if (this.vertexLibrary != 0L) {
			MetalNative.release(this.vertexLibrary);
		}
		if (this.fragmentLibrary != 0L) {
			MetalNative.release(this.fragmentLibrary);
		}
	}

	/** [buffers, attributes] parts of m2m_pipeline_create's layout; vanilla uses one interleaved vertex buffer. */
	private static int[] vertexLayout(VertexFormat format) {
		List<VertexFormatElement> elements = format.getElements();
		if (elements.isEmpty() || format.getVertexSize() == 0) {
			return new int[] {0, 0};
		}
		int[] offsets = format.getOffsetsByElement();
		int[] layout = new int[1 + 4 + 1 + elements.size() * 4];
		int i = 0;
		layout[i++] = 1;
		layout[i++] = VERTEX_BUFFER_BASE;
		layout[i++] = format.getVertexSize();
		layout[i++] = 1; // per vertex
		layout[i++] = 1;
		layout[i++] = elements.size();
		for (int location = 0; location < elements.size(); location++) {
			VertexFormatElement element = elements.get(location);
			layout[i++] = location;
			layout[i++] = VERTEX_BUFFER_BASE;
			layout[i++] = offsets[element.id()];
			layout[i++] = MetalFormats.vertexFormat(element);
		}
		return layout;
	}

	/** [count, pixelFormat, mask, blend, src, dst, op, srcA, dstA, opA]; the pixel format is filled in per pass. */
	private static int[] colorState(RenderPipeline info) {
		int mask = (info.isWriteColor() ? 8 | 4 | 2 : 0) | (info.isWriteAlpha() ? 1 : 0);
		int[] color = {1, 0, mask, 0, 1, 0, 0, 1, 0, 0};
		if (info.getColorLogic() == LogicOp.OR_REVERSE) {
			// Metal has no logic ops; the only vanilla user is the inverted crosshair, which this blend reproduces
			color[3] = 1;
			color[4] = MetalFormats.blend(SourceFactor.ONE_MINUS_DST_COLOR);
			color[5] = MetalFormats.blend(DestFactor.ONE_MINUS_SRC_COLOR);
			color[7] = MetalFormats.blend(SourceFactor.ONE);
			color[8] = MetalFormats.blend(DestFactor.ZERO);
		} else if (info.getBlendFunction().isPresent()) {
			BlendFunction blend = info.getBlendFunction().get();
			color[3] = 1;
			color[4] = MetalFormats.blend(blend.sourceColor());
			color[5] = MetalFormats.blend(blend.destColor());
			color[7] = MetalFormats.blend(blend.sourceAlpha());
			color[8] = MetalFormats.blend(blend.destAlpha());
		}
		return color;
	}
}
