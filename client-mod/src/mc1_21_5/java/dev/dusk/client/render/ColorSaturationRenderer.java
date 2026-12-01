package dev.dusk.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.systems.RenderPass;
import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.modules.render.ColorSaturation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;

/**
 * ColorSaturation's single pass, 1.21.5: the grade runs over the main target
 * once the level (and motion blur) is drawn and before the GUI goes on. Plain
 * uniforms, set through the RenderPass consumer PostChain.process takes; the
 * effect json names them without values so its defaults don't override ours.
 */
public final class ColorSaturationRenderer {
    private static final ResourceLocation CHAIN_ID = ResourceLocation.fromNamespaceAndPath("duskclient", "color_saturation");
    private static final CrossFrameResourcePool pool = new CrossFrameResourcePool(3);
    private static boolean failed;

    private ColorSaturationRenderer() {}

    /** Called by MotionBlurRenderer after the blur, on the render thread. */
    public static void render() {
        if (failed || !ColorSaturation.active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RenderTarget main = Compat.mainTarget(mc);
        if (main == null) return;

        PostChain chain = mc.getShaderManager().getPostChain(CHAIN_ID, LevelTargetBundle.MAIN_TARGETS);
        if (chain == null) {
            failed = true; // getPostChain already logged the compile error
            DuskClient.LOGGER.warn("Color saturation disabled: post chain {} failed to load", CHAIN_ID);
            return;
        }
        float saturation = ColorSaturation.saturation(), contrast = ColorSaturation.contrast(),
                brightness = ColorSaturation.brightness(), hue = ColorSaturation.hue();
        try {
            chain.process(main, pool, (RenderPass rp) -> {
                rp.setUniform("Saturation", saturation);
                rp.setUniform("Contrast", contrast);
                rp.setUniform("Brightness", brightness);
                rp.setUniform("Hue", hue);
            });
            pool.endFrame();
        } catch (RuntimeException e) {
            failed = true;
            DuskClient.LOGGER.error("Color saturation disabled after a render error", e);
        }
    }
}
