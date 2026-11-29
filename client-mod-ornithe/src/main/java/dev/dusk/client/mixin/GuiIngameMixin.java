package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.ScoreboardTweaks;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.Window;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The sidebar, handed to the Scoreboard module to hide or redraw. */
@Mixin(GameGui.class)
public abstract class GuiIngameMixin {
    @Inject(method = "renderScoreboardObjective", at = @At("HEAD"), cancellable = true)
    private void dusk$scoreboard(ScoreboardObjective objective, Window scaledRes, CallbackInfo ci) {
        if (!ScoreboardTweaks.active()) return;
        if (ScoreboardTweaks.hidden()) {
            ci.cancel();
            return;
        }
        ScoreboardTweaks.render(net.minecraft.client.Minecraft.getInstance(), objective, scaledRes);
        ci.cancel();
    }
}
