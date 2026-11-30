package dev.dusk.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.Input;
import dev.dusk.client.media.MediaScreen;
import dev.dusk.client.module.Module;
import dev.dusk.client.modules.render.Styles;
import dev.dusk.client.styles.StyleLooks;
import dev.dusk.client.styles.StylePacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What Dusk+ draws Dusk's menu from. Dusk keeps the modules, their settings and the pages; Dusk+
 * reaches this class by name and only shows and edits them, so neither mod needs the other to
 * build. Everything here takes and returns plain values (strings, booleans, screens as Object).
 *
 * <p>Without Dusk+ nothing calls it and Dusk's own window is the menu.
 */
public final class DuskApi {
    /** Raised when a method changes meaning, so Dusk+ can tell an old Dusk from a new one. */
    public static final int VERSION = 1;

    private DuskApi() {}

    // ---- modules ---------------------------------------------------------------------------

    /** Module ids in the order Dusk's own window lists them: by category, then as registered. */
    public static List<String> modules() {
        List<String> out = new ArrayList<>();
        if (DuskClient.modules() == null) return out;
        for (Module.Category cat : Module.Category.values()) {
            for (Module m : DuskClient.modules().all()) if (m.category() == cat) out.add(m.id());
        }
        return out;
    }

    @Nullable
    public static Object module(String id) {
        return find(id);
    }

    public static String name(String id) {
        Module m = find(id);
        return m == null ? id : m.name();
    }

    public static String description(String id) {
        Module m = find(id);
        return m == null ? "" : m.description();
    }

    /** The sidebar entry the module sits under: HUD, RENDER, MOVEMENT or UTILITY. */
    public static String category(String id) {
        Module m = find(id);
        if (m == null) return "UTILITY";
        return m.category() == Module.Category.MISC ? "UTILITY" : m.category().name();
    }

    public static boolean isNew(String id) {
        return DuskSettingsScreen.NEW_IDS.contains(id);
    }

    public static boolean enabled(String id) {
        Module m = find(id);
        return m != null && m.enabled();
    }

    /** Switched off by the server: shown, but can't be turned on. */
    public static boolean blocked(String id) {
        Module m = find(id);
        return m != null && m.blocked();
    }

    public static void setEnabled(String id, boolean on) {
        Module m = find(id);
        if (m == null || m.blocked() || m.enabled() == on) return;
        m.setEnabled(on);
        save();
    }

    /** Words a search for this module should match: its name, description and setting names. */
    public static String searchText(String id) {
        Module m = find(id);
        if (m == null) return id;
        StringBuilder out = new StringBuilder(m.name()).append(' ').append(m.description());
        for (var s : m.settings()) out.append(' ').append(s.name());
        return out.toString();
    }

    public static void save() {
        if (DuskClient.modules() != null) DuskClient.modules().saveConfig();
    }

    @Nullable
    private static Module find(String id) {
        if (DuskClient.modules() == null) return null;
        for (Module m : DuskClient.modules().all()) if (m.id().equals(id)) return m;
        return null;
    }

    // ---- module toggle keys ----------------------------------------------------------------

    /** Every module's toggle key, each {id, "Toggle name", key name ("key.keyboard.r") or "", label}. */
    public static List<String[]> toggleKeys() {
        List<String[]> out = new ArrayList<>();
        for (String id : modules()) {
            Module m = find(id);
            var toggle = m.toggleKey();
            String key = toggle.bound() ? Input.KEYBOARD.getOrCreate(toggle.get()).getName() : "";
            out.add(new String[]{id, "Toggle " + m.name(), key, toggle.keyName()});
        }
        return out;
    }

