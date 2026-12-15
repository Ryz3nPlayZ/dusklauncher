package dev.dusk.client.gui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.dusk.client.compat.Component;
import dev.dusk.client.gui.widget.TextFieldWidget;
import dev.dusk.client.modules.misc.QuickJoin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * QuickJoin's pages: a centred grid of game tiles (icon, name, what a click
 * does), or with {@link #SEARCH} a searchable list of every mode with your
 * favorites first. Right-click stars a favorite. HyLobby's QuickJoinScreen
 * and SearchScreen (GPL-3.0, TomekoYT), redrawn in Dusk's menu style.
 */
public class QuickJoinScreen extends MenuScreen {
    public static final String SEARCH = "";
    private static final int TILE_H = 22, GAP = 6, MAX_TILE_W = 100, MAX_COLS = 4, TITLE_SPACE = 20;
    private static final int ROW = 14, LIST_W = 320, TOP_BTN_W = 70;
    private static final Map<String, String> NAMES = new HashMap<String, String>();
    private static final List<String> ACRONYMS = java.util.Arrays.asList("UHC", "TNT", "SG", "OP", "CTF", "PVP");

    static {
        String[] n = {"BEDWARS", "Bed Wars", "SKYWARS", "SkyWars", "SKYBLOCK", "SkyBlock", "CVC", "Cops and Crims",
                "BUILDBATTLE", "Build Battle", "TNT", "TNT Games", "CLASSIC", "Classic Games", "SMASH", "Smash Heroes",
                "MURDER", "Murder Mystery", "PIT", "The Pit", "MAIN LOBBY", "Lobby"};
        for (int i = 0; i < n.length; i += 2) NAMES.put(n[i], n[i + 1]);
    }

    private static final class Tile {
        int id, x, y, w, sheet, u, v;
        String name, subtitle, color;
        boolean icon;
    }

    private final String guiName;
    private final List<Tile> tiles = new ArrayList<Tile>();
    private int builtW = -1, builtH = -1, titleY;
    private String title = "";

    private TextFieldWidget search;
    private List<QuickJoin.Entry> results = Collections.emptyList();
    private int scroll;

    public QuickJoinScreen(String guiName) {
        super(Component.literal("QuickJoin"), null);
        this.guiName = guiName;
        if (SEARCH.equals(guiName)) {
            search = new TextFieldWidget(() -> "", this::setQuery, true, 60).placeholder("Search games and modes");
            search.setFocused(true);
            setQuery("");
        }
    }

    private void setQuery(String q) {
        results = QuickJoin.search(q);
        scroll = 0;
    }

    // ---- tile grid ---------------------------------------------------------------

    private void build() {
        if (builtW == this.width && builtH == this.height) return;
        builtW = this.width;
        builtH = this.height;
        tiles.clear();
        JsonObject gui = QuickJoin.gui(guiName);
        if (gui == null || !gui.has("buttons")) return;
        boolean main = QuickJoin.MAIN.equals(guiName);
        title = main ? "Choose a Game" : displayName(QuickJoin.str(gui, "name"));

        List<JsonObject> buttons = new ArrayList<JsonObject>();
        for (JsonElement e : gui.getAsJsonArray("buttons")) if (e.isJsonObject()) buttons.add(e.getAsJsonObject());
        Collections.sort(buttons, (a, b) -> {
            int ra = rank(a, main), rb = rank(b, main);
            if (ra != rb) return Integer.compare(ra, rb);
            int ay = eval(QuickJoin.str(a, "y")), by = eval(QuickJoin.str(b, "y"));
            return ay != by ? Integer.compare(ay, by) : Integer.compare(eval(QuickJoin.str(a, "x")), eval(QuickJoin.str(b, "x")));
        });

        for (JsonObject b : buttons) {
            Tile t = new Tile();
            t.id = b.get("id").getAsInt();
            JsonObject func = QuickJoin.func(guiName, t.id);
            JsonObject iconSource = main ? (func != null && "opengui".equals(QuickJoin.str(func, "type"))
                    ? QuickJoin.gui(QuickJoin.str(func, "string")) : null) : gui;
            JsonObject icon = iconSource == null ? null : QuickJoin.obj(iconSource, "icon");
            t.icon = icon != null && !isBack(func);
            if (t.icon) {
                t.sheet = icon.get("sheet").getAsInt();
                t.u = icon.get("textureX").getAsInt() * 22 / 76;
                t.v = icon.get("textureY").getAsInt() * 22 / 76;
            }
            t.name = displayName(QuickJoin.str(b, "label"));
            String code = QuickJoin.str(b, "colorCode");
            t.color = code == null ? "§f" : code;
            t.subtitle = subtitle(func, main);
            tiles.add(t);
        }
        if (tiles.isEmpty()) return;

        int columns = Math.min(MAX_COLS, tiles.size()), tileW = MAX_TILE_W;
        while (columns > 1 && columns * tileW + (columns - 1) * GAP > this.width - 16) {
            if (tileW > 70) tileW -= 5;
            else columns--;
        }
        int rows = (tiles.size() + columns - 1) / columns;
        int gridW = columns * tileW + (columns - 1) * GAP, gridH = rows * TILE_H + (rows - 1) * GAP;
        titleY = Math.max((this.height - gridH - TITLE_SPACE) / 2, 34);
        int startX = (this.width - gridW) / 2, startY = titleY + TITLE_SPACE;
        for (int i = 0; i < tiles.size(); i++) {
            Tile t = tiles.get(i);
            t.x = startX + i % columns * (tileW + GAP);
            t.y = startY + i / columns * (TILE_H + GAP);
            t.w = tileW;
        }
    }

    /** guis.json positions are "centerx - 201" style; only their order matters here. */
    private int eval(String expr) {
        if (expr == null) return 0;
        String[] p = expr.replace("centerx", String.valueOf(this.width / 2))
                .replace("centery", String.valueOf(this.height / 2)).trim().split(" ");
        try {
            if (p.length == 1) return Integer.parseInt(p[0]);
            if (p.length >= 3) {
                int l = Integer.parseInt(p[0]), r = Integer.parseInt(p[2]);
                return "-".equals(p[1]) ? l - r : l + r;
            }
        } catch (NumberFormatException ignored) {
        }
        return 0;
    }

    private static boolean isBack(JsonObject func) {
        return func != null && "opengui".equals(QuickJoin.str(func, "type")) && QuickJoin.MAIN.equals(QuickJoin.str(func, "string"));
    }

    private int rank(JsonObject button, boolean main) {
        JsonObject func = QuickJoin.func(guiName, button.get("id").getAsInt());
        if (!main) return isBack(func) ? 1 : 0;
        String label = QuickJoin.str(button, "label");
        if (label != null && label.trim().equalsIgnoreCase("MAIN LOBBY")) return 0;
        String type = QuickJoin.str(func, "type");
        if (type == null || type.equals("command")) return 2;
        return type.equals("opengui") ? 1 : type.equals("repeat") ? 3 : 4;
    }

    private static String subtitle(JsonObject func, boolean main) {
        String type = QuickJoin.str(func, "type");
        if (type == null) return "";
        if (isBack(func)) return "> Go Back";
        switch (type) {
            case "opengui": return "Select Mode";
            case "repeat": return "> Go To Limbo";
            case "close": return "> Close";
            case "chat": return "> Info";
            default:
                String cmd = QuickJoin.str(func, "string");
                return main || cmd != null && (cmd.startsWith("/lobby") || cmd.startsWith("/home")) ? "> Go To Lobby" : "> Click To Play";
        }
    }

    static String displayName(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        String named = NAMES.get(trimmed.toUpperCase(Locale.ROOT));
        if (named != null) return named;
        StringBuilder out = new StringBuilder();
        for (String word : trimmed.split(" ")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            String upper = word.toUpperCase(Locale.ROOT);
            if (ACRONYMS.contains(upper)) out.append(upper);
            else if (word.matches(".*\\d.*") || word.equals("-")) out.append(word.toLowerCase(Locale.ROOT));
            else out.append(upper.charAt(0)).append(upper.substring(1).toLowerCase(Locale.ROOT));
        }
        return out.toString();
    }

    private static int colorOf(String code) {
        int i = code == null || code.length() < 2 ? -1 : Character.digit(code.charAt(1), 16);
        if (i < 0) return 0xFFFFFFFF;
        int j = (i >> 3 & 1) * 85;
        int r = (i >> 2 & 1) * 170 + j, g = (i >> 1 & 1) * 170 + j, b = (i & 1) * 170 + j;
        if (i == 6) r += 85;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static String fit(Canvas c, String text, int maxW) {
        if (c.textWidth(text) <= maxW) return text;
        String t = text;
        while (t.length() > 1 && c.textWidth(t + "...") > maxW) t = t.substring(0, t.length() - 1);
        if (t.endsWith("§")) t = t.substring(0, t.length() - 1);
        return t + "...";
    }

    // ---- drawing -----------------------------------------------------------------

    private int topButtonX(int i) { return this.width - (TOP_BTN_W + 6) * (2 - i); }

    @Override
    protected void drawMenu(Canvas c, int mx, int my, float delta) {
        if (search != null) {
            drawSearch(c, mx, my);
        } else {
            build();
            c.centeredText(title, this.width / 2, titleY, 0xFFFFFFFF, true);
            for (Tile t : tiles) drawTile(c, t, Vanilla.inside(mx, my, t.x, t.y, t.w, TILE_H));
            if (tiles.isEmpty()) {
                Px.label(c, "QuickJoin's layout couldn't be read.", 0, this.height / 2, this.width, Px.H,
                        Px.Size.S14, Px.Tone.GREY, false, false, false, 0xFF);
            }
        }
        drawTop(c, "Search", 0, mx, my, search != null);
        drawTop(c, "Games", 1, mx, my, search == null && QuickJoin.MAIN.equals(guiName));
    }

    private void drawTop(Canvas c, String text, int i, int mx, int my, boolean active) {
        int x = topButtonX(i);
        boolean hot = Vanilla.inside(mx, my, x, 8, TOP_BTN_W, Px.H);
        Px.box(c, x, 8, TOP_BTN_W, Px.H, Theme.Family.GREY, hot, false, 0xFF);
        Px.label(c, text, x, 8, TOP_BTN_W, Px.H, Px.Size.S14, active ? Px.Tone.ACTIVE : Px.Tone.GREY, hot, false, false, 0xFF);
    }

    private void drawTile(Canvas c, Tile t, boolean hot) {
        int bg = hot ? 0xB0505050 : 0x90181818;
        c.fill(t.x + 1, t.y, t.x + t.w - 1, t.y + 1, bg);
        c.fill(t.x, t.y + 1, t.x + t.w, t.y + TILE_H - 1, bg);
        c.fill(t.x + 1, t.y + TILE_H - 1, t.x + t.w - 1, t.y + TILE_H, bg);
        if (t.icon) {
            c.blit("duskclient:quickjoin/tiles" + t.sheet + ".png", t.x, t.y, t.u, t.v, 22, 22, 66, 66);
        } else {
            c.fill(t.x, t.y, t.x + 22, t.y + 22, 0xFF5A5A5A);
            c.fill(t.x + 1, t.y + 1, t.x + 21, t.y + 21, 0xFF262626);
            String plain = t.name.replaceAll("§.", "").trim();
            c.centeredText(plain.isEmpty() ? "?" : plain.substring(0, 1).toUpperCase(Locale.ROOT), t.x + 11, t.y + 7, colorOf(t.color), true);
        }
        int maxW = t.w - 32;
        String name = (QuickJoin.isFavorite(guiName, t.id) ? "§6✮ §r" : "") + t.color + t.name;
        c.text(fit(c, name, maxW), t.x + 28, t.y + 4, 0xFFFFFFFF, true);
        c.text(fit(c, t.subtitle, maxW), t.x + 28, t.y + 13, 0xFFAAAAAA, true);
    }

    private int listLeft() { return (this.width - LIST_W) / 2; }
    private int listTop() { return 64; }
    private int visibleRows() { return Math.max(1, (this.height - 20 - listTop()) / ROW); }

    private void drawSearch(Canvas c, int mx, int my) {
        int x = listLeft();
        Px.label(c, "Search", 0, 12, this.width, Px.H, Px.Size.S16, Px.Tone.ACTIVE, false, false, false, 0xFF);
        search.setBounds(x, 36, LIST_W, Px.H);
        search.render(c, mx, my);
        scroll = Math.max(0, Math.min(scroll, results.size() - visibleRows()));
        if (results.isEmpty()) {
            Px.label(c, "Nothing matches.", 0, listTop(), this.width, Px.H, Px.Size.S14, Px.Tone.GREY, false, false, false, 0xFF);
        }
        for (int i = 0; i < visibleRows() && scroll + i < results.size(); i++) {
            int y = listTop() + i * ROW;
            boolean hot = Vanilla.inside(mx, my, x, y, LIST_W, ROW);
            if (hot) c.fill(x, y, x + LIST_W, y + ROW, 0x60FFFFFF);
            c.text(fit(c, results.get(scroll + i).label(), LIST_W - 8), x + 4, y + 3, 0xFFFFFFFF, true);
        }
    }

    // ---- input -------------------------------------------------------------------

    @Override
    protected boolean menuClick(double mx, double my, int button) {
        if (button == 0 && Vanilla.inside(mx, my, topButtonX(0), 8, TOP_BTN_W, Px.H)) {
            open(new QuickJoinScreen(SEARCH));
            return true;
        }
        if (button == 0 && Vanilla.inside(mx, my, topButtonX(1), 8, TOP_BTN_W, Px.H)) {
            open(new QuickJoinScreen(QuickJoin.MAIN));
            return true;
        }
        if (search != null) {
            if (search.click(mx, my, button)) return true;
            int x = listLeft();
            for (int i = 0; i < visibleRows() && scroll + i < results.size(); i++) {
                if (!Vanilla.inside(mx, my, x, listTop() + i * ROW, LIST_W, ROW)) continue;
                QuickJoin.Entry e = results.get(scroll + i);
                if (button == 1 && QuickJoin.canFavorite(e.gui, e.id)) QuickJoin.toggleFavorite(e.gui, e.id);
                else if (button == 0) QuickJoin.run(this.minecraft, QuickJoin.func(e.gui, e.id));
                return true;
            }
            return false;
        }
        for (Tile t : tiles) {
            if (!Vanilla.inside(mx, my, t.x, t.y, t.w, TILE_H)) continue;
            if (button == 1 && QuickJoin.canFavorite(guiName, t.id)) QuickJoin.toggleFavorite(guiName, t.id);
            else if (button == 0) QuickJoin.run(this.minecraft, QuickJoin.func(guiName, t.id));
            return true;
        }
        return false;
    }

    @Override
    protected boolean menuScroll(double mx, double my, double amount) {
        if (search == null) return false;
        scroll -= (int) Math.signum(amount) * 3;
        return true;
    }

    @Override
    protected boolean menuKey(int key, int scancode, int modifiers) {
        return search != null && key != dev.dusk.client.compat.InputConstants.KEY_ESCAPE && search.keyPressed(key, modifiers);
    }

    @Override
    protected boolean menuChar(char ch) {
        return search != null && search.charTyped(ch);
    }
}
