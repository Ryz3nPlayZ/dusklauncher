package dev.dusk.client.mixin.events;

import dev.dusk.client.DuskEvents;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Forge's screen mouse event: Mouse Tweaks sees each one before the screen does. */
@Mixin(Screen.class)
public abstract class ScreenEventsMixin {
    @Redirect(method = "handleInputs", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;next()Z", remap = false))
    private boolean dusk$screenMouse() {
        while (Mouse.next()) {
            if (!DuskEvents.screenMouse((Screen) (Object) this)) return true;
        }
        return false;
    }
}
