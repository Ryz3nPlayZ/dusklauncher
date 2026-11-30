package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.ConfirmDisconnect;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Confirm Disconnect: the pause menu's Disconnect / Save and Quit button asks first. */
@Mixin(GameMenuScreen.class)
public abstract class ConfirmDisconnectMixin extends Screen {
    @Unique private static boolean dusk$bypass;

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void dusk$confirm(ButtonWidget button, CallbackInfo ci) {
        if (button.id != 1 || dusk$bypass) return;
        if (ConfirmDisconnect.holdBack(button, () -> dusk$press(button))) ci.cancel();
    }

    @Unique
    private void dusk$press(ButtonWidget button) {
        dusk$bypass = true;
        try {
            buttonClicked(button);
        } finally {
            dusk$bypass = false;
        }
    }
}
