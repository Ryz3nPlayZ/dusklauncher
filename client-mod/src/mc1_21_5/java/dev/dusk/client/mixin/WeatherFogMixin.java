package dev.dusk.client.mixin;

import org.joml.Vector4f;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import dev.dusk.client.render.sky.CustomSkyEngine;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.render.WeatherChanger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** PolyWeather on 1.21.2-1.21.5: rain and thunder darken the fog colour. */
@Mixin(FogRenderer.class)
public class WeatherFogMixin {
    @WrapOperation(
            method = "computeFogColor",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private static float duskclient$weatherFog(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.precipitationStrength(delta);
        return original.call(level, delta);
    }

    @WrapOperation(
            method = "computeFogColor",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getThunderLevel(F)F"))
    private static float duskclient$thunderFog(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.stormStrength(delta);
        return original.call(level, delta);
    }

    /** Custom skies: the fog takes the sky's own colour, so the two meet without a seam. */
    @ModifyReturnValue(method = "computeFogColor", at = @At("RETURN"))
    private static Vector4f duskclient$skyFog(Vector4f color, Camera camera, float partialTick, ClientLevel level,
                                              int renderDistance, float darkness) {
        CustomSkyEngine.tint(camera, level, color);
        return color;
    }
}
