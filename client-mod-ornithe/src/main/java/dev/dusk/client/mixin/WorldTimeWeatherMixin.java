package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.TimeChanger;
import dev.dusk.client.modules.render.WeatherChanger;
import net.minecraft.world.World;
import net.minecraft.world.WorldData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Time Changer's sky time and Weather Changer's rain and thunder, on the client world only. */
@Mixin(World.class)
public abstract class WorldTimeWeatherMixin {
    @Shadow @Final public boolean isClient;

    @Redirect(method = {"getTimeOfDay(F)F", "getMoonPhase"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/WorldData;getTimeOfDay()J"))
    private long dusk$timeChanger(WorldData data) {
        long time = data.getTimeOfDay();
        return isClient ? TimeChanger.dayTime(time) : time;
    }

    @Inject(method = "getRain", at = @At("HEAD"), cancellable = true)
    private void dusk$weatherRain(float delta, CallbackInfoReturnable<Float> cir) {
        if (isClient && WeatherChanger.active()) cir.setReturnValue(WeatherChanger.precipitationStrength(delta));
    }

    @Inject(method = "getThunder", at = @At("HEAD"), cancellable = true)
    private void dusk$weatherThunder(float delta, CallbackInfoReturnable<Float> cir) {
        if (isClient && WeatherChanger.active()) cir.setReturnValue(WeatherChanger.stormStrength(delta));
    }
}
