package dev.dusk.client.mixin.tweaks;

import dev.dusk.client.modules.misc.BackgroundFps;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.21.1: caps the frame limit while the window is in the background (no FramerateLimitTracker yet). */
@Mixin(Minecraft.class)
public class BackgroundFpsMixin {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void duskclient$cap(CallbackInfoReturnable<Integer> cir) {
        int limit = BackgroundFps.limit(cir.getReturnValueI());
        if (limit != cir.getReturnValueI()) cir.setReturnValue(limit);
    }
}