    /** Binds a module's toggle key by name; false for a key a toggle can't hold (a mouse button). */
    public static boolean setToggleKey(String id, String keyName) {
        Module m = find(id);
        if (m == null) return false;
        InputConstants.Key key;
        try {
            key = InputConstants.getKey(keyName);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (key.getType() != Input.KEYBOARD) return false;
        m.toggleKey().set(key.getValue());
        MenuScreen.saveModules();
        return true;
    }

    public static void resetToggleKey(String id) {
        Module m = find(id);
        if (m == null) return;
        m.toggleKey().reset();
        MenuScreen.saveModules();
    }

    public static void clearToggleKey(String id) {
        Module m = find(id);
        if (m == null) return;
        m.toggleKey().set(Input.UNKNOWN);
        MenuScreen.saveModules();
    }

    // ---- packs (Modrinth) --------------------------------------------------------------------
    // Both block on the network, so Dusk+ calls them off the game thread.

    /**
     * One page of Modrinth resource packs or shaders for this version: {total hits, rows}, each row
     * {id, title, author, description, downloads, icon url or ""}. Throws when Modrinth can't be reached.
     */
    public static Object[] packSearch(boolean shaders, String query, int offset) throws java.io.IOException {
        PackBrowserScreen.Page page = PackBrowserScreen.search(shaders, query.trim(), offset);
        List<String[]> rows = new ArrayList<>();
        for (PackBrowserScreen.Hit h : page.hits()) {
            rows.add(new String[]{h.id(), h.title(), h.author(), h.description(), Long.toString(h.downloads()), h.icon() == null ? "" : h.icon()});
        }
        return new Object[]{page.total(), rows};
    }

    /** Installs a pack's newest file for this version; null when it worked, else why it didn't. */
    @Nullable
    public static String packInstall(boolean shaders, String id) {
        return PackBrowserScreen.install(shaders, id);
    }

    /** Shaders need Iris to do anything. */
    public static boolean irisLoaded() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris");
    }

    public static void openPackFolder(boolean shaders) {
        java.nio.file.Path dir = PackBrowserScreen.folder(shaders);
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (java.io.IOException ignored) {
        }
        PackBrowserScreen.openFolder(dir);
    }

    // ---- pages -------------------------------------------------------------------------------

    /** Every sidebar entry in order, each {section, entry, label, "world" or ""}. */
    public static List<String[]> pages() {
        List<String[]> out = new ArrayList<>();
        for (MenuFrame.Entry e : MenuFrame.Entry.values()) {
            out.add(new String[]{e.section.name(), e.name(), e.label, e.world ? "world" : ""});
        }
        return out;
    }

    /** The label Dusk gives a sidebar section. */
    public static String sectionLabel(String section) {
        try {
            return MenuFrame.Section.valueOf(section).label;
        } catch (IllegalArgumentException e) {
            return section;
        }
    }

    /** The module category Dusk's window last showed, so both windows open on the same one. */
    public static String lastTab() {
        return DuskSettingsScreen.tabName();
    }

    /**
     * Opens one of Dusk's pages (Styles, Packs, Friends, Keybinds, ...) over {@code parent};
     * leaving it comes back to {@code parent}. False for a page that needs a world when there is none.
     */
    public static boolean openPage(String entry, @Nullable Object parent) {
        MenuFrame.Entry to;
        try {
            to = MenuFrame.Entry.valueOf(entry);
        } catch (IllegalArgumentException e) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (to.world && mc.level == null) return false;
        Screen from = parent instanceof Screen s ? s : null;
        if (to == MenuFrame.Entry.WARDROBE) { WardrobeScreen.show(from); return true; }
        // the page's own sidebar and Esc go back through a module window made over parent,
        // which Dusk+ shows as its own window again
        DuskSettingsScreen hub = new DuskSettingsScreen(from);
        Screen screen = switch (to) {
            case STYLES -> new StylesScreen(hub);
            case PACKS -> new PackBrowserScreen(hub, PackBrowserScreen.RESOURCE_PACKS);
            case WARDROBE -> new WardrobeScreen(hub);
            case LAYOUT -> new HudEditorScreen(hub);
            case FRIENDS -> new SocialScreen(hub);
            case QUESTS -> new QuestsScreen(hub);
            case MEDIA -> new MediaScreen(hub, MediaScreen.SCREENSHOTS);
            case WAYPOINTS -> new WaypointsScreen(hub);
            case STATS -> new DuskStatsScreen(hub);
            case PERFORMANCE -> new PerformanceScreen(hub);
            case KEYBINDS -> new KeyboardScreen(hub);
            case PREFERENCES -> DuskSettingsScreen.page(from, to);
            default -> null;
        };
        if (screen == null) return false;
        Compat.setScreen(mc, screen);
        return true;
    }

    /**
     * True for Dusk's module window showing its module list, the screen Dusk+ swaps for its own
     * window. Its Preferences, Keybinds and a module's settings are left to Dusk.
     */
    public static boolean isModuleWindow(@Nullable Object screen) {
        return screen instanceof DuskSettingsScreen d && d.showsList();
    }

