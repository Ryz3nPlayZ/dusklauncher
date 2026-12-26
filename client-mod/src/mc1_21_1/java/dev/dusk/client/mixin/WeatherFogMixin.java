package dev.dusk.client.mixin;

import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Shadow;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector4f;
import net.minecraft.client.Camera;
import dev.dusk.client.render.sky.CustomSkyEngine;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.render.WeatherChanger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** PolyWeather on 1.21-1.21.1: rain and thunder darken the fog colour. */
@Mixin(FogRenderer.class)
public class WeatherFogMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @WrapOperation(
            method = "setupColor",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private static float duskclient$weatherFog(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.precipitationStrength(delta);
        return original.call(level, delta);
    }

    @WrapOperation(
            method = "setupColor",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getThunderLevel(F)F"))
    private static float duskclient$thunderFog(ClientLevel level, float delta, Operation<Float> original) {
        if (WeatherChanger.active()) return WeatherChanger.stormStrength(delta);
        return original.call(level, delta);
    }

    /** Custom skies: the fog takes the sky's own colour, so the two meet without a seam. */
    @Inject(method = "setupColor", at = @At("TAIL"))
    private static void duskclient$skyFog(Camera camera, float partialTick, ClientLevel level, int renderDistance,
                                          float darkness, CallbackInfo ci) {
        Vector4f color = new Vector4f(fogRed, fogGreen, fogBlue, 0);
        CustomSkyEngine.tint(camera, level, color);
        fogRed = color.x;
        fogGreen = color.y;
        fogBlue = color.z;
        RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0);
    }
}
