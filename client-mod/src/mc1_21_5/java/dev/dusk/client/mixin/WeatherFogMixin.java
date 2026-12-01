package dev.dusk.client.mixin;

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
}
