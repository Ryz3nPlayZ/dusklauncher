package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.render.WeatherChanger;
import dev.dusk.client.render.sky.CustomSkyEngine;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * PolyWeather: rain darkens the fog and pulls it in, and thunder darkens it
 * further. Both come off the level's own levels, so the picked weather has to
 * be substituted here as well for the distance to match the sky.
 */
@Mixin(AtmosphericFogEnvironment.class)
public class WeatherFogMixin {
    @WrapOperation(
            method = {"getBaseColor", "updateRainFogState"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float duskclient$weatherFog(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.precipitationStrength(delta);
        return original.call(level, delta);
    }

    @WrapOperation(
            method = "getBaseColor",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getThunderLevel(F)F"))
    private float duskclient$thunderFog(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.stormStrength(delta);
        return original.call(level, delta);
    }

    /** Custom skies: the fog takes the sky's own colour, so the two meet without a seam. */
    @ModifyReturnValue(method = "getBaseColor", at = @At("RETURN"))
    private Vector3fc duskclient$skyFog(Vector3fc color, ClientLevel level, Camera camera, int renderDistance, float partialTick) {
        int vanilla = Math.round(color.x() * 255) << 16 | Math.round(color.y() * 255) << 8 | Math.round(color.z() * 255);
        int rgb = CustomSkyEngine.fogColor(level, camera.yRot(), vanilla);
        if (rgb == vanilla) return color;
        return new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }
}
