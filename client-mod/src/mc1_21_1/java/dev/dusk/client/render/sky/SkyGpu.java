package dev.dusk.client.render.sky;

import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;

/**
 * SkyGpu before render passes (1.21-1.21.1): an immediate-mode textured
 * cube under RenderSystem state, as vanilla's own sky draws on these versions.
 */
public final class SkyGpu {
    private SkyGpu() {}

    public static void draw(ResourceLocation texture, int blend, Matrix4f modelView, Vector4f color) {
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(modelView);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderColor(color.x, color.y, color.z, color.w);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        if (blend == CustomSkyEngine.REPLACE) {
            RenderSystem.disableBlend();
        } else {
            RenderSystem.enableBlend();
            blendFunc(blend);
        }
        try {
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            CustomSkyEngine.cube((x, y, z, u, v) -> builder.addVertex(x, y, z).setUv(u, v));
            BufferUploader.drawWithShader(builder.buildOrThrow());
        } finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            stack.popMatrix();
        }
    }

    private static void blendFunc(int blend) {
        switch (blend) {
            case CustomSkyEngine.ALPHA -> RenderSystem.blendFunc(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA);
            case CustomSkyEngine.SUBTRACT -> RenderSystem.blendFunc(SourceFactor.ONE_MINUS_DST_COLOR, DestFactor.ZERO);
            case CustomSkyEngine.MULTIPLY -> RenderSystem.blendFunc(SourceFactor.DST_COLOR, DestFactor.ONE_MINUS_SRC_ALPHA);
            case CustomSkyEngine.DODGE -> RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
            case CustomSkyEngine.BURN -> RenderSystem.blendFunc(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR);
            case CustomSkyEngine.SCREEN -> RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_COLOR);
            case CustomSkyEngine.OVERLAY -> RenderSystem.blendFunc(SourceFactor.DST_COLOR, DestFactor.SRC_COLOR);
            default -> RenderSystem.blendFunc(SourceFactor.SRC_ALPHA, DestFactor.ONE);
        }
    }
}
