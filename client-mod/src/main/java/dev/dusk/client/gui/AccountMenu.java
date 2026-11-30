package dev.dusk.client.gui;

import dev.dusk.client.account.AccountSwitcher;
import dev.dusk.client.account.LauncherLink;
import dev.dusk.client.social.Heads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The account menu that drops from the account pill: the launcher's saved
 * accounts (a click switches, signed in through the launcher), then Skin
 * Customization. Shared by the lobby and the plain title screen; the owner
 * says where the pill is and passes clicks and Escape on while it's open.
 */
public final class AccountMenu {
    public static final int W = 168, ROW_H = 20;
    private static final RemoteImages HEADS = new RemoteImages(0);

    private record Row(int y, @Nullable LauncherLink.Account account, String text, @Nullable Runnable run) {}

    private final Screen owner;
    /** after a switch went through: the owner re-lays itself out for the new name */
    private final Runnable switched;
    private boolean open;
    /** Null while the launcher is being asked. */
    @Nullable private List<LauncherLink.Account> accounts;
    @Nullable private String status, switching;
    private boolean error;
    private int gen, x, y, h;

    public AccountMenu(Screen owner, Runnable switched) {
        this.owner = owner;
        this.switched = switched;
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
    }

    public void toggle() {
        open = !open;
        if (switching == null) status = null;
        if (open) load();
    }

    private void load() {
        if (!LauncherLink.available()) return;
        Minecraft mc = Minecraft.getInstance();
        int g = ++gen;
        Thread t = new Thread(() -> {
            List<LauncherLink.Account> list;
            String err = null;
            try {
                list = LauncherLink.accounts();
            } catch (IOException e) {
                list = List.of();
                err = e.getMessage();
            }
            List<LauncherLink.Account> l = list;
            String e = err;
            mc.execute(() -> {
                if (g != gen) return;
                accounts = l;
                if (e != null) {
                    status = e;
                    error = true;
                }
            });
        }, "duskclient-accounts");
        t.setDaemon(true);
        t.start();
    }

    private void switchTo(LauncherLink.Account a) {
        if (switching != null) return;
        switching = a.uuid();
        status = "Signing in as " + a.username() + "…";
        error = false;
        AccountSwitcher.switchTo(a.uuid(), err -> {
            switching = null;
            if (err == null) {
                open = false;
                status = null;
                accounts = null;
                switched.run();
            } else {
                status = err;
                error = true;
            }
        });
    }

