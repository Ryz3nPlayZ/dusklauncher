package dev.dusk.client.mixin;

import dev.dusk.client.config.DuskConfig;
import dev.dusk.client.gui.DuskLobbyScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Routes the vanilla title screen to our themed menu while no world is
 * loaded. 26.x moved screen ownership from Minecraft to Gui. Safe from
 * recursion: neither the lobby nor DuskTitleScreen is a TitleScreen, so the re-entrant
 * setScreen call passes through untouched.
 */
@Mixin(Gui.class)
public abstract class TitleRouteMixin {
    /** Fabric's client gametest harness insists on ending on a vanilla TitleScreen. */
    @Unique
    private static final boolean duskclient$GAMETEST = System.getProperty("fabric.client.gametest") != null;

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void duskclient$routeTitle(Screen screen, CallbackInfo ci) {
        Gui self = (Gui) (Object) this;
        if ((screen instanceof TitleScreen || screen == null) && Minecraft.getInstance().level == null && !duskclient$GAMETEST
                && DuskConfig.get().duskTitle && !DuskLobbyScreen.yieldsToDuskPlus()) {
            ci.cancel();
            self.setScreen(DuskLobbyScreen.menu());
        }
    }
}