    @Nullable
    public static Object parentOf(@Nullable Object screen) {
        return screen instanceof MenuScreen m ? m.parent : null;
    }

    // ---- preferences -------------------------------------------------------------------------

    /** The Preferences page's rows, each {id, label, "bool" or "text"}; the menu key is on Keybinds. */
    public static List<String[]> preferences() {
        return List.of(
                new String[]{"modern", "Modern look", "bool"},
                new String[]{"hudSmoothFont", "Smooth HUD text", "bool"},
                new String[]{"duskTitle", "Dusk title screen", "bool"},
                new String[]{"titleScene", "Animated title scene", "bool"},
                new String[]{"showAccountTile", "Show account on title screen", "bool"},
                new String[]{"backgroundPath", "Launcher background (PNG/JPG path, empty for the default)", "text"});
    }

    @Nullable
    public static Object preference(String id) {
        var c = dev.dusk.client.config.DuskConfig.get();
        return switch (id) {
            case "modern" -> Theme.modern();
            case "hudSmoothFont" -> c.hudSmoothFont;
            case "duskTitle" -> c.duskTitle;
            case "titleScene" -> c.titleScene;
            case "showAccountTile" -> c.showAccountTile;
            case "backgroundPath" -> c.backgroundPath;
            default -> null;
        };
    }

    public static void setPreference(String id, Object value) {
        var c = dev.dusk.client.config.DuskConfig.get();
        switch (id) {
            case "modern" -> { Theme.setModern((Boolean) value); return; }
            case "hudSmoothFont" -> c.hudSmoothFont = (Boolean) value;
            case "duskTitle" -> c.duskTitle = (Boolean) value;
            case "titleScene" -> c.titleScene = (Boolean) value;
            case "showAccountTile" -> c.showAccountTile = (Boolean) value;
            case "backgroundPath" -> c.backgroundPath = ((String) value).trim();
            default -> { return; }
        }
        dev.dusk.client.config.DuskConfig.save();
    }

    // ---- performance -------------------------------------------------------------------------

    /** The Performance page's rows for "OVERVIEW", "CLIENT" or "THREADS"; see {@link PerfReport}. Call about once a second. */
    public static List<Object[]> perf(String tab, boolean live) {
        // shortcut: only marks the menu open while this page polls, so time on other Dusk+ pages still counts as play
        dev.dusk.client.perf.Perf.menuOpen();
        dev.dusk.client.perf.Perf.watchThreads();
        return PerfReport.build(tab, live);
    }

    /** False until a few seconds of play are recorded, so the page starts on live numbers. */
    public static boolean perfHasPlay() {
        return dev.dusk.client.perf.Perf.play() != null;
    }

    // ---- waypoints ---------------------------------------------------------------------------
    // Waypoints are named by their place in this world's list, which Dusk+ reads again after each change.

    /** This world's waypoints, each {name, "x, y, z · Dimension · distance", colour (ARGB), "shown" or ""}. */
    public static List<Object[]> waypoints() {
        List<Object[]> out = new ArrayList<>();
        for (var w : dev.dusk.client.waypoints.WaypointStore.current()) {
            String dist = WaypointsScreen.distanceTo(w);
            out.add(new Object[]{w.name, w.x + ", " + w.y + ", " + w.z + "  ·  " + WaypointsScreen.dimName(w.dim)
                    + (dist != null ? "  ·  " + dist : ""), w.color | 0xFF000000, w.visible ? "shown" : ""});
        }
        return out;
    }

    /** True with a player to add a waypoint where they stand. */
    public static boolean canAddWaypoint() {
        return Minecraft.getInstance().player != null;
    }

    /** Adds one where the player stands; its place in the list, or -1 without a player. */
    public static int addWaypoint() {
        var player = Minecraft.getInstance().player;
        if (player == null) return -1;
        dev.dusk.client.modules.misc.Waypoints.add(player, null);
        return dev.dusk.client.waypoints.WaypointStore.current().size() - 1;
    }

    @Nullable
    private static dev.dusk.client.waypoints.WaypointStore.Waypoint waypoint(int i) {
        var all = dev.dusk.client.waypoints.WaypointStore.current();
        return i >= 0 && i < all.size() ? all.get(i) : null;
    }

