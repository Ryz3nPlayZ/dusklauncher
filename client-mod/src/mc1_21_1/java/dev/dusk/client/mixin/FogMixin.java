package dev.dusk.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.dusk.client.modules.render.FogControl;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * BactroMod's fog switches, 1.21–1.21.1 flavour: setupFog writes the fog
 * straight into RenderSystem, so once it has we overwrite the distances for
 * the fog kinds the player hid (same pick order as the newer versions).
 */
@Mixin(value = FogRenderer.class, priority = 1500)
public class FogMixin {
    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void duskclient$hideFog(Camera camera, FogRenderer.FogMode mode, float renderDistance,
                                           boolean bossFog, float partialTick, CallbackInfo ci) {
        FogControl.Fog kind = duskclient$kind(camera, bossFog);
        if (kind == null || !FogControl.hides(kind)) return;
        if (kind == FogControl.Fog.ATMOSPHERIC && mode == FogRenderer.FogMode.FOG_SKY) return;
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
    }

    @Unique
    private static FogControl.Fog duskclient$kind(Camera camera, boolean bossFog) {
        FogType fluid = camera.getFluidInCamera();
        if (fluid == FogType.LAVA) return FogControl.Fog.LAVA;
        if (fluid == FogType.POWDER_SNOW) return FogControl.Fog.POWDER_SNOW;
        if (camera.getEntity() instanceof LivingEntity living) {
            if (living.hasEffect(MobEffects.BLINDNESS)) return FogControl.Fog.BLINDNESS;
            if (living.hasEffect(MobEffects.DARKNESS)) return FogControl.Fog.DARKNESS;
        }
        if (fluid == FogType.WATER) return FogControl.Fog.WATER;
        return bossFog ? null : FogControl.Fog.ATMOSPHERIC;
    }
}
