package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.ScrollableTooltips;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Scrollable Tooltips: shifts a tooltip by the scroll so far, and takes the wheel while one overflows. */
@Mixin(Screen.class)
public abstract class ScrollableTooltipsMixin {
    @Shadow public int width;
    @Shadow public int height;
    @Shadow protected TextRenderer textRenderer;

    @Unique private static final int[] dusk$OUT = new int[2];

    @Inject(method = "renderTooltip(Ljava/util/List;II)V", at = @At("HEAD"))
    private void dusk$tooltipBefore(List<String> lines, int mouseX, int mouseY, CallbackInfo ci) {
        GlStateManager.pushMatrix();
        if (lines.isEmpty() || textRenderer == null) return;
        // where vanilla puts it: 12 px right of and above the mouse, flipped left or lifted to fit
        int w = 0;
        for (String line : lines) w = Math.max(w, textRenderer.getWidth(line));
        int h = lines.size() > 1 ? 8 + 2 + (lines.size() - 1) * 10 : 8;
        int x = mouseX + 12, y = mouseY - 12;
        if (x + w > width) x -= 28 + w;
        if (y + h + 6 > height) y = height - h - 6;
        ScrollableTooltips.place(width, height, x - 3, y - 3, w + 6, h + 6, dusk$OUT);
        GlStateManager.translatef(dusk$OUT[0] - (x - 3), dusk$OUT[1] - (y - 3), 0.0F);
    }

    @Inject(method = "renderTooltip(Ljava/util/List;II)V", at = @At("RETURN"))
    private void dusk$tooltipAfter(List<String> lines, int mouseX, int mouseY, CallbackInfo ci) {
        GlStateManager.popMatrix();
    }

    /** Each mouse event: a wheel notch that scrolled a tooltip never reaches the screen. */
    @Redirect(method = "handleInputs", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/Screen;handleMouse()V"))
    private void dusk$tooltipWheel(Screen screen) {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && ScrollableTooltips.scroll(0, Math.signum(wheel))) return;
        screen.handleMouse();
    }
}
