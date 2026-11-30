package dev.dusk.client.gui;

import dev.dusk.client.compat.Component;
import dev.dusk.client.modules.misc.Waypoints;
import dev.dusk.client.waypoints.WaypointStore;
import dev.dusk.client.waypoints.WaypointStore.Waypoint;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/**
 * The waypoint list on 1.8.9, a simpler page than the modern editor: each
 * row shows the colour, name, coordinates and dimension with Show/Hide and
 * Delete; Add here drops one where you stand. Renaming, moving and importing
 * are /waypoint subcommands.
 */
public class WaypointsScreen extends MenuScreen {
    private static final int ROW = Px.H + 4, LIST_W = 340, BTN_W = 56;

    private int scroll;

    public WaypointsScreen(Screen parent) {
        super(Component.literal("Waypoints"), parent);
    }

    private int left() { return (this.width - LIST_W) / 2; }
    private int top() { return 40; }
    private int bottom() { return this.height - 40; }
    private int visibleRows() { return Math.max(1, (bottom() - top()) / ROW); }
    private int footY() { return bottom() + 10; }

    @Override
    protected void drawMenu(Canvas c, int mouseX, int mouseY, float delta) {
        Px.label(c, getTitle().getString(), 0, 12, this.width, Px.H, Px.Size.S16, Px.Tone.ACTIVE, false, false, false, 0xFF);
        List<Waypoint> list = WaypointStore.current();
        clampScroll(list.size());
        int x = left();
        if (list.isEmpty()) {
            Px.label(c, "No waypoints yet. Press Add here or the Add waypoint key.", 0, top(), this.width, Px.H,
                    Px.Size.S14, Px.Tone.GREY, false, false, false, 0xFF);
        }
        for (int i = 0; i < visibleRows() && scroll + i < list.size(); i++) {
            Waypoint w = list.get(scroll + i);
            int y = top() + i * ROW;
            c.fill(x, y, x + LIST_W, y + Px.H, 0x60000000);
            c.fill(x + 6, y + 6, x + 14, y + 14, w.color | 0xFF000000);
            c.text(w.name, x + 20, y + 2, w.visible ? 0xFFFFFFFF : 0xFF8A8A8A, true);
            c.text(w.x + " " + w.y + " " + w.z + "  " + w.dim, x + 20, y + 11, 0xFFA0A0A0, false);
            drawButton(c, w.visible ? "Hide" : "Show", toggleX(), y, mouseX, mouseY, Px.Tone.GREY);
            drawButton(c, "Delete", deleteX(), y, mouseX, mouseY, Px.Tone.RED);
        }
        int fy = footY();
        drawButton(c, "Add here", this.width / 2 - BTN_W - 4, fy, mouseX, mouseY, Px.Tone.GREY);
        drawButton(c, "Done", this.width / 2 + 4, fy, mouseX, mouseY, Px.Tone.GREY);
    }

    private int toggleX() { return left() + LIST_W - 2 * BTN_W - 6; }
    private int deleteX() { return left() + LIST_W - BTN_W - 2; }

    private void drawButton(Canvas c, String text, int x, int y, int mx, int my, Px.Tone tone) {
        boolean hot = Vanilla.inside(mx, my, x, y, BTN_W, Px.H);
        Px.box(c, x, y, BTN_W, Px.H, Theme.Family.GREY, hot, false, 0xFF);
        Px.label(c, text, x, y, BTN_W, Px.H, Px.Size.S14, tone, hot, false, false, 0xFF);
    }

    @Override
    protected boolean menuClick(double mx, double my, int button) {
        if (button != 0) return false;
        List<Waypoint> list = WaypointStore.current();
        for (int i = 0; i < visibleRows() && scroll + i < list.size(); i++) {
            Waypoint w = list.get(scroll + i);
            int y = top() + i * ROW;
            if (Vanilla.inside(mx, my, toggleX(), y, BTN_W, Px.H)) {
                w.visible = !w.visible;
                WaypointStore.save();
                return true;
            }
            if (Vanilla.inside(mx, my, deleteX(), y, BTN_W, Px.H)) {
                list.remove(w);
                WaypointStore.save();
                return true;
            }
        }
        int fy = footY();
        if (Vanilla.inside(mx, my, this.width / 2 - BTN_W - 4, fy, BTN_W, Px.H)) {
            if (this.minecraft != null && this.minecraft.player != null) Waypoints.add(this.minecraft.player, null);
            scroll = Integer.MAX_VALUE;
            return true;
        }
        if (Vanilla.inside(mx, my, this.width / 2 + 4, fy, BTN_W, Px.H)) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    protected boolean menuScroll(double mx, double my, double amount) {
        scroll -= (int) Math.signum(amount);
        clampScroll(WaypointStore.current().size());
        return true;
    }

    private void clampScroll(int size) {
        scroll = Math.max(0, Math.min(scroll, size - visibleRows()));
    }
}
