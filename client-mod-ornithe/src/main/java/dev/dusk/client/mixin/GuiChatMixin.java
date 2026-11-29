package dev.dusk.client.mixin;

import dev.dusk.client.util.HiDpi;
import net.minecraft.client.gui.screen.game.ChatScreen;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Retina: chat's hover and click-on-text position, in pixels like the rest of the GUI. */
@Mixin(ChatScreen.class)
public abstract class GuiChatMixin {
    @Redirect(method = {"mouseClicked", "render"}, at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;getX()I"))
    private int dusk$x() {
        return HiDpi.mouse(Mouse.getX());
    }

    @Redirect(method = {"mouseClicked", "render"}, at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;getY()I"))
    private int dusk$y() {
        return HiDpi.mouse(Mouse.getY());
    }
}
