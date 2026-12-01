package dev.dusk.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.dusk.client.render.sky.CustomSkyEngine;
import dev.dusk.client.render.sky.SkyGpu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Custom skies on 1.21.4-1.21.5 (1.21.6-1.21.8 plus the fog argument): no sky render state yet, so the frame's
 * values are read when the sun, moon and stars are drawn. The sunrise glow
 * and the sun and moon share a buffer source here; it's flushed first so the
 * layers go over the glow and under the sun and moon, as on 1.21.11.
 */
@Mixin(SkyRenderer.class)
public class CustomSkyMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void duskclient$reloadSkies(CallbackInfo ci) {
        CustomSkyEngine.markDirty();
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"))
    private void duskclient$drawSkies(PoseStack poseStack, MultiBufferSource.BufferSource buffers, float timeOfDay, int moonPhase,
                                      float rainBrightness, float starBrightness, FogParameters fog, CallbackInfo ci) {
        if (!duskclient$extract(timeOfDay * Mth.TWO_PI, rainBrightness) || !CustomSkyEngine.has(false)) return;
        buffers.endBatch();
        Matrix4f base = new Matrix4f(RenderSystem.getModelViewStack()).mul(poseStack.last().pose())
                .rotate(Axis.YP.rotationDegrees(-90));
        CustomSkyEngine.draw(false, base, SkyGpu::draw);
    }

    @Inject(method = "renderEndSky", at = @At("TAIL"))
    private void duskclient$drawEndSkies(CallbackInfo ci) {
        if (!duskclient$extract(0, 1) || !CustomSkyEngine.has(true)) return;
        CustomSkyEngine.draw(true, new Matrix4f(RenderSystem.getModelViewStack()), SkyGpu::draw);
    }

    private static boolean duskclient$extract(float sunAngle, float rainBrightness) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return false;
        CustomSkyEngine.extract(level, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false), sunAngle, rainBrightness);
        return true;
    }
}
