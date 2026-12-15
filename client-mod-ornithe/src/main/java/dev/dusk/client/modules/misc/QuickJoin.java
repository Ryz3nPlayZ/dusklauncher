package dev.dusk.client.modules.misc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.Input;
import dev.dusk.client.gui.QuickJoinScreen;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.KeySetting;
import dev.dusk.client.module.setting.TextSetting;
import dev.dusk.client.util.HypixelLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.LiteralText;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A game picker for Hypixel: /quickjoin, an alias or a key opens tiles for
 * every game and mode, with favorites (right-click) and search. HyLobby's
 * QuickJoin (GPL-3.0, TomekoYT); the layout file is QuickJoin's guis.json
 * as HyLobby ships it.
 */
public class QuickJoin extends Module {
    public static final String MAIN = "QuickJoinGui";
    private static final String PREFIX = "§6[§bQuickJoin§6]§c ";
    private static final int PENDING_TIMEOUT = 40;

    private static QuickJoin instance;
    private static JsonObject guis;

    private final BoolSetting aliasOn = add(new BoolSetting("alias", "Command alias", true), "Commands");
    private final TextSetting alias = add(new TextSetting("aliasName", "Alias", "qj", 16), "Commands");
    private final BoolSetting favoritesOn = add(new BoolSetting("favorites", "Favorites", true), "Favorites");
    private final TextSetting favorites = add(new TextSetting("favoriteList", "Favorite list", "", 4000), "Favorites");
    private final KeySetting openKey = add(new KeySetting("quickjoin_open", "Open QuickJoin", Input.UNKNOWN), "Keybinds");
    private final KeySetting searchKey = add(new KeySetting("quickjoin_search", "Open QuickJoin search", Input.UNKNOWN), "Keybinds");

    private Screen pending;
    private int pendingTicks;

    public QuickJoin() {
        super("quickjoin", "QuickJoin", Category.MISC,
                "A game picker for Hypixel: /quickjoin, /qj or a key, with favorites and search.");
        instance = this;
        alias.visibleWhen(aliasOn::get);
        favorites.visibleWhen(() -> false);
        setEnabled(true);
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        while (openKey.mapping().consumeClick()) open(MAIN);
        while (searchKey.mapping().consumeClick()) open(QuickJoinScreen.SEARCH);
        if (mc.player == null) {
            pending = null;
            return;
        }
        // the chat screen is still closing when the command arrives
        if (pending != null && mc.screen == null) {
            Compat.setScreen(mc, pending);
            pending = null;
        } else if (pending != null && ++pendingTicks > PENDING_TIMEOUT) {
            pending = null;
        }
    }

    /** Outgoing chat; true when it was /quickjoin or the alias. */
    public static boolean command(String message) {
        QuickJoin m = instance;
        if (m == null || !m.enabled() || !message.startsWith("/")) return false;
        String name = message.substring(1).trim().toLowerCase(Locale.ROOT);
        if (name.isEmpty() || name.contains(" ")) return false;
        String a = m.alias.get().trim().toLowerCase(Locale.ROOT).replaceAll("^/|\\s+", "");
        if (!name.equals("quickjoin") && !(m.aliasOn.get() && !a.isEmpty() && name.equals(a))) return false;
        m.open(MAIN);
        return true;
    }

