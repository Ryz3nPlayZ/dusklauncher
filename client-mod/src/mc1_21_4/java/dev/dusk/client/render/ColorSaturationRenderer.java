package dev.dusk.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.shaders.Uniform;
import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.mixin.PostChainAccessor;
import dev.dusk.client.modules.render.ColorSaturation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CompiledShaderProgram;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * ColorSaturation's single pass, 1.21.2-1.21.4: the grade runs over the main
 * target once the level (and motion blur) is drawn and before the GUI goes on.
 * The program json (shaders/post/color_saturation.json) declares the uniforms;
 * they're set on the compiled program each frame before the chain runs.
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
        try {
            List<PostPass> passes = ((PostChainAccessor) chain).duskclient$passes();
            if (passes.isEmpty()) return;
            CompiledShaderProgram shader = passes.getFirst().getShader();
            set(shader, "Saturation", ColorSaturation.saturation());
            set(shader, "Contrast", ColorSaturation.contrast());
            set(shader, "Brightness", ColorSaturation.brightness());
            set(shader, "Hue", ColorSaturation.hue());
            chain.process(main, pool);
            pool.endFrame();
            main.bindWrite(true);
        } catch (RuntimeException e) {
            failed = true;
            DuskClient.LOGGER.error("Color saturation disabled after a render error", e);
        }
    }

    private static void set(CompiledShaderProgram shader, String name, float value) {
        Uniform u = shader.getUniform(name);
        if (u != null) u.set(value);
    }
}
