package dev.dusk.client.gui;

import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Component;
import dev.dusk.client.compat.Input;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.options.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Screen base that hides the per-version draw entry points: subclasses
 * paint through {@link Canvas} in {@link #drawBackgroundOverlay} (after the
 * vanilla background, once per frame) and {@link #drawOverlay} (after the
 * widgets). 1.8.9 flavour: GuiScreen, with the modern Screen names
 * (init/tick/removed/onClose/isPauseScreen) mapped onto it.
 */
public abstract class DuskScreen extends Screen {
    protected Component title;
    protected TextRenderer font;
    private int heldButton = -1;

    protected DuskScreen(Component title) {
        this.title = title;
    }

    public Component getTitle() {
        return title;
    }

    protected void drawBackgroundOverlay(Canvas canvas) {}

    protected void drawOverlay(Canvas canvas, int mouseX, int mouseY, float delta) {}

    /** False keeps the vanilla font in the modern look (the HUD editor previews the real HUD). */
    protected boolean sansText() {
        return true;
    }

    /** False skips vanilla's darkened/dirt background (the HUD editor wants the world visible). */
    protected boolean vanillaBackground() {
        return true;
    }

    // ---- lifecycle hooks: Feather already names Screen's init/tick/removed
    // the modern way, so the screens' own hooks go by these names instead ----

    protected void duskInit() {}

    protected void duskTick() {}

    protected void duskRemoved() {}

    public boolean isPauseScreen() {
        return true;
    }

    public boolean shouldCloseOnEsc() {
        return true;
    }

    public void onClose() {
        this.minecraft.openScreen(null);
    }

    protected void clearWidgets() {
        this.buttons.clear();
    }

    @Override
    public final void init() {
        this.font = this.textRenderer;
        Keyboard.enableRepeatEvents(true);
        duskInit();
    }

    @Override
    public final void tick() {
        duskTick();
    }

    @Override
    public final void removed() {
        Keyboard.enableRepeatEvents(false);
        duskRemoved();
    }

    @Override
    public final boolean shouldPauseGame() {
        return isPauseScreen();
    }

    // ---- drawing -------------------------------------------------------------------

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        if (vanillaBackground()) renderBackground();
        paint(true, mouseX, mouseY, delta);
        super.render(mouseX, mouseY, delta);
        paint(false, mouseX, mouseY, delta);
    }

    private void paint(final boolean background, final int mouseX, final int mouseY, final float delta) {
        final GraphicsCanvas canvas = new GraphicsCanvas(this.minecraft, this.textRenderer);
        try {
            Theme.paint(background, sansText(), () -> {
                if (background) drawBackgroundOverlay(canvas);
                else drawOverlay(canvas, mouseX, mouseY, delta);
            });
        } finally {
            canvas.finish();
        }
    }

    // ---- version-neutral input: screens override these, never the vanilla signatures ----

    protected boolean onClick(double mx, double my, int button) { return false; }

    protected boolean onDrag(double mx, double my, int button) { return false; }

    protected boolean onRelease(double mx, double my, int button) { return false; }

    protected boolean onScroll(double mx, double my, double amount) { return false; }

    protected boolean onKey(int key, int scancode, int modifiers) { return false; }

    protected boolean onChar(char ch) { return false; }

    /** True when the key is bound to "Open Dusk Menu". */
    protected static boolean isSettingsKey(int key, int scancode) {
        KeyBinding k = DuskClient.settingsKey();
        return k != null && key != 0 && k.getKeyCode() == key;
    }

    // ---- 1.8.9 input → the methods above -------------------------------------------

    private double mouseX() {
        return dev.dusk.client.util.HiDpi.mouse(Mouse.getEventX()) * (double) this.width / this.minecraft.width;
    }

    private double mouseY() {
        return this.height - dev.dusk.client.util.HiDpi.mouse(Mouse.getEventY()) * (double) this.height / this.minecraft.height - 1;
    }

    @Override
    public void handleMouse() {
        double x = mouseX(), y = mouseY();
        int button = Mouse.getEventButton();
        if (button != -1 && Mouse.getEventButtonState()) {
            heldButton = button;
            if (!onClick(x, y, button)) {
                super.mouseClicked((int) x, (int) y, button);
            }
        } else if (button != -1) {
            heldButton = -1;
            if (!onRelease(x, y, button)) super.mouseReleased((int) x, (int) y, button);
        } else if (heldButton != -1) {
            onDrag(x, y, heldButton);
        }
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            // LWJGL 2 reports 120 a notch on most mice; macOS trackpads send small steps
            double amount = Math.abs(wheel) >= 60 ? wheel / 120.0 : Math.signum(wheel);
            onScroll(x, y, amount);
        }
    }

    @Override
    protected void keyPressed(char ch, int key) {
        boolean handled = key != 0 && onKey(key, key, Input.mods());
        if (ch >= ' ' && ch != 127 && !Keyboard.isKeyDown(Keyboard.KEY_LCONTROL)
                && !Keyboard.isKeyDown(Keyboard.KEY_LMETA) && !Keyboard.isKeyDown(Keyboard.KEY_RMETA)) {
            handled |= onChar(ch);
        }
        if (!handled && key == Keyboard.KEY_ESCAPE && shouldCloseOnEsc()) onClose();
    }
}
