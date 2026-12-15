package dev.dusk.client.mixin;

import dev.dusk.client.modules.hud.FpsSpoofer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.overlay.DebugOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** FPS Spoofer in F3's "144 fps (12 chunk updates)" line. */
@Mixin(DebugOverlay.class)
public class FpsSpoofMixin {
    @Redirect(method = "getGameInfo", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;fpsDebugInfo:Ljava/lang/String;"))
    private String dusk$spoofFps(Minecraft mc) {
        return FpsSpoofer.line(mc.fpsDebugInfo);
    }
}
