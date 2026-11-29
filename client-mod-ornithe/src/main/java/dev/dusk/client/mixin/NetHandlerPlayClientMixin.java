package dev.dusk.client.mixin;

import dev.dusk.client.modules.hud.ComboDisplay;
import dev.dusk.client.util.TpsTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.WorldTimeS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityAnimationS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityEventS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hits, swings and the server clock, for the combo display and the TPS
 * counter. Each handler is entered twice: first on the network thread, where
 * the game only queues the packet and bails out, then again on the client
 * thread. Only the second one counts — acting on the first would count every
 * packet twice and touch the world from the wrong thread.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class NetHandlerPlayClientMixin {
    private static boolean dusk$onClientThread() {
        return Minecraft.getInstance().isOnSameThread();
    }

    @Inject(method = "handleEntityEvent", at = @At("HEAD"))
    private void dusk$entityStatus(EntityEventS2CPacket packet, CallbackInfo ci) {
        if (!dusk$onClientThread()) return;
        ComboDisplay.onEntityStatus(packet.getEntity(Minecraft.getInstance().world), packet.getEvent());
    }

    @Inject(method = "handleEntityAnimation", at = @At("HEAD"))
    private void dusk$swing(EntityAnimationS2CPacket packet, CallbackInfo ci) {
        if (!dusk$onClientThread()) return;
        ComboDisplay.onSwing(packet.getId());
    }

    @Inject(method = "handleWorldTime", at = @At("HEAD"))
    private void dusk$timeUpdate(WorldTimeS2CPacket packet, CallbackInfo ci) {
        if (!dusk$onClientThread()) return;
        TpsTracker.onServerTick(packet.getTimeOfDay());
    }
}
