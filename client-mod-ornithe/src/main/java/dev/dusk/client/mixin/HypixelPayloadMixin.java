package dev.dusk.client.mixin;

import dev.dusk.client.util.HypixelLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.network.packet.s2c.play.LoginS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Hypixel Mod API's hello and location packets, and its channel registration on join. */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class HypixelPayloadMixin {
    // handlers run once on the network thread (queue only) and again on the client thread
    @Inject(method = "handleCustomPayload", at = @At("HEAD"))
    private void dusk$hypixelPayload(CustomPayloadS2CPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isOnSameThread()) return;
        HypixelLocation.onPayload((ClientPlayNetworkHandler) (Object) this, packet.getChannel(), packet.getData());
    }

    @Inject(method = "handleLogin", at = @At("RETURN"))
    private void dusk$hypixelRegister(LoginS2CPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isOnSameThread()) return;
        HypixelLocation.onLogin((ClientPlayNetworkHandler) (Object) this);
    }
}
