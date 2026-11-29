package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.TabPing;
import dev.dusk.client.util.PingTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The tab list's ping bars, replaced by numbers. */
@Mixin(PlayerTabOverlay.class)
public abstract class GuiPlayerTabOverlayMixin {
    /** The 13 vanilla leaves for the bars; the number needs a little more. */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 13), require = 0)
    private int dusk$columnWidth(int original) {
        return original + TabPing.extraWidth();
    }

    @Inject(method = "renderPing", at = @At("HEAD"), cancellable = true)
    private void dusk$ping(int columnWidth, int x, int y, PlayerInfo info, CallbackInfo ci) {
        if (!TabPing.active()) return;
        ci.cancel();
        // our own row is measured, not whatever the server last made up
        int latency = PingTracker.ownLatency(Minecraft.getInstance(), info);
        String text = TabPing.text(latency);
        Minecraft.getInstance().textRenderer.drawWithShadow(text,
                x + columnWidth - 11 - Minecraft.getInstance().textRenderer.getWidth(text),
                y, TabPing.color(latency));
    }
}
