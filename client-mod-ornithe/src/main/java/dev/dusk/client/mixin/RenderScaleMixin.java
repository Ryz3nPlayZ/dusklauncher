package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.RenderScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.pipeline.RenderTarget;
import net.minecraft.client.render.platform.GLX;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Render Scale on 1.8.9: around renderWorld, the game's render target and
 * window size are a smaller target and its size, so everything the world pass
 * reads (viewport, rebinds, motion blur copies) stays consistent; afterwards
 * the real ones come back and the small image is stretched onto the real
 * target, before entity outlines, post shaders and the HUD.
 */
@Mixin(GameRenderer.class)
public abstract class RenderScaleMixin {
    @Unique private static RenderTarget dusk$small, dusk$real;
    @Unique private static int dusk$realW, dusk$realH;

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;renderWorld(FJ)V"))
    private void dusk$scaleWorld(float tickDelta, long startTime, CallbackInfo ci) {
        float f = RenderScale.factor();
        Minecraft mc = Minecraft.getInstance();
        if (f >= 1f || !GLX.useFbo()) return;
        int w = Math.max(1, Math.round(mc.width * f)), h = Math.max(1, Math.round(mc.height * f));
        if (dusk$small == null) {
            dusk$small = new RenderTarget(w, h, true);
            dusk$small.setClearColor(0F, 0F, 0F, 0F);
        } else if (dusk$small.viewWidth != w || dusk$small.viewHeight != h) {
            dusk$small.resize(w, h);
        }
        dusk$small.setFilterMode(RenderScale.sharp() ? GL11.GL_NEAREST : GL11.GL_LINEAR);
        dusk$real = mc.getRenderTarget();
        dusk$realW = mc.width;
        dusk$realH = mc.height;
        ((RenderTargetAccessor) mc).dusk$setRenderTarget(dusk$small);
        mc.width = w;
        mc.height = h;
        dusk$small.bindWrite(true);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;renderWorld(FJ)V", shift = At.Shift.AFTER))
    private void dusk$stretchWorld(float tickDelta, long startTime, CallbackInfo ci) {
        RenderTarget real = dusk$real;
        if (real == null) return;
        dusk$real = null;
        Minecraft mc = Minecraft.getInstance();
        ((RenderTargetAccessor) mc).dusk$setRenderTarget(real);
        mc.width = dusk$realW;
        mc.height = dusk$realH;
        real.bindWrite(true);
        dusk$small.draw(mc.width, mc.height);
    }
}