    public static void renameWaypoint(int i, String name) {
        var w = waypoint(i);
        if (w == null || name.isBlank() || name.trim().equals(w.name)) return;
        w.name = name.trim();
        dev.dusk.client.waypoints.WaypointStore.save();
    }

    /** Moves one to "x y z" (spaces or commas); false when that isn't three whole numbers. */
    public static boolean moveWaypoint(int i, String coords) {
        var w = waypoint(i);
        String[] parts = coords.trim().split("[\\s,]+");
        if (w == null || parts.length != 3) return false;
        try {
            int x = Integer.parseInt(parts[0]), y = Integer.parseInt(parts[1]), z = Integer.parseInt(parts[2]);
            w.x = x;
            w.y = y;
            w.z = z;
        } catch (NumberFormatException e) {
            return false;
        }
        dev.dusk.client.waypoints.WaypointStore.save();
        return true;
    }

    /** Steps its colour through the palette, back for a negative step. */
    public static void recolorWaypoint(int i, int step) {
        var w = waypoint(i);
        if (w == null) return;
        w.color = WaypointsScreen.nextColor(w.color, step);
        dev.dusk.client.waypoints.WaypointStore.save();
    }

    public static void toggleWaypoint(int i) {
        var w = waypoint(i);
        if (w == null) return;
        w.visible = !w.visible;
        dev.dusk.client.waypoints.WaypointStore.save();
    }

    public static void deleteWaypoint(int i) {
        var w = waypoint(i);
        if (w == null) return;
        dev.dusk.client.waypoints.WaypointStore.current().remove(w);
        dev.dusk.client.waypoints.WaypointStore.save();
    }

    /** Other worlds and servers with waypoints, each {key, name, count}; importing needs a world ({@link #canImportWaypoints}). */
    public static List<Object[]> waypointWorlds() {
        List<Object[]> out = new ArrayList<>();
        dev.dusk.client.waypoints.WaypointStore.otherWorlds().forEach((key, n) ->
                out.add(new Object[]{key, dev.dusk.client.waypoints.WaypointStore.describe(key), n}));
        return out;
    }

    public static boolean canImportWaypoints() {
        return dev.dusk.client.waypoints.WaypointStore.worldKey() != null;
    }

    /** Copies another world's waypoints into this one; how many came over. */
    public static int importWaypoints(String key) {
        return canImportWaypoints() ? dev.dusk.client.waypoints.WaypointStore.importFrom(key) : 0;
    }

    // ---- quests ------------------------------------------------------------------------------

