package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.HungerInfo;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hunger Info: AppleSkin's hooks around the 1.8.9 status bars. Hearts and
 * shanks share one method there, so the profiler sections mark the spots:
 * "food" is just before the shanks, "air" is after hearts and shanks.
 */
@Mixin(GameGui.class)
public abstract class HungerHudMixin {
    @Shadow private int ticks;

    @Inject(method = "renderStatusBars", at = @At(value = "INVOKE_STRING",
            target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=food"))
    private void dusk$foodPre(Window window, CallbackInfo ci) {
        HungerInfo.onPreRenderFood(window.getWidth() / 2 + 91, window.getHeight() - 39);
    }

    @Inject(method = "renderStatusBars", at = @At(value = "INVOKE_STRING",
            target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=air"))
    private void dusk$barsPost(Window window, CallbackInfo ci) {
        HungerInfo.onRenderBars(window.getWidth() / 2 - 91, window.getWidth() / 2 + 91, window.getHeight() - 39, ticks);
    }
}
