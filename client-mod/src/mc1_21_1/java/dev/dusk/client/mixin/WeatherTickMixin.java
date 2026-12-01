package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.render.WeatherChanger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * PolyWeather on 1.21-1.21.1, before WeatherEffectRenderer existed: which
 * precipitation each column counts as, the ground splash particles and how
 * loud the ambient loop is, all in LevelRenderer.
 */
@Mixin(LevelRenderer.class)
public class WeatherTickMixin {
    @WrapOperation(
            method = {"renderSnowAndRain", "tickRain"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation duskclient$precipitation(Biome biome, BlockPos pos, Operation<Biome.Precipitation> original) {
        if (!WeatherChanger.active()) return original.call(biome, pos);
        if (WeatherChanger.isSnowy()) return Biome.Precipitation.SNOW;
        if (WeatherChanger.isRainy()) return Biome.Precipitation.RAIN;
        return Biome.Precipitation.NONE;
    }

    /** Lets rain fall in a desert, as the later per-column check does. */
    @WrapOperation(
            method = "renderSnowAndRain",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Biome;hasPrecipitation()Z"))
    private boolean duskclient$hasPrecipitation(Biome biome, Operation<Boolean> original) {
        return WeatherChanger.active() || original.call(biome);
    }

    /** Snow draws its own particles, and clear weather should have none. */
    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void duskclient$cancelGroundParticles(CallbackInfo ci) {
        if (WeatherChanger.active() && (!WeatherChanger.isRainy() || WeatherChanger.isSnowy())) ci.cancel();
    }

    @WrapOperation(
            method = "tickRain",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float duskclient$soundStrength(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active() && WeatherChanger.sounds()) return WeatherChanger.precipitationStrength(delta);
        return original.call(level, delta);
    }
}
