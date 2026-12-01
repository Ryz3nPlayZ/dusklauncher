package dev.dusk.client.mixin.tweaks;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.dusk.client.modules.render.BossBarTweaks;
import dev.dusk.client.modules.render.ScoreboardTweaks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.21.1-1.21.5: moves, resizes or hides the scoreboard and titles, through
 * GuiGraphics' PoseStack. Boss bars have no Gui method here; see BossLayoutMixin.
 */
@Mixin(Gui.class)
public class HudLayoutMixin {
    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void duskclient$scoreboardStart(GuiGraphics g, Objective objective, CallbackInfo ci) {
        if (ScoreboardTweaks.hidden()) {
            ci.cancel();
            return;
        }
        ScoreboardTweaks.setDrawing(true);
        push(g, g.guiWidth(), g.guiHeight() / 2f, ScoreboardTweaks.scale(),
                ScoreboardTweaks.offsetX(), ScoreboardTweaks.offsetY());
    }

    @Inject(method = "displayScoreboardSidebar", at = @At("RETURN"))
    private void duskclient$scoreboardEnd(GuiGraphics g, Objective objective, CallbackInfo ci) {
        ScoreboardTweaks.setDrawing(false);
        g.pose().popPose();
    }

    @Inject(method = "renderTitle", at = @At("HEAD"), cancellable = true)
    private void duskclient$titleStart(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        if (BossBarTweaks.titleHidden()) {
            ci.cancel();
            return;
        }
        push(g, g.guiWidth() / 2f, g.guiHeight() / 2f, BossBarTweaks.titleScale(), 0, BossBarTweaks.titleY());
    }

    @Inject(method = "renderTitle", at = @At("RETURN"))
    private void duskclient$titleEnd(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        g.pose().popPose();
    }

    private static void push(GuiGraphics g, float pivotX, float pivotY, float scale, int dx, int dy) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(pivotX + dx, pivotY + dy, 0);
        pose.scale(scale, scale, 1);
        pose.translate(-pivotX, -pivotY, 0);
    }
}
