package dev.dusk.client.mixin.events;

import dev.dusk.client.DuskEvents;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.world.WorldSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge's AttackEntityEvent, for the local player's hits (spectators don't hit, as on Forge). */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class AttackEventsMixin {
    @Shadow private WorldSettings.GameMode gameMode;

    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void dusk$attack(PlayerEntity player, Entity target, CallbackInfo ci) {
        if (gameMode != WorldSettings.GameMode.SPECTATOR) DuskEvents.attack(player, target);
    }
}
