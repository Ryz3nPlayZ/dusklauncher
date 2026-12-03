package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.ChatFilter;
import dev.dusk.client.modules.misc.HypixelChat;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Outgoing chat and commands: Chat Filter's send block, /sendcoords and the Hypixel cooldown blockers. */
@Mixin(LocalClientPlayerEntity.class)
public abstract class HypixelChatSendMixin {
    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void dusk$outgoingChat(String message, CallbackInfo ci) {
        if (message == null) return;
        if (ChatFilter.blocksSending(message) || HypixelChat.outgoing(message)) ci.cancel();
    }
}
