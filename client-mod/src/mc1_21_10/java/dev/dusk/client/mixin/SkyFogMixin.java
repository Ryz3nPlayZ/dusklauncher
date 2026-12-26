package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.dusk.client.render.sky.CustomSkyEngine;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Custom skies: the fog takes the sky's own colour, so the two meet without a seam. */
@Mixin(FogRenderer.class)
public class SkyFogMixin {
    @ModifyReturnValue(method = "computeFogColor", at = @At("RETURN"))
    private Vector4f duskclient$skyFog(Vector4f color, Camera camera, float partialTick, ClientLevel level,
                                       int renderDistance, float darkness, boolean flag) {
        CustomSkyEngine.tint(camera, level, color);
        return color;
    }
}
