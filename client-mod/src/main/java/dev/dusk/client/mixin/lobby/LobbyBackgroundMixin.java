package dev.dusk.client.mixin.lobby;

import dev.dusk.client.gui.DuskLobbyScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The lobby shows the last world crisp: no blur and no dark menu texture
 * over the panorama, unless the player turns blur on. Names cover 1.21.x
 * ({@code render*}) and 26.x ({@code extract*}); a version missing one is
 * skipped.
 */
@Mixin(Screen.class)
public abstract class LobbyBackgroundMixin {
    @Inject(method = {"renderBlurredBackground", "renderMenuBackground", "extractBlurredBackground", "extractMenuBackground"},
            at = @At("HEAD"), cancellable = true, require = 0)
    private void duskclient$crispLobby(CallbackInfo ci) {
        if ((Object) this instanceof DuskLobbyScreen && DuskLobbyScreen.crispBackdrop()) ci.cancel();
    }
}
