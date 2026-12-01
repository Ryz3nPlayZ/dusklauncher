package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.AutoReconnect;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.multiplayer.DisconnectedScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Auto Reconnect's buttons on the disconnect screen. */
@Mixin(DisconnectedScreen.class)
public abstract class AutoReconnectMixin extends Screen {
    @Inject(method = "init", at = @At("TAIL"))
    private void dusk$addReconnect(CallbackInfo ci) {
        AutoReconnect.decorate(width, height, buttons);
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void dusk$clickReconnect(ButtonWidget button, CallbackInfo ci) {
        if (AutoReconnect.clicked(button)) ci.cancel();
    }
}
