package dev.dusk.client.mixin;

import dev.dusk.client.modules.hud.FpsSpoofer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryFps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** FPS Spoofer in F3 (1.21.9+ builds the fps line in its own debug entry). */
@Mixin(DebugEntryFps.class)
public class FpsSpoofMixin {
    @Redirect(method = "display", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getFps()I"))
    private int dusk$spoofFps(Minecraft mc) {
        return FpsSpoofer.shown(mc.getFps());
    }
}
