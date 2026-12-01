package dev.dusk.client.render.highlight;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.modules.render.BlockHighlight.Depth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.OptionalDouble;
import java.util.OptionalInt;

/** Block Highlight's draws on 1.21.9-1.21.10: each batch is built, uploaded and drawn straight away, with one line width per draw. */
public final class HighlightGpu {
    private static ByteBufferBuilder bytes;
    private static BufferBuilder builder;
    private static RenderPipeline linesAlways, linesHidden, fillAlways, fillHidden;
    private static boolean made, failed;
    private static float width;

    private HighlightGpu() {}

    /** Lines before 1.21.11 have no per-vertex width, so a batch draws at the widest one it was given. */
    public static void noteWidth(float w) {
        if (w > width) width = w;
    }

    public static VertexConsumer begin(boolean lines, Depth depth) {
        width = 0;
        if (bytes == null) bytes = new ByteBufferBuilder(786432);
        builder = lines
                ? new BufferBuilder(bytes, VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL)
                : new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        return builder;
    }

    public static void end(boolean lines, Depth depth) {
        BufferBuilder b = builder;
        builder = null;
        if (b == null) return;
        try (MeshData mesh = b.build()) {
            RenderPipeline pipeline = pipeline(lines, depth);
            if (mesh == null || pipeline == null) return;
            MeshData.DrawState state = mesh.drawState();
            GpuBuffer vertices = state.format().uploadImmediateVertexBuffer(mesh.vertexBuffer());
            RenderSystem.AutoStorageIndexBuffer sequential = RenderSystem.getSequentialBuffer(state.mode());
            GpuBuffer indices = sequential.getBuffer(state.indexCount());
            GpuBufferSlice transform = RenderSystem.getDynamicUniforms()
                    .writeTransform(RenderSystem.getModelViewMatrix(), new Vector4f(1, 1, 1, 1), new Vector3f(), new Matrix4f(), width);
            RenderTarget target = Compat.mainTarget(Minecraft.getInstance());
            GpuTextureView color = RenderSystem.outputColorTextureOverride != null
                    ? RenderSystem.outputColorTextureOverride : target.getColorTextureView();
            GpuTextureView depthView = !target.useDepth ? null : RenderSystem.outputDepthTextureOverride != null
                    ? RenderSystem.outputDepthTextureOverride : target.getDepthTextureView();
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                    .createRenderPass(() -> "Dusk block highlight", color, OptionalInt.empty(), depthView, OptionalDouble.empty())) {
                pass.setPipeline(pipeline);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transform);
                pass.setVertexBuffer(0, vertices);
                pass.setIndexBuffer(indices, sequential.type());
                pass.drawIndexed(0, 0, state.indexCount(), 1);
            }
        }
    }

    /** Batches are drawn as they end here. */
    public static void flush() {}

    private static RenderPipeline pipeline(boolean lines, Depth depth) {
        return switch (depth) {
            case NORMAL -> lines ? RenderPipelines.LINES : RenderPipelines.DEBUG_QUADS;
            case ALWAYS_PASS -> {
                make();
                yield lines ? linesAlways : fillAlways;
            }
            case HIDDEN_ONLY -> {
                make();
                yield lines ? linesHidden : fillHidden;
            }
        };
    }

    private static void make() {
        if (made || failed) return;
        try {
            linesAlways = build(RenderPipelines.LINES_SNIPPET, "lines_always", true);
            linesHidden = build(RenderPipelines.LINES_SNIPPET, "lines_hidden", false);
            fillAlways = build(RenderPipelines.DEBUG_FILLED_SNIPPET, "fill_always", true);
            fillHidden = build(RenderPipelines.DEBUG_FILLED_SNIPPET, "fill_hidden", false);
            made = true;
        } catch (Throwable t) {
            failed = true;
            System.err.println("[DuskClient] block highlight pipelines unavailable: " + t);
        }
    }

    /** Through blocks, or only where something is in front. */
    private static RenderPipeline build(RenderPipeline.Snippet snippet, String name, boolean alwaysPass) {
        return RenderPipelines.register(RenderPipeline.builder(snippet)
                .withLocation("pipeline/duskclient_highlight_" + name)
                .withCull(false)
                .withDepthTestFunction(alwaysPass ? DepthTestFunction.NO_DEPTH_TEST : DepthTestFunction.GREATER_DEPTH_TEST)
                .withDepthWrite(true)
                .build());
    }
}
