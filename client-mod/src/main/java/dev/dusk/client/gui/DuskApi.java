package dev.dusk.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.Input;
import dev.dusk.client.media.MediaScreen;
import dev.dusk.client.module.Module;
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
