package dev.dusk.client.mixin;

import dev.dusk.client.gui.GraphicsCanvas;
import dev.dusk.client.gui.ModernButtons;
import dev.dusk.client.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the pause menu's text buttons in the modern look (see {@link ModernButtons}). */
@Mixin(ButtonWidget.class)
public abstract class GuiButtonMixin {
    @org.spongepowered.asm.mixin.Shadow protected int width;
    @org.spongepowered.asm.mixin.Shadow protected int height;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void dusk$modern(Minecraft mc, int mouseX, int mouseY, CallbackInfo ci) {
        final ButtonWidget b = (ButtonWidget) (Object) this;
        if (!b.visible) return;
        try {
            if (!ModernButtons.applies(b)) return;
            boolean hot = mouseX >= b.x && mouseY >= b.y
                    && mouseX < b.x + width && mouseY < b.y + height;
            GraphicsCanvas canvas = new GraphicsCanvas(mc, mc.textRenderer);
            try {
                ModernButtons.draw(canvas, b.x, b.y, width, height, b.message, hot, b.active);
            } finally {
                canvas.finish();
            }
            ci.cancel();
        } catch (Throwable t) {
            // vanilla draws the button instead; logged once
            Guard.fail("modern pause buttons", null, t);
        }
    }
}
