package dev.dusk.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.dusk.client.render.sky.CustomSkyEngine;
import dev.dusk.client.render.sky.SkyGpu;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.SkyRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Custom skies on 1.21.9-1.21.10: the same render-state hooks as 1.21.11,
 * with the older extractRenderState (camera position) and
 * renderSunMoonAndStars (time of day, moon phase) signatures.
 */
@Mixin(SkyRenderer.class)
public class CustomSkyMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void duskclient$reloadSkies(CallbackInfo ci) {
        CustomSkyEngine.markDirty();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void duskclient$extractSkies(ClientLevel level, float partialTick, Vec3 cameraPos, SkyRenderState state, CallbackInfo ci) {
        CustomSkyEngine.extract(level, partialTick, state.sunAngle, state.rainBrightness);
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"))
    private void duskclient$drawSkies(PoseStack poseStack, float timeOfDay, int moonPhase, float rainBrightness, float starBrightness,
                                      CallbackInfo ci) {
        if (!CustomSkyEngine.has(false)) return;
        Matrix4f base = new Matrix4f(RenderSystem.getModelViewStack()).mul(poseStack.last().pose())
                .rotate(Axis.YP.rotationDegrees(-90));
        CustomSkyEngine.draw(false, base, SkyGpu::draw);
    }

    @Inject(method = "renderEndSky", at = @At("TAIL"))
    private void duskclient$drawEndSkies(CallbackInfo ci) {
        if (!CustomSkyEngine.has(true)) return;
        CustomSkyEngine.draw(true, new Matrix4f(RenderSystem.getModelViewStack()), SkyGpu::draw);
    }
}
