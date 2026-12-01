package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.FogControl;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogParameters;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * BactroMod's fog switches, 1.21.2–1.21.5 flavour: one static setupFog picks
 * the fog in the same order the 1.21.6+ environments do (lava, powder snow,
 * blindness/darkness, water, then distance), so we work out which one it
 * used and push the returned distances out to infinity. Distance fog keeps
 * the sky pass, or the horizon would render as a hard edge.
 */
@Mixin(value = FogRenderer.class, priority = 1500)
public class FogMixin {
    @Inject(method = "setupFog", at = @At("RETURN"), cancellable = true)
    private static void duskclient$hideFog(Camera camera, FogRenderer.FogMode mode, Vector4f color, float renderDistance,
                                           boolean bossFog, float partialTick, CallbackInfoReturnable<FogParameters> cir) {
        FogControl.Fog kind = duskclient$kind(camera, bossFog);
        if (kind == null || !FogControl.hides(kind)) return;
        if (kind == FogControl.Fog.ATMOSPHERIC && mode == FogRenderer.FogMode.FOG_SKY) return;
        FogParameters fog = cir.getReturnValue();
        cir.setReturnValue(new FogParameters(Float.MAX_VALUE, Float.MAX_VALUE, fog.shape(),
                fog.red(), fog.green(), fog.blue(), fog.alpha()));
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
