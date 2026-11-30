package dev.dusk.client.mixin;

import dev.dusk.client.HudExtrasEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntityPickupS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Item pickups, for the Item Pickups HUD. At HEAD the picked-up entity is still
 * in the world (the handler removes it further down). The handler runs once on
 * the network thread, where it only queues the packet, then on the client thread.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class ItemPickupMixin {
    @Inject(method = "handleEntityPickup", at = @At("HEAD"))
    private void dusk$pickup(EntityPickupS2CPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isOnSameThread()) return;
        HudExtrasEvents.onEntityPickup(packet.getId(), packet.getCollectorId());
    }
}