    private void openSkins() {
        Minecraft mc = Minecraft.getInstance();
        dev.dusk.client.compat.Compat.setScreen(mc, new SkinCustomizationScreen(owner, mc.options));
    }

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        int ry = y + 4;
        if (!LauncherLink.available()) {
            rows.add(new Row(ry, null, "Start the game from the launcher to switch", null));
            ry += ROW_H;
        } else if (accounts == null) {
            rows.add(new Row(ry, null, "Loading accounts…", null));
            ry += ROW_H;
        } else if (accounts.isEmpty()) {
            rows.add(new Row(ry, null, "No saved accounts", null));
            ry += ROW_H;
        } else {
            for (LauncherLink.Account a : accounts) {
                rows.add(new Row(ry, a, a.username(), a.active() ? null : () -> switchTo(a)));
                ry += ROW_H;
            }
        }
        rows.add(new Row(ry + 5, null, "Skin Customization", this::openSkins));
        return rows;
    }

    /** Draws the menu right-aligned to {@code right}, its top at {@code top}. */
    public void draw(Canvas c, int right, int top, int mouseX, int mouseY) {
        if (!open) return;
        x = Math.max(4, right - W);
        y = top;
        List<Row> rows = rows();
        List<String> lines = status == null ? List.of() : wrap(c, status, W - 16);
        Row last = rows.get(rows.size() - 1);
        int bottom = last.y + ROW_H + (lines.isEmpty() ? 0 : 3 + 10 * lines.size()) + 4;
        h = bottom - y;
        Vanilla.popBox(c, x, y, W, h);
        c.fill(x + 8, last.y - 3, x + W - 8, last.y - 2, Theme.modern() ? Theme.LINE_2 : 0x33FFFFFF);
        for (Row r : rows) {
            boolean hover = r.run != null && Vanilla.inside(mouseX, mouseY, x, r.y, W, ROW_H);
            if (hover) {
                if (Theme.modern()) Round.fill(c, x + 3, r.y, W - 6, ROW_H, 4, Theme.HOVER);
                else c.fill(x + 1, r.y, x + W - 1, r.y + ROW_H, 0x22FFFFFF);
            }
            int ty = r.y + (ROW_H - 7) / 2, tx = x + 26, max = x + W - 8 - tx;
            if (r.account != null) {
                LauncherLink.Account a = r.account;
                Heads.draw(c, HEADS, a.uuid(), x + 8, r.y + (ROW_H - 12) / 2, 12);
                String side = a.uuid().equals(switching) ? "…" : a.active() ? "In use" : "";
                int sw = side.isEmpty() ? 0 : c.textWidth(side) + 6;
                if (!side.isEmpty()) c.text(side, x + W - 8 - c.textWidth(side), ty, Theme.TEXT_FAINT, false);
                c.text(Theme.ellipsize(c, r.text, max - sw), tx, ty, a.active() ? Theme.ACCENT : Theme.TEXT, false);
            } else if (r.run != null) {
                Icons.PERSON.draw(c, x + 8 + (12 - Icons.PERSON.width()) / 2, r.y + (ROW_H - Icons.PERSON.height()) / 2,
                        hover ? Theme.TEXT : Theme.TEXT_MUTED, 1);
                c.text(Theme.ellipsize(c, r.text, max), tx, ty, Theme.TEXT, false);
            } else {
                c.text(Theme.ellipsize(c, r.text, W - 16), x + 8, ty, Theme.TEXT_MUTED, false);
            }
        }
        int sy = last.y + ROW_H + 3;
        for (String line : lines) {
            c.text(line, x + 8, sy, error ? Theme.BAD : Theme.TEXT_MUTED, false);
            sy += 10;
        }
    }

    /** A click while open: acts on a row, or closes the menu; always eats the click. */
    public boolean click(double mx, double my) {
        if (!open) return false;
        if (Vanilla.inside(mx, my, x, y, W, h)) {
            for (Row r : rows()) {
                if (r.run != null && Vanilla.inside(mx, my, x, r.y, W, ROW_H)) {
                    if (r.account == null) open = false;
                    r.run.run();
                    break;
                }
            }
            return true;
        }
        open = false;
        return true;
    }

    /** The pill's face in window pixels: whole pixels per texel, inset in a pill {@code h} tall. */
    public static int faceWindowPx(int h) {
        int room = (int) Math.round(h * Px.gui() * 0.66);
        return Math.max(8, room / 8 * 8);
    }

    /** The modern pill's width for {@code name}: inset, face, gap, the name, then half the height. */
    public static int pillWidth(Minecraft mc, String name, int h, int gap) {
        int faceGui = (int) Math.ceil(faceWindowPx(h) / Px.gui());
        int inset = (h - faceGui) / 2;
        return inset + faceGui + gap + mc.font.width(name) * 17 / 20 + h / 2;
    }

    /** The modern account pill: the face, whole window pixels to the texel, then the name in sans. */
    public static void drawPill(Canvas c, int x, int y, int w, int h, boolean hover) {
        Minecraft mc = Minecraft.getInstance();
        Glass.cell(c, x, y, w, h, hover);
        String tex = dev.dusk.client.compat.Compat.localSkin(mc);
        double g = Px.gui();
        int face = faceWindowPx(h), k = face / 8;
        int hw = (int) Math.round(h * g);
        int inset = (hw - face) / 2;
        int wy = (int) Math.round(y * g) + inset, wx = (int) Math.round(x * g) + inset;
        c.push();
        c.scale((float) (1 / g), (float) (1 / g));
        c.translate(wx, wy);
        c.scale(k, k);
        c.blit(tex, 0, 0, 8, 8, 8, 8, 64, 64);
        c.blit(tex, 0, 0, 40, 8, 8, 8, 64, 64);
        c.pop();
        // the name centred in the room between the face and the round end;
        // the box reaches 4 past each side for Px.sans's own inset
        int nx = (int) Math.ceil((wx + face) / g) + Math.max(4, h / 4);
        int nr = x + w - h / 2;
        Px.sans(c, mc.getUser().getName(), nx - 4, y, nr - nx + 8, h, Px.Size.S16, Glass.glyph(hover), true, false);
    }

    /** {@code text} broken at spaces into lines at most {@code max} wide. */
    static List<String> wrap(Canvas c, String text, int max) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (c.textWidth(next) > max && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }
}
