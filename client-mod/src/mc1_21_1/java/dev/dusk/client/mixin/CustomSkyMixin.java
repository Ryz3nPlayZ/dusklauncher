package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.dusk.client.render.sky.CustomSkyEngine;
import dev.dusk.client.render.sky.SkyGpu;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Custom skies on 1.21-1.21.1, where LevelRenderer still draws the sky
 * itself: the layers go in after the sunrise glow (just before the sun's
 * blend is set) and after the End's sky box, and the packs are read again
 * on each resource reload.
 */
@Mixin(LevelRenderer.class)
public class CustomSkyMixin {
    @Inject(method = "onResourceManagerReload", at = @At("TAIL"))
    private void duskclient$reloadSkies(CallbackInfo ci) {
        CustomSkyEngine.markDirty();
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;blendFuncSeparate(Lcom/mojang/blaze3d/platform/GlStateManager$SourceFactor;Lcom/mojang/blaze3d/platform/GlStateManager$DestFactor;Lcom/mojang/blaze3d/platform/GlStateManager$SourceFactor;Lcom/mojang/blaze3d/platform/GlStateManager$DestFactor;)V"))
    private void duskclient$drawSkies(Matrix4f modelView, Matrix4f projection, float partialTick, Camera camera, boolean foggy,
                                      Runnable setupFog, CallbackInfo ci, @Local PoseStack poseStack) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        CustomSkyEngine.extract(level, partialTick, level.getSunAngle(partialTick), 1 - level.getRainLevel(partialTick));
        if (!CustomSkyEngine.has(false)) return;
        Matrix4f base = new Matrix4f(RenderSystem.getModelViewStack()).mul(poseStack.last().pose())
                .rotate(Axis.YP.rotationDegrees(-90));
        CustomSkyEngine.draw(false, base, SkyGpu::draw);
        // vanilla's sun and moon carry on with the state it set before the glow
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
    }

    @Inject(method = "renderEndSky", at = @At("TAIL"))
    private void duskclient$drawEndSkies(PoseStack poseStack, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        CustomSkyEngine.extract(mc.level, mc.getTimer().getGameTimeDeltaPartialTick(false), 0, 1);
        if (!CustomSkyEngine.has(true)) return;
        CustomSkyEngine.draw(true, new Matrix4f(RenderSystem.getModelViewStack()).mul(poseStack.last().pose()), SkyGpu::draw);
    }
}
