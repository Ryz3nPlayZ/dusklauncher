package dev.dusk.client.gui;

import dev.dusk.client.DuskClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Screen base that hides the per-version draw entry points: subclasses
 * paint through {@link Canvas} in {@link #drawBackgroundOverlay} (after the
 * vanilla background, once per frame) and {@link #drawOverlay} (after the
 * widgets). 26.3 flavour: GuiGraphicsExtractor, and SDL input: buttons
 * count from 1 there and keys carry a keycode instead of a scancode.
 */
public abstract class DuskScreen extends Screen {
    protected DuskScreen(Component title) {
        super(title);
    }

    protected void drawBackgroundOverlay(Canvas canvas) {}

    protected void drawOverlay(Canvas canvas, int mouseX, int mouseY, float delta) {}

    /** False keeps the vanilla font in the modern look (the HUD editor previews the real HUD). */
    protected boolean sansText() {
        return true;
    }

    /** False skips vanilla's blurred/dirt background (the HUD editor wants the world visible). */
    protected boolean vanillaBackground() {
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (vanillaBackground()) super.extractBackground(graphics, mouseX, mouseY, delta);
        Theme.paint(true, sansText(), () -> drawBackgroundOverlay(new GraphicsCanvas(graphics, this.font)));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        Theme.paint(false, sansText(), () -> drawOverlay(new GraphicsCanvas(graphics, this.font), mouseX, mouseY, delta));
    }

    // ---- version-neutral input: screens override these, never the vanilla signatures ----

    protected boolean onClick(double mx, double my, int button) { return false; }

    protected boolean onDrag(double mx, double my, int button) { return false; }

    protected boolean onRelease(double mx, double my, int button) { return false; }

    protected boolean onScroll(double mx, double my, double amount) { return false; }

    protected boolean onKey(int key, int scancode, int modifiers) { return false; }

    protected boolean onChar(char ch) { return false; }

    /** Left is 0, as on GLFW. */
    private static int button(MouseButtonEvent e) { return e.button() - 1; }

    /** True when the key is bound to "Open Dusk Menu"; {@code scancode} is the keycode here. */
    protected static boolean isSettingsKey(int key, int scancode) {
        KeyMapping k = DuskClient.settingsKey();
        return k != null && k.matches(new KeyEvent(key, scancode, 0));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return onClick(e.x(), e.y(), button(e)) || super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        return onDrag(e.x(), e.y(), button(e)) || super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        return onRelease(e.x(), e.y(), button(e)) || super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        return onScroll(mx, my, dy) || super.mouseScrolled(mx, my, dx, dy);
    }

    // SDL only sends typed characters while text input is on, and 26.3 turns it on just for a
    // focused vanilla EditBox (or the sign editor). Dusk's own fields read onChar, so the screen
    // keeps it on while it's open; a vanilla box inside can still take it over and give it back.
    // Gui.setScreen turns it off again on every screen change.

    @Override
    public void added() {
        super.added();
        this.minecraft.textInputManager().startTextInput(this);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(getFocused() instanceof net.minecraft.client.gui.components.EditBox)
                && !(getFocused() instanceof net.minecraft.client.gui.components.MultiLineEditBox)) {
            this.minecraft.textInputManager().startTextInput(this);  // a no-op while it's already on
        }
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        return onKey(e.key(), e.keycode(), e.modifiers()) || super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        return onChar((char) e.codepoint()) || super.charTyped(e);
    }
}
