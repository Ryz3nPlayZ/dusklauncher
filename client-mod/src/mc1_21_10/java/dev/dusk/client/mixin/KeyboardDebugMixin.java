package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.misc.GameModeSwitcher;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The F3 half of "Gamemode Switcher" before 1.21.11. Of the three op checks
 * in handleDebugKeys, the first only picks the copy-location command format;
 * the second (F3+N) and third (F3+F4) are the ones 1.21.11's mixin passes.
 */
@Mixin(KeyboardHandler.class)
public class KeyboardDebugMixin {
    @WrapOperation(
            method = "handleDebugKeys",
            at = {
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;hasPermissions(I)Z", ordinal = 1),
                    @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;hasPermissions(I)Z", ordinal = 2)
            },
            require = 2)
    private boolean duskclient$allowDebugKey(LocalPlayer player, int level, Operation<Boolean> original) {
        return GameModeSwitcher.active() || original.call(player, level);
    }
}
