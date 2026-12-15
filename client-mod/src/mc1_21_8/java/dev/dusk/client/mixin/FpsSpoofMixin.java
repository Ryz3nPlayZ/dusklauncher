package dev.dusk.client.mixin;

import dev.dusk.client.modules.hud.FpsSpoofer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** FPS Spoofer in F3 (1.21.8 and older read the fps line Minecraft builds each second). */
@Mixin(DebugScreenOverlay.class)
public class FpsSpoofMixin {
    @Redirect(method = "getGameInformation", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;fpsString:Ljava/lang/String;"))
    private String dusk$spoofFps(Minecraft mc) {
        return FpsSpoofer.line(mc.fpsString);
    }
}
