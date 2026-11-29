package dev.dusk.client.mixin;

import dev.dusk.client.DuskClient;
import dev.dusk.client.gui.DuskSettingsScreen;
import dev.dusk.client.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.options.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The settings key opens Dusk's settings from the pause menu too (key bindings don't fire on screens). */
@Mixin(Screen.class)
public abstract class PauseMenuKeyMixin {
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void dusk$menuKey(char chr, int key, CallbackInfo ci) {
        if (!((Object) this instanceof GameMenuScreen pause)) return;
        KeyBinding menuKey = DuskClient.settingsKey();
        if (menuKey == null || key == 0 || key != menuKey.getKeyCode()) return;
        ci.cancel();
        Guard.run("menu key", null, () -> Minecraft.getInstance().openScreen(new DuskSettingsScreen(pause)));
    }
}
