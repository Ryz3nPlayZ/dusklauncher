package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.NoPumpkinBlur;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No Pumpkin Blur: skips the pumpkin overlay, leaving the rest of the HUD alone. */
@Mixin(GameGui.class)
public abstract class PumpkinOverlayMixin {
    @Inject(method = "renderPumpkinOverlay", at = @At("HEAD"), cancellable = true)
    private void dusk$noPumpkinBlur(Window window, CallbackInfo ci) {
        if (NoPumpkinBlur.active()) ci.cancel();
    }
}
