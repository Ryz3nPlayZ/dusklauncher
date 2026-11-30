package dev.dusk.client.mixin.tweaks;

import dev.dusk.client.hud.PingTracker;
import dev.dusk.client.modules.render.TabPing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ping in milliseconds in place of the signal bars, with the column widened to fit. */
@Mixin(PlayerTabOverlay.class)
public class TabPingMixin {
    @ModifyConstant(method = "extractRenderState", constant = @Constant(intValue = 13))
    private int duskclient$pingColumn(int width) {
        return TabPing.columnWidth(width);
    }

    @Inject(method = "extractPingIcon", at = @At("HEAD"), cancellable = true)
    private void duskclient$pingText(GuiGraphicsExtractor g, int width, int x, int y, PlayerInfo info, CallbackInfo ci) {
        if (!TabPing.active()) return;
        ci.cancel();
        Font font = Minecraft.getInstance().font;
        int latency = info.getLatency();
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        var own = player == null || mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(player.getUUID());
        if (info == own) {
            // our own row: measured, not whatever the server last reported
            PingTracker.tick(mc);
            latency = PingTracker.ownLatency(latency);
        }
        String text = TabPing.text(latency);
        g.text(font, text, x + width - 1 - font.width(text), y, TabPing.color(latency));
    }
}