    private void open(String gui) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!HypixelLocation.onHypixel()) {
            mc.gui.getChat().addMessage(new LiteralText(PREFIX + "You are not on Hypixel."));
            return;
        }
        pending = new QuickJoinScreen(gui);
        pendingTicks = 0;
    }

    // ---- layout ----------------------------------------------------------------

    /** The guis.json "guis" object, read once from the jar. */
    public static JsonObject guis() {
        if (guis == null) {
            guis = new JsonObject();
            try (InputStream in = QuickJoin.class.getResourceAsStream("/assets/duskclient/quickjoin/guis.json")) {
                if (in != null) {
                    JsonElement root = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
                    guis = root.getAsJsonObject().getAsJsonObject("guis");
                }
            } catch (Exception ignored) {
                // an unreadable layout just shows an empty picker
            }
        }
        return guis;
    }

    public static JsonObject gui(String name) {
        JsonElement e = name == null ? null : guis().get(name);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    public static JsonObject func(String gui, int id) {
        JsonObject g = gui(gui);
        JsonObject funcs = g == null ? null : obj(g, "funcs");
        return funcs == null ? null : obj(funcs, String.valueOf(id));
    }

    public static JsonObject button(String gui, int id) {
        JsonObject g = gui(gui);
        if (g == null || !g.has("buttons")) return null;
        for (JsonElement b : g.getAsJsonArray("buttons")) {
            if (b.isJsonObject() && b.getAsJsonObject().get("id").getAsInt() == id) return b.getAsJsonObject();
        }
        return null;
    }

    public static JsonObject obj(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    public static String str(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    /** Runs a tile's function: open another page, send a command, print a line or close. */
    public static void run(Minecraft mc, JsonObject func) {
        if (func == null || mc.player == null) return;
        String type = str(func, "type"), value = str(func, "string");
        if (value == null) value = "";
        if ("opengui".equals(type)) {
            Compat.setScreen(mc, new QuickJoinScreen(value));
            return;
        }
        Compat.setScreen(mc, null);
        if ("command".equals(type)) {
            mc.player.sendChat(value);
        } else if ("chat".equals(type)) {
            mc.gui.getChat().addMessage(new LiteralText(value));
        } else if ("repeat".equals(type)) {
            int times = func.has("times") ? Math.max(1, Math.min(20, func.get("times").getAsInt())) : 1;
            for (int i = 0; i < times; i++) mc.player.sendChat(value);
        }
    }

    // ---- favorites and search ------------------------------------------------------

    public static boolean favoritesOn() {
        return instance != null && instance.favoritesOn.get();
    }

    private static Set<String> favoriteSet() {
        Set<String> set = new LinkedHashSet<String>();
        if (instance == null) return set;
        for (String s : instance.favorites.get().split(";")) if (!s.isEmpty()) set.add(s);
        return set;
    }

    public static boolean isFavorite(String gui, int id) {
        return favoritesOn() && favoriteSet().contains(gui + "#" + id);
    }

    /** Only tiles that do something (not page links) can be favorites. */
    public static boolean canFavorite(String gui, int id) {
        JsonObject f = func(gui, id);
        return favoritesOn() && f != null && !"opengui".equals(str(f, "type"));
    }

    public static void toggleFavorite(String gui, int id) {
        Set<String> set = favoriteSet();
        String key = gui + "#" + id;
        if (!set.remove(key)) set.add(key);
        StringBuilder out = new StringBuilder();
        for (String s : set) out.append(out.length() == 0 ? "" : ";").append(s);
        instance.favorites.set(out.toString());
        if (dev.dusk.client.DuskClient.modules() != null) dev.dusk.client.DuskClient.modules().saveConfig();
    }

    /** One runnable tile anywhere in the layout, for the search list. */
    public static final class Entry {
        public final String gui, parent, child, color;
        public final int id;

        Entry(String gui, int id) {
            this.gui = gui;
            this.id = id;
            JsonObject g = gui(gui);
            String name = str(g, "name");
            this.parent = MAIN.equals(gui) || name == null ? "QuickJoin" : name;
            JsonObject b = button(gui, id);
            String label = str(b, "label"), code = str(b, "colorCode");
            this.child = label == null ? gui + "#" + id : label;
            this.color = code == null ? "§f" : code;
        }

        public String label() {
            return (isFavorite(gui, id) ? "§6✮ " : "") + "§b§l" + parent + " §r§7>> " + color + child;
        }

        boolean matches(String q) {
            String p = parent.toLowerCase(Locale.ROOT), c = child.toLowerCase(Locale.ROOT);
            return fuzzy(p, q) || fuzzy(c, q) || fuzzy(p + " >> " + c, q);
        }
    }

    /** Every runnable tile matching the query (favorites first when it's empty). */
    public static List<Entry> search(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Entry> out = new ArrayList<Entry>();
        if (q.isEmpty()) {
            for (String key : favoriteSet()) {
                int hash = key.lastIndexOf('#');
                try {
                    if (hash > 0) out.add(new Entry(key.substring(0, hash), Integer.parseInt(key.substring(hash + 1))));
                } catch (NumberFormatException ignored) {
                }
            }
            if (!out.isEmpty() && favoritesOn()) return out;
            out.clear();
        }
        for (Map.Entry<String, JsonElement> g : guis().entrySet()) {
            JsonObject funcs = g.getValue().isJsonObject() ? obj(g.getValue().getAsJsonObject(), "funcs") : null;
            if (funcs == null) continue;
            for (Map.Entry<String, JsonElement> f : funcs.entrySet()) {
                if (!f.getValue().isJsonObject() || "opengui".equals(str(f.getValue().getAsJsonObject(), "type"))) continue;
                try {
                    Entry e = new Entry(g.getKey(), Integer.parseInt(f.getKey()));
                    if (q.isEmpty() || e.matches(q)) out.add(e);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        Entry[] sorted = out.toArray(new Entry[0]);
        Arrays.sort(sorted, (a, b) -> a.parent.equals(b.parent) ? a.child.compareTo(b.child) : a.parent.compareTo(b.parent));
        return Arrays.asList(sorted);
    }

    /** A substring, or a whole string one edit away (typos). */
    static boolean fuzzy(String text, String q) {
        if (text.contains(q)) return true;
        int la = text.length(), lb = q.length();
        if (Math.abs(la - lb) > 1) return false;
        int i = 0, j = 0, edits = 0;
        while (i < la && j < lb) {
            if (text.charAt(i) == q.charAt(j)) {
                i++;
                j++;
                continue;
            }
            if (++edits > 1) return false;
            if (la > lb) i++;
            else if (lb > la) j++;
            else {
                i++;
                j++;
            }
        }
        return edits + (la - i) + (lb - j) <= 1;
    }
}
