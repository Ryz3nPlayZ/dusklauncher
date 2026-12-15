package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.HypixelStats;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Puts Hypixel stats in front of tab list names. HyInfo's TablistStatsMixin (GPL-3.0, TomekoYT). */
@Mixin(PlayerTabOverlay.class)
public abstract class TabStatsMixin {
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void dusk$tabStats(PlayerInfo info, CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(HypixelStats.tabName(info, cir.getReturnValue()));
    }
}
