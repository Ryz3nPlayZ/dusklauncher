package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.FogControl;
import net.minecraft.block.Block;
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

/**
 * Fog Control: once setupFog has set up the fog for this pass, work out which
 * of its branches ran (same order as vanilla: blindness, the thick cloud fog,
 * water, lava, distance) and, if that kind is hidden, push the fog out of
 * sight. The sky pass (mode -1) keeps its distance fog, which is what blends
 * the sky into the horizon.
 */
@Mixin(GameRenderer.class)
public abstract class FogControlMixin {
    @Shadow private Minecraft minecraft;
    @Shadow private boolean thiccFog;

    @Inject(method = "setupFog", at = @At("TAIL"))
    private void dusk$fogControl(int mode, float tickDelta, CallbackInfo ci) {
        Entity camera = minecraft.getCamera();
        if (camera == null || minecraft.world == null) return;
        FogControl.Fog kind;
        if (camera instanceof LivingEntity && ((LivingEntity) camera).hasStatusEffect(StatusEffect.BLINDNESS)) {
            kind = FogControl.Fog.BLINDNESS;
        } else if (thiccFog) {
            return;
        } else {
            Block block = Camera.getBlockInside(minecraft.world, camera, tickDelta);
            if (block.getMaterial() == Material.WATER) kind = FogControl.Fog.WATER;
            else if (block.getMaterial() == Material.LAVA) kind = FogControl.Fog.LAVA;
            else if (mode == -1) return;
            else kind = FogControl.Fog.ATMOSPHERIC;
        }
        if (!FogControl.hides(kind)) return;
        GlStateManager.fogMode(9729); // GL_LINEAR, so the exp-fog densities stop counting
        GlStateManager.fogStart(1.0E6F);
        GlStateManager.fogEnd(1.0E6F + 1.0F);
    }
}
