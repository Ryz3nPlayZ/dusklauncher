package dev.dusk.client.mixin.chat;

import dev.dusk.client.ChatEvents;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chat Filter and Hypixel Tweaks see each chat line before chat does. After
 * the thread check, so only the client-thread pass counts (the network
 * thread's pass stops there); action-bar lines (type 2) are left alone.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class ChatPacketMixin {
    @Inject(method = "handleChatMessage", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/PacketUtils;ensureOnSameThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/handler/PacketHandler;Lnet/minecraft/util/BlockableEventLoop;)V"))
    private void dusk$chat(ChatMessageS2CPacket packet, CallbackInfo ci) {
        if (packet.getType() != 2 && !ChatEvents.allowIncoming(packet.getMessage())) ci.cancel();
    }
}
