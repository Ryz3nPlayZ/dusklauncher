package dev.dusk.client.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.mixin.PostChainAccessor;
import dev.dusk.client.mixin.PostPassAccessor;
import dev.dusk.client.modules.render.ColorSaturation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;

/**
 * ColorSaturation's single pass, 1.21.6-1.21.10: the grade runs over the main
 * target once the level (and motion blur) is drawn and before the GUI goes
 * on. Same chain and shader as 1.21.11; the uniform block is a buffer we own,
 * written the way MotionBlurRenderer writes its own, and the chain's swap
 * target comes from a small pool of our own.
 */
public final class ColorSaturationRenderer {
    private static final ResourceLocation CHAIN_ID = ResourceLocation.fromNamespaceAndPath("duskclient", "color_saturation");
    private static final String UNIFORM_BLOCK = "SaturationConfig";
    /** Four floats, each 4-byte aligned in std140. */
    private static final int UBO_SIZE = 16;

    private static final ByteBuffer data = BufferUtils.createByteBuffer(UBO_SIZE).order(ByteOrder.nativeOrder());
    private static final CrossFrameResourcePool pool = new CrossFrameResourcePool(3);
    private static PostChain chain;
    private static GpuBuffer ubo;
    private static boolean failed;

    private ColorSaturationRenderer() {}

    /** Called by MotionBlurRenderer after the blur, on the render thread. */
    @SuppressWarnings("deprecation") // PostChain.process is the immediate (non-frame-graph) path
    public static void render() {
        if (failed || !ColorSaturation.active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RenderTarget main = Compat.mainTarget(mc);
        if (main == null) return;

        PostChain current = mc.getShaderManager().getPostChain(CHAIN_ID, LevelTargetBundle.MAIN_TARGETS);
        if (current == null) {
            failed = true; // getPostChain already logged the compile error
            DuskClient.LOGGER.warn("Color saturation disabled: post chain {} failed to load", CHAIN_ID);
            return;
        }
        List<PostPass> passes = ((PostChainAccessor) current).duskclient$passes();
        if (passes.isEmpty()) return;
        Map<String, GpuBuffer> blocks = ((PostPassAccessor) passes.getFirst()).duskclient$customUniforms();
        if (!blocks.containsKey(UNIFORM_BLOCK)) return;
        try {
            if (current != chain || ubo == null || ubo.isClosed()) {
                chain = current;
                ubo = RenderSystem.getDevice().createBuffer(() -> "duskclient colour saturation uniforms",
                        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UBO_SIZE);
                GpuBuffer old = blocks.put(UNIFORM_BLOCK, ubo);
                if (old != null && old != ubo && !old.isClosed()) old.close();
            }
            // std140 order — must match the GLSL block declaration
            data.clear();
            data.putFloat(ColorSaturation.saturation()).putFloat(ColorSaturation.contrast())
                    .putFloat(ColorSaturation.brightness()).putFloat(ColorSaturation.hue()).flip();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(ubo.slice(), data);
            current.process(main, pool);
            pool.endFrame();
        } catch (RuntimeException e) {
            failed = true;
            DuskClient.LOGGER.error("Color saturation disabled after a render error", e);
        }
    }
}
