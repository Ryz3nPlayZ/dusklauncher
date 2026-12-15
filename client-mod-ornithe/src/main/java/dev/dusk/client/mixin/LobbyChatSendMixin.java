package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.LobbyTweaks;
import dev.dusk.client.modules.misc.QuickJoin;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** /quickjoin and its alias, and the Limbo /play helper. */
@Mixin(LocalClientPlayerEntity.class)
public abstract class LobbyChatSendMixin {
    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void dusk$lobbyCommands(String message, CallbackInfo ci) {
        if (message != null && (QuickJoin.command(message) || LobbyTweaks.command(message))) ci.cancel();
    }
}
