package dev.dusk.client.mixin;

import dev.dusk.client.waypoints.WaypointCommands;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** /waypoint and /wp run on the client and never reach the server. */
@Mixin(LocalClientPlayerEntity.class)
public abstract class WaypointChatMixin {
    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void dusk$waypointCommand(String message, CallbackInfo ci) {
        if (WaypointCommands.handle(message)) ci.cancel();
    }
}
