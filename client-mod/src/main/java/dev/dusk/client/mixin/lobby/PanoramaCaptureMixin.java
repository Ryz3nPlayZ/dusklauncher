package dev.dusk.client.mixin.lobby;

import dev.dusk.client.compat.LobbyCompat;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * The lobby's own 360° capture: vanilla renders each face at 4096² and
 * shrinks it to 1024²; rendering at 1024² straight away gives the same files
 * in a fraction of the time, so pausing doesn't hitch. Player-run captures
 * (the vanilla command) are left as they are.
 */
@Mixin(Minecraft.class)
public abstract class PanoramaCaptureMixin {
    @ModifyConstant(method = "grabPanoramixScreenshot", constant = @Constant(intValue = 4096), require = 0)
    private int duskclient$lobbySize(int size) {
        return LobbyCompat.capturing ? 1024 : size;
    }

    @ModifyArg(method = "grabPanoramixScreenshot",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Screenshot;grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V"),
            index = 3, require = 0)
    private int duskclient$lobbyDownscale(int downscale) {
        return LobbyCompat.capturing ? 1 : downscale;
    }
}
