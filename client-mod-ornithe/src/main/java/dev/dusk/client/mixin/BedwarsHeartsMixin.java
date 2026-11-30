package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.dusk.client.BedwarsEvents;
import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Hardcore heart sprites once your Bed Wars bed is gone: the health bar's one hardcore check, widened. */
@Mixin(GameGui.class)
public abstract class BedwarsHeartsMixin {
    @ModifyExpressionValue(method = "renderStatusBars", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/WorldData;isHardcore()Z"))
    private boolean dusk$bedwarsHardcore(boolean hardcore) {
        return hardcore || BedwarsEvents.hardcoreHearts();
    }
}
