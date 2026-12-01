package dev.dusk.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.math.Axis;
import dev.dusk.client.render.sky.CustomSkyEngine;
import dev.dusk.client.render.sky.SkyGpu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Custom skies on 1.21.2-1.21.3: the sky draws immediately through the
 * Tesselator, so the layers go in at the head of the sun/moon/stars call
 * (after the sunrise glow) and after the End's sky box.
 */
@Mixin(SkyRenderer.class)
public class CustomSkyMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void duskclient$reloadSkies(CallbackInfo ci) {
        CustomSkyEngine.markDirty();
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"))
    private void duskclient$drawSkies(PoseStack poseStack, Tesselator tesselator, float timeOfDay, int moonPhase,
                                      float rainBrightness, float starBrightness, FogParameters fog, CallbackInfo ci) {
        if (!duskclient$extract(timeOfDay * Mth.TWO_PI, rainBrightness) || !CustomSkyEngine.has(false)) return;
        Matrix4f base = new Matrix4f(RenderSystem.getModelViewStack()).mul(poseStack.last().pose())
                .rotate(Axis.YP.rotationDegrees(-90));
        CustomSkyEngine.draw(false, base, SkyGpu::draw);
    }

    @Inject(method = "renderEndSky", at = @At("TAIL"))
    private void duskclient$drawEndSkies(PoseStack poseStack, CallbackInfo ci) {
        if (!duskclient$extract(0, 1) || !CustomSkyEngine.has(true)) return;
        CustomSkyEngine.draw(true, new Matrix4f(RenderSystem.getModelViewStack()).mul(poseStack.last().pose()), SkyGpu::draw);
    }

    private static boolean duskclient$extract(float sunAngle, float rainBrightness) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return false;
        CustomSkyEngine.extract(level, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false), sunAngle, rainBrightness);
        return true;
    }
}
