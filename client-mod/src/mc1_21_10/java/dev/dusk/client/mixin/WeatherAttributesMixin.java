package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.render.WeatherChanger;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * PolyWeather before 1.21.11: there is no environment attribute system yet,
 * so sky colour, cloud colour and sky darkening read the client level's rain
 * and thunder directly. Same name as the 1.21.11 mixin so every version lists
 * the same set.
 */
@Mixin(ClientLevel.class)
public class WeatherAttributesMixin {
    @WrapOperation(
            method = {"getSkyDarken", "getCloudColor", "getSkyColor"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float duskclient$rain(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.precipitationStrength(delta);
        return original.call(level, delta);
    }

    @WrapOperation(
            method = {"getSkyDarken", "getCloudColor", "getSkyColor"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getThunderLevel(F)F"))
    private float duskclient$thunder(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.stormStrength(delta);
        return original.call(level, delta);
    }
}
