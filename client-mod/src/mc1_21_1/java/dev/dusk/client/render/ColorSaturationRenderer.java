package dev.dusk.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.modules.render.ColorSaturation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * ColorSaturation's single pass, 1.21-1.21.1: the legacy {@link PostChain}.
 * Like MotionBlurRenderer, the chain file is empty and the one pass is added
 * in code (main -> scratch, then scratch is copied back over main); the program
 * lives at assets/minecraft/shaders/program/duskclient_color_saturation.*.
 */
public final class ColorSaturationRenderer {
    // An empty chain; the motion blur one serves, the pass is added below.
    private static final ResourceLocation CHAIN_ID = ResourceLocation.fromNamespaceAndPath("duskclient", "shaders/post/motion_blur.json");
    private static final String PROGRAM = "duskclient_color_saturation";

    private static RenderTarget scratch;
    private static PostChain chain;
    private static boolean failed;

    private ColorSaturationRenderer() {}

    /** Called by MotionBlurRenderer after the blur, on the render thread. */
    public static void render() {
        if (failed || !ColorSaturation.active()) {
            if (chain != null) release();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RenderTarget main = Compat.mainTarget(mc);
        if (main == null || main.width <= 0 || main.height <= 0) return;
        try {
            ensureChain(mc, main);
            chain.setUniform("Saturation", ColorSaturation.saturation());
            chain.setUniform("Contrast", ColorSaturation.contrast());
            chain.setUniform("Brightness", ColorSaturation.brightness());
            chain.setUniform("Hue", ColorSaturation.hue());
            chain.process(0);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scratch.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0, 0, scratch.width, scratch.height, 0, 0, main.width, main.height,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
            main.bindWrite(true);
        } catch (Exception e) {
            failed = true;
            DuskClient.LOGGER.error("Color saturation disabled after a render error", e);
            release();
        }
    }

    /** (Re)builds the scratch target and the chain whenever the main target changes size. */
    private static void ensureChain(Minecraft mc, RenderTarget main) throws Exception {
        int width = main.width, height = main.height;
        if (chain != null && scratch.width == width && scratch.height == height) return;
        release();
        scratch = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        scratch.setClearColor(0, 0, 0, 0);
        PostChain c = new PostChain(mc.getTextureManager(), mc.getResourceManager(), main, CHAIN_ID);
        c.addPass(PROGRAM, main, scratch, false);
        c.resize(width, height);
        chain = c;
    }

    private static void release() {
        if (chain != null) chain.close();
        if (scratch != null) scratch.destroyBuffers();
        chain = null;
        scratch = null;
    }
}
