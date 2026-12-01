package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.misc.GameModeSwitcher;
import net.minecraft.client.gui.screens.debug.GameModeSwitcherScreen;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * BactroMod's "Gamemode Switcher" before 1.21.11, where the picker checks
 * the player's op level directly instead of a PermissionCheck.
 */
@Mixin(GameModeSwitcherScreen.class)
public class GameModeSwitcherMixin {
    @WrapOperation(
            method = "switchToHoveredGameMode(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/screens/debug/GameModeSwitcherScreen$GameModeIcon;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;hasPermissions(I)Z"),
            require = 1)
    private static boolean duskclient$allowSwitch(LocalPlayer player, int level, Operation<Boolean> original) {
        return GameModeSwitcher.active() || original.call(player, level);
    }
}
