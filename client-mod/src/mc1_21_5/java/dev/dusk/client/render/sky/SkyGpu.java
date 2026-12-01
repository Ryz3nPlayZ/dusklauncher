package dev.dusk.client.render.sky;

import com.mojang.blaze3d.buffers.BufferType;
import com.mojang.blaze3d.buffers.BufferUsage;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.dusk.client.compat.Compat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;

import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * 1.21.5's SkyGpu: the first render-pass API, where the model-view and the
 * colour come from RenderSystem's state rather than a uniform buffer (as
 * vanilla's stars do on this version).
 */
public final class SkyGpu {
    private static final RenderPipeline[] pipelines = new RenderPipeline[CustomSkyEngine.BLEND_COUNT];
    private static boolean failed;
    private static GpuBuffer cube;

    private SkyGpu() {}

    public static void draw(ResourceLocation texture, int blend, Matrix4f modelView, Vector4f color) {
        RenderPipeline pipeline = pipeline(blend);
        GpuBuffer vertices = cube();
        if (pipeline == null || vertices == null) return;
        Minecraft mc = Minecraft.getInstance();
        AbstractTexture tex = mc.getTextureManager().getTexture(texture);
        RenderTarget target = Compat.mainTarget(mc);
        GpuTexture depth = target.useDepth ? target.getDepthTexture() : null;
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        GpuBuffer indices = quads.getBuffer(CustomSkyEngine.CUBE_INDICES);
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(modelView);
        RenderSystem.setShaderColor(color.x, color.y, color.z, color.w);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(target.getColorTexture(), OptionalInt.empty(), depth, OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            pass.bindSampler("Sampler0", tex.getTexture());
            pass.setVertexBuffer(0, vertices);
            pass.setIndexBuffer(indices, quads.type());
            pass.drawIndexed(0, CustomSkyEngine.CUBE_INDICES);
        } finally {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            stack.popMatrix();
        }
    }

    private static GpuBuffer cube() {
        if (cube != null) return cube;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(DefaultVertexFormat.POSITION_TEX.getVertexSize() * CustomSkyEngine.CUBE_VERTICES)) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            CustomSkyEngine.cube((x, y, z, u, v) -> builder.addVertex(x, y, z).setUv(u, v));
            try (MeshData mesh = builder.buildOrThrow()) {
                cube = RenderSystem.getDevice().createBuffer(() -> "Dusk custom sky cube", BufferType.VERTICES, BufferUsage.STATIC_WRITE, mesh.vertexBuffer());
            }
        }
        return cube;
    }

    private static RenderPipeline pipeline(int blend) {
        if (pipelines[blend] != null || failed) return pipelines[blend];
        try {
            RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.MATRICES_COLOR_SNIPPET)
                    .withLocation("pipeline/duskclient_sky_" + CustomSkyEngine.blendName(blend))
                    .withVertexShader("core/position_tex")
                    .withFragmentShader("core/position_tex")
                    .withSampler("Sampler0")
                    .withDepthWrite(false)
                    .withCull(false)
                    .withVertexFormat(DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS);
            BlendFunction function = function(blend);
            if (function != null) builder.withBlend(function);
            pipelines[blend] = RenderPipelines.register(builder.build());
            CustomSkyEngine.assignIris(pipelines[blend]);
        } catch (Throwable t) {
            failed = true;
            System.err.println("[DuskClient] custom sky pipeline unavailable: " + t);
        }
        return pipelines[blend];
    }

    private static BlendFunction function(int blend) {
        return switch (blend) {
            case CustomSkyEngine.ALPHA -> new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA);
            case CustomSkyEngine.SUBTRACT -> new BlendFunction(SourceFactor.ONE_MINUS_DST_COLOR, DestFactor.ZERO);
            case CustomSkyEngine.MULTIPLY -> new BlendFunction(SourceFactor.DST_COLOR, DestFactor.ONE_MINUS_SRC_ALPHA);
            case CustomSkyEngine.DODGE -> new BlendFunction(SourceFactor.ONE, DestFactor.ONE);
            case CustomSkyEngine.BURN -> new BlendFunction(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR);
            case CustomSkyEngine.SCREEN -> new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_COLOR);
            case CustomSkyEngine.OVERLAY -> new BlendFunction(SourceFactor.DST_COLOR, DestFactor.SRC_COLOR);
            case CustomSkyEngine.REPLACE -> null;
            default -> new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE);
        };
    }
}
