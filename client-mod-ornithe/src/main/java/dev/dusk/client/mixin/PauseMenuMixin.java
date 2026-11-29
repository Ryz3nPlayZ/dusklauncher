package dev.dusk.client.mixin;

import dev.dusk.client.gui.DuskSettingsScreen;
import dev.dusk.client.util.Guard;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The pause menu's "Dusk Client" button, in the free row under Achievements/Statistics, as on Forge. */
@Mixin(GameMenuScreen.class)
public abstract class PauseMenuMixin extends Screen {
    @Unique
    private static final int dusk$BUTTON_ID = 0x6475;

    @Inject(method = "init", at = @At("TAIL"))
    private void dusk$addButton(CallbackInfo ci) {
        Guard.run("pause menu button", null, () ->
                buttons.add(new ButtonWidget(dusk$BUTTON_ID, width / 2 - 100, height / 4 + 56, 200, 20, "Dusk Client")));
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void dusk$clicked(ButtonWidget button, CallbackInfo ci) {
        if (button.id != dusk$BUTTON_ID) return;
        ci.cancel();
        Guard.run("pause menu button", null, () -> minecraft.openScreen(new DuskSettingsScreen(this)));
    }
}
