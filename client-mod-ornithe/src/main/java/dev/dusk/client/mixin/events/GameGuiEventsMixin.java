package dev.dusk.client.mixin.events;

import dev.dusk.client.DuskEvents;
import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge's overlay events: the crosshair, and the HUD after vanilla's. */
@Mixin(GameGui.class)
public abstract class GameGuiEventsMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GameGui;hasCrosshair()Z"))
    private boolean dusk$crosshair(GameGui gui) {
        return ((GameGuiInvoker) gui).dusk$hasCrosshair() && !DuskEvents.crosshair();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void dusk$hud(float partialTicks, CallbackInfo ci) {
        DuskEvents.hud(partialTicks);
    }
}
