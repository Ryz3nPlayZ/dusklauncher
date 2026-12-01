package dev.dusk.client.mixin.tweaks;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.dusk.client.modules.render.BossBarTweaks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.1-1.21.5: Boss Bar Tweaks' move, resize and hide, around the overlay's own render. */
@Mixin(BossHealthOverlay.class)
public class BossLayoutMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void duskclient$bossStart(GuiGraphics g, CallbackInfo ci) {
        if (BossBarTweaks.bossHidden()) {
            ci.cancel();
            return;
        }
        push(g, g.guiWidth() / 2f, 0, BossBarTweaks.bossScale(), 0, BossBarTweaks.bossY());
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void duskclient$bossEnd(GuiGraphics g, CallbackInfo ci) {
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
