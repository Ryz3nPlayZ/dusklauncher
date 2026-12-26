package dev.dusk.client.mixin;

import dev.dusk.client.render.sky.CustomSkyRenderer;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.effect.StatusEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Custom skies: the fog takes the sky's own colour. Water, lava and blindness keep theirs. */
@Mixin(GameRenderer.class)
public abstract class SkyFogMixin {
    @Shadow private Minecraft minecraft;
    @Shadow private float fogRed;
    @Shadow private float fogGreen;
    @Shadow private float fogBlue;

    @Inject(method = "setupClearColor", at = @At("TAIL"))
    private void dusk$skyFog(float tickDelta, CallbackInfo ci) {
        Entity camera = minecraft.getCamera();
        if (camera == null || minecraft.world == null) return;
        if (camera instanceof LivingEntity && ((LivingEntity) camera).hasStatusEffect(StatusEffect.BLINDNESS)) return;
        Material inside = Camera.getBlockInside(minecraft.world, camera, tickDelta).getMaterial();
        if (inside == Material.WATER || inside == Material.LAVA) return;
        int vanilla = byteOf(fogRed) << 16 | byteOf(fogGreen) << 8 | byteOf(fogBlue);
        int rgb = CustomSkyRenderer.fogColor(minecraft.world, camera.yaw, vanilla);
        if (rgb == vanilla) return;
        fogRed = (rgb >> 16 & 255) / 255f;
        fogGreen = (rgb >> 8 & 255) / 255f;
        fogBlue = (rgb & 255) / 255f;
        GlStateManager.clearColor(fogRed, fogGreen, fogBlue, 0);
    }

    private static int byteOf(float c) {
        return Math.round(Math.max(0, Math.min(1, c)) * 255);
    }
}
