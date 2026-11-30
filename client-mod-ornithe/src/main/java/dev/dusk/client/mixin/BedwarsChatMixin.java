package dev.dusk.client.mixin;

import dev.dusk.client.BedwarsEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Incoming chat for the Bed Wars pack. Like every play handler it is entered
 * first on the network thread (which only queues the packet), then on the
 * client thread; only the second counts.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class BedwarsChatMixin {
    @Inject(method = "handleChatMessage", at = @At("HEAD"))
    private void dusk$bedwarsChat(ChatMessageS2CPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isOnSameThread()) return;
        BedwarsEvents.chat(packet.getMessage(), packet.getType());
    }
}