    /**
     * Blocks on Dusk's server. The boards as {coins, claimable, daily reset s, weekly reset s,
     * streak {days, today min, need min, coins, done, claimed, long[] cycle, cycle day},
     * daily, weekly, achievements}, each quest {id, title, "progress / goal", fraction, coins, done, claimed};
     * or why they couldn't be read, as a String.
     */
    public static Object quests() {
        try {
            return questBoards(dev.dusk.client.social.Social.quests());
        } catch (java.io.IOException | RuntimeException e) {
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
    }

    /** Claims a quest, "streak" or "all": {coins paid, boards} as in {@link #quests}, or the error as a String. */
    public static Object claimQuest(String id) {
        try {
            var c = dev.dusk.client.social.Social.claim(id);
            return new Object[]{c.paid(), questBoards(c.quests())};
        } catch (java.io.IOException | RuntimeException e) {
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
    }

    private static Object[] questBoards(dev.dusk.client.social.Social.Quests q) {
        dev.dusk.client.social.SocialNotifier.ready(q.claimable());
        var s = q.streak();
        Object[] streak = {s.days(), s.todayMinutes(), s.needMinutes(), s.coins(), s.done(), s.claimed(),
                s.cycle().stream().mapToLong(Long::longValue).toArray(), s.cycleDay()};
        return new Object[]{q.coins(), q.claimable(), q.dailyReset(), q.weeklyReset(), streak,
                questRows(q.daily()), questRows(q.weekly()), questRows(q.achievements())};
    }

    private static List<Object[]> questRows(List<dev.dusk.client.social.Social.Quest> quests) {
        List<Object[]> out = new ArrayList<>();
        for (var q : quests) {
            String count = QuestsScreen.amount(Math.min(q.progress(), q.goal()), q.unit()) + " / " + QuestsScreen.amount(q.goal(), q.unit());
            double done = q.goal() <= 0 ? 1.0 : Math.min(1.0, q.progress() / (double) q.goal());
            out.add(new Object[]{q.id(), q.title(), count, done, q.coins(), q.done(), q.claimed()});
        }
        return out;
    }

    // ---- media -------------------------------------------------------------------------------
    // Tabs are MediaScreen's: 0 screenshots, 1 videos, 2 clips, 3 replays. Files are named by their path.

    /** Reads every file, so off the render thread: each {path, title, info line}, newest first. */
    public static List<Object[]> media(int tab) {
        List<Object[]> out = new ArrayList<>();
        for (var e : MediaScreen.list(tab)) out.add(new Object[]{e.path().toString(), MediaScreen.title(e), MediaScreen.info(tab, e)});
        return out;
    }

    /** A screenshot's bytes, or a video's or recording's thumbnail; null when there is none. */
    public static byte @Nullable [] mediaImage(int tab, String path) {
        try {
            return MediaScreen.thumbBytes(tab, java.nio.file.Path.of(path));
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        }
    }

    /** What happened, for the page's status line. */
    public static String deleteMedia(int tab, String path) {
        var p = java.nio.file.Path.of(path);
        try {
            MediaScreen.delete(tab, p);
            return p.getFileName() + " deleted.";
        } catch (java.io.IOException e) {
            return "Could not delete " + p.getFileName() + ": " + e.getMessage();
        }
    }

    public static void openMedia(String path) {
        dev.dusk.client.media.Mcpr.openInOs(java.nio.file.Path.of(path));
    }

    public static void openMediaFolder(int tab) {
        var dir = MediaScreen.dir(tab);
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (java.io.IOException ignored) {
        }
        dev.dusk.client.media.Mcpr.openInOs(dir);
    }

    public static boolean canWatchMedia() {
        return MediaScreen.canWatchNow();
    }

    /** Plays a clip or replay in the replay viewer; null once it opens, else why not. */
    @Nullable
    public static String watchMedia(String path) {
        if (!MediaScreen.canWatchNow()) return "Leave the world to watch a recording.";
        return dev.dusk.client.media.MediaBackend.watch(java.nio.file.Path.of(path));
    }

    /** The line under a tab's grid, or null. */
    @Nullable
    public static String mediaStatus(int tab) {
        return MediaScreen.status(tab);
    }

    /** {heading, how to make some} for an empty tab. */
    public static String[] mediaEmpty(int tab) {
        return MediaScreen.empty(tab);
    }

    /** The recording settings, each {"section", "note" or "choice", label, help, String[][] {value, label} choices, current value, enabled}. */
    public static List<Object[]> mediaSettings() {
        List<Object[]> out = new ArrayList<>();
        for (var r : MediaScreen.rows()) {
            String kind = r.heading() ? "section" : r.pick() == null ? "note" : "choice";
            out.add(new Object[]{kind, r.label(), r.desc(), r.opts(), r.current(), r.enabled()});
        }
        return out;
    }

    /** Picks a value for the setting at {@code index} in {@link #mediaSettings}. */
    public static void setMediaSetting(int index, String value) {
        var rows = MediaScreen.rows();
        if (index < 0 || index >= rows.size()) return;
        var r = rows.get(index);
        if (!r.enabled() || r.pick() == null) return;
        for (String[] o : r.opts()) {
            if (o[0].equals(value)) {
                r.pick().accept(value);
                return;
            }
        }
    }

    // ---- styles -------------------------------------------------------------------------------
    // StylesScreen's page: one pack a category, add-ons on top, a look a category, saved setups.
    // The game's resources reload once, when Dusk+ leaves the page, as when StylesScreen closes.

    private static volatile List<StylePacks.Style> styles = List.of();
    private static String stylesBefore = "";
    private static boolean stylesChanged;

    /** The page opened: remembers the picks, so leaving reloads only when they changed. */
    public static void stylesOpened() {
        Styles m = Styles.active();
        stylesBefore = m == null ? "" : m.signature();
        stylesChanged = false;
    }

    /** The page closed: applies what changed, turning Styles on if it was off. */
    public static void stylesClosed() {
        Styles m = Styles.get();
        if (!stylesChanged || m == null) return;
        stylesChanged = false;
        if (!m.enabled()) {
            m.setEnabled(true); // turning it on applies the picks
            save();
        } else if (!m.signature().equals(stylesBefore)) {
            StylePacks.apply();
        }
    }

    private static void stylesEdited() {
        save();
        stylesChanged = true;
    }

    /** Reads the styles folder, so off the render thread. */
    public static void scanStyles() {
        List<StylePacks.Style> found = StylePacks.scan();
        styles = found;
        Minecraft.getInstance().execute(() -> {
            Styles m = Styles.get();
            if (m != null && m.dropStale(file -> {
                var s = style(file);
                return s == null ? null : s.categories();
            })) stylesEdited();
        });
    }

    @Nullable
    private static StylePacks.Style style(@Nullable String file) {
        if (file == null) return null;
        for (var s : styles) if (s.file().equals(file)) return s;
        return null;
    }

    /** Each category as {id, name, has a pick or look}; Other only with packs in it. */
    public static List<Object[]> styleCategories() {
        Styles m = Styles.get();
        List<Object[]> out = new ArrayList<>();
        for (var c : StylePacks.CATEGORIES) {
            if (c.id().equals(StylePacks.OTHER) && styles.stream().noneMatch(s -> s.in(c.id()))) continue;
            boolean set = m != null && (m.pick(c.id()) != null || m.look(c.id()) != null);
            out.add(new Object[]{c.id(), c.name(), set});
        }
        return out;
    }

    /** A category's item picture from the game's own textures, or null for one drawn as a model. */
    public static byte @Nullable [] styleCategoryIcon(String id) {
        var c = StylePacks.category(id);
        if (c == null) return null;
        return itemTexture(c.icon().toString());
    }

    /**
     * An item's picture from its mod's jar, by id: its item texture, else its block's, else (for stairs,
     * slabs and the like) the block it is made of.
     */
    // shortcut: flat textures from the jars, so resource packs and model-only items (chest, shield) don't show; render items offscreen if people ask
    static byte @Nullable [] itemTexture(String id) {
        int colon = id.indexOf(':');
        String ns = colon < 0 ? "minecraft" : id.substring(0, colon), name = id.substring(colon + 1);
        String base = name.replaceFirst("_(stairs|slab|wall|fence_gate|fence|pressure_plate|button|carpet|pane)$", "");
        for (String p : new String[]{"item/" + name, "block/" + name, "block/" + name + "_side", "block/" + name + "_front",
                "block/" + name + "_top", "block/" + base, "block/" + base + "s", "block/" + base + "_planks", "block/" + base + "_block"}) {
            try (var in = Minecraft.class.getClassLoader().getResourceAsStream("assets/" + ns + "/textures/" + p + ".png")) {
                if (in != null) return in.readAllBytes();
            } catch (java.io.IOException ignored) {
            }
        }
        return null;
    }

    // ---- statistics -------------------------------------------------------------------------------

    /** A Stats tab (0 general, 1 items, 2 mobs) as {name, id, mod, kind, int[] values, shown, is block, icon item id}. */
    public static List<Object[]> stats(int tab, boolean rebuild) {
        return DuskStatsScreen.pageRows(tab, rebuild);
    }

    /** The picture for an item id, or for a mob its spawn egg's; before 1.21.5 every egg shares one picture. */
    public static byte @Nullable [] statIcon(String itemId) {
        byte[] b = itemTexture(itemId);
        return b != null || !itemId.endsWith("_spawn_egg") ? b : itemTexture("minecraft:spawn_egg");
    }

    /** A category's packs as {file, name, add-on, picked}, the main ones first; the list starts with Default {"", ...}. */
    public static List<Object[]> styles(String category) {
        Styles m = Styles.get();
        List<Object[]> out = new ArrayList<>();
        out.add(new Object[]{"", "Default", false, m == null || m.pick(category) == null});
        for (boolean addons : new boolean[]{false, true}) {
            for (var s : styles) {
                if (!s.in(category) || s.addon() != addons) continue;
                boolean on = m != null && (addons ? m.addonOn(s.file()) : s.file().equals(m.pick(category)));
                out.add(new Object[]{s.file(), s.name(), addons, on});
            }
        }
        return out;
    }

    /** A pack's own picture, or null. */
    public static byte @Nullable [] styleIcon(String file) {
        var s = style(file);
        return s == null ? null : s.icon();
    }

    /** Picks {@code file} for {@code category} ("" for Default); an add-on turns on or off instead. */
    public static void pickStyle(String category, String file) {
        Styles m = Styles.get();
        if (m == null) return;
        var s = file.isEmpty() ? null : style(file);
        if (s != null && s.addon()) m.setAddon(s.file(), !m.addonOn(s.file()));
        else if (s == null && m.pick(category) == null) return;
        else if (s != null && s.file().equals(m.pick(category))) return;
        else m.setPick(category, s == null ? null : s.file());
        stylesEdited();
    }

    /** The line beside the category's name. */
    public static String styleStatus(String category) {
        Styles m = Styles.get();
        var pick = m == null ? null : style(m.pick(category));
        if (stylesChanged) return "Shows when you leave this page";
        if (m != null && !m.enabled()) return "Styles is off; picking one turns it on";
        return pick != null ? "Using " + pick.name() : "Using the default look";
    }

    /** The looks as {id, name, swatch ARGB}: its own colours ("") first, then the presets. */
    public static List<Object[]> styleLooks() {
        List<Object[]> out = new ArrayList<>();
        out.add(new Object[]{"", "Its own colours", 0});
        for (var l : StyleLooks.PRESETS) out.add(new Object[]{l.id(), l.name(), l.swatch()});
        return out;
    }

    /** The category's look: "" for none, a preset id, or "#RRGGBB". */
    public static String styleLook(String category) {
        Styles m = Styles.get();
        String id = m == null ? null : m.look(category);
        return id == null ? "" : id;
    }

    /** Sets the look: "" for none, a preset id, or "#RRGGBB" for any colour. */
    public static void setStyleLook(String category, String id) {
        Styles m = Styles.get();
        if (m == null || id.equals(styleLook(category))) return;
        if (!id.isEmpty() && StyleLooks.byId(id) == null) return;
        m.setLook(category, id.isEmpty() ? null : id.startsWith("#") ? id.toUpperCase(java.util.Locale.ROOT) : id);
        stylesEdited();
    }

    /** The crystal see-through setting's value, or null where it doesn't apply. */
    @Nullable
    public static String styleSeeThrough(String category) {
        Styles m = Styles.get();
        return category.equals("crystal") && Styles.crystalHooked && m != null ? m.seeThrough() : null;
    }

    public static void cycleStyleSeeThrough() {
        Styles m = Styles.get();
        if (m == null) return;
        m.cycleSeeThrough();
        save();
    }

    public static List<String> styleSetups() {
        Styles m = Styles.get();
        return m == null ? List.of() : m.setupNames();
    }

    /** Saves every pick and look as "Setup N"; its name. */
    @Nullable
    public static String saveStyleSetup() {
        Styles m = Styles.get();
        if (m == null) return null;
        var names = m.setupNames();
        int n = names.size() + 1;
        while (names.contains("Setup " + n)) n++;
        m.saveSetup("Setup " + n);
        save();
        return "Setup " + n;
    }

    public static void useStyleSetup(String name) {
        Styles m = Styles.get();
        if (m != null && m.loadSetup(name)) stylesEdited();
    }

    public static void deleteStyleSetup(String name) {
        Styles m = Styles.get();
        if (m == null) return;
        m.deleteSetup(name);
        save();
    }

    public static void openStylesFolder() {
        var dir = StylePacks.folder();
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (java.io.IOException ignored) {
        }
        PackBrowserScreen.openFolder(dir);
    }

    // ---- pages Dusk+ draws itself ------------------------------------------------------------

    private static volatile java.util.Set<String> drawn = java.util.Set.of();
    @Nullable
    private static volatile String wanted;

    /** Dusk+ names the sidebar entries it draws in its own window, so Dusk's pages hand them over. */
    public static void setDrawn(List<String> entries) {
        drawn = java.util.Set.copyOf(entries);
    }

    static boolean drawnByDuskPlus(MenuFrame.Entry to) {
        if (!drawn.contains(to.name())) return false;
        wanted = to.name();
        return true;
    }

    /** The entry a Dusk page asked Dusk+'s window to show, once. */
    @Nullable
    public static String takeWanted() {
        String out = wanted;
        wanted = null;
        return out;
    }

    /** The key that opens and closes the menu (Right Shift unless rebound). */
    public static boolean isMenuKey(int key, int scancode) {
        return DuskScreen.isSettingsKey(key, scancode);
    }
}
