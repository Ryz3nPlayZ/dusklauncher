package dev.dusk.client.gui;

import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.Input;
import dev.dusk.client.media.MediaScreen;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.resourcepacks.ResourcePacksScreen;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What Dusk+ draws Dusk's menu from on 1.8.9, the same contract as the modern DuskApi. Pages this
 * version has no data methods for (packs, media, ...) Dusk+ leaves to Dusk's own screens.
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
        for (Category cat : Category.values()) {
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
        return m.category() == Category.MISC ? "UTILITY" : m.category().name();
    }

    public static boolean isNew(String id) {
        return DuskSettingsScreen.NEW_IDS.contains(id);
    }

    public static boolean enabled(String id) {
        Module m = find(id);
        return m != null && m.enabled();
    }

    /** No server can switch modules off on 1.8.9. */
    public static boolean blocked(String id) {
        return false;
    }

    public static void setEnabled(String id, boolean on) {
        Module m = find(id);
        if (m == null || m.enabled() == on) return;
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
        int code = Keys.code(keyName);
        if (code <= 0) return false;
        m.toggleKey().set(code);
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
     * Opens one of Dusk's pages over {@code parent}; leaving it comes back to {@code parent}.
     * False for a page that needs a world when there is none.
     */
    public static boolean openPage(String entry, @Nullable Object parent) {
        MenuFrame.Entry to;
        try {
            to = MenuFrame.Entry.valueOf(entry);
        } catch (IllegalArgumentException e) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (to.world && mc.world == null) return false;
        Screen from = parent instanceof Screen s ? s : null;
        // the page's own Esc goes back through a module window made over parent,
        // which Dusk+ shows as its own window again
        DuskSettingsScreen hub = new DuskSettingsScreen(from);
        Screen screen = switch (to) {
            case PACKS -> new ResourcePacksScreen(hub);
            case LAYOUT -> new HudEditorScreen(hub);
            case MEDIA -> new MediaScreen(hub, MediaScreen.VIDEOS);
            case KEYBINDS -> new KeyboardScreen(hub);
            case PREFERENCES -> DuskSettingsScreen.page(from, to);
            case WAYPOINTS -> new WaypointsScreen(hub);
            default -> null;
        };
        if (screen == null) return false;
        Compat.setScreen(mc, screen);
        return true;
    }

    /** True for Dusk's module window showing its module list, the screen Dusk+ swaps for its own. */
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

    // ---- packs (Modrinth); both block on the network, so Dusk+ calls them off the game thread ----

    public static Object[] packSearch(boolean shaders, String query, int offset) throws java.io.IOException {
        return PackSearch.search(shaders, query.trim(), offset);
    }

    @Nullable
    public static String packInstall(boolean shaders, String id) {
        return PackSearch.install(shaders, id);
    }

    /** No Iris on 1.8.9; shader packs there need OptiFine. */
    public static boolean irisLoaded() {
        return false;
    }

    public static void openPackFolder(boolean shaders) {
        java.nio.file.Path dir = PackSearch.folder(shaders);
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (java.io.IOException ignored) {
        }
        dev.dusk.client.media.ScreenRecorder.openInOs(dir);
    }

    // ---- media (Dusk+'s tabs: 0 screenshots, 1 videos, 2 clips, 3 replays, 4 settings) -------

    /** The tab's files, newest first, each {path, title, info}. */
    public static List<Object[]> media(int tab) {
        return MediaScreen.files(tab);
    }

    /** A screenshot's or video thumbnail's PNG bytes, or null. */
    @Nullable
    public static byte[] mediaImage(int tab, String path) {
        try {
            return MediaScreen.image(tab, java.nio.file.Paths.get(path));
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        }
    }

    public static String deleteMedia(int tab, String path) {
        java.nio.file.Path p = java.nio.file.Paths.get(path);
        try {
            MediaScreen.delete(tab, p);
            return p.getFileName() + " deleted.";
        } catch (java.io.IOException | RuntimeException e) {
            return "Could not delete " + p.getFileName() + ": " + e.getMessage();
        }
    }

    public static void openMedia(String path) {
        dev.dusk.client.media.ScreenRecorder.openInOs(java.nio.file.Paths.get(path));
    }

    public static void openMediaFolder(int tab) {
        java.nio.file.Path dir = MediaScreen.folder(tab);
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (java.io.IOException ignored) {
        }
        dev.dusk.client.media.ScreenRecorder.openInOs(dir);
    }

    public static boolean canWatchMedia() {
        return true;
    }

    /** 1.8.9 has no replay viewer; clips and videos are mp4s, so the OS player opens them. */
    @Nullable
    public static String watchMedia(String path) {
        String err = dev.dusk.client.media.ScreenRecorder.openInOs(java.nio.file.Paths.get(path));
        return err == null ? null : "Could not open it: " + err;
    }

    @Nullable
    public static String mediaStatus(int tab) {
        return MediaScreen.statusLine(tab);
    }

    public static String[] mediaEmpty(int tab) {
        return MediaScreen.emptyText(tab);
    }

    public static List<Object[]> mediaSettings() {
        return MediaScreen.settingRows();
    }

    public static void setMediaSetting(int index, String value) {
        MediaScreen.setSetting(index, value);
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

    // ---- stats -------------------------------------------------------------------------------

    /** A Stats tab (0 general, 1 items, 2 mobs) as {name, id, mod, kind, int[] values, shown, is block, icon item id}. */
    public static List<Object[]> stats(int tab, boolean rebuild) {
        return StatRows.rows(tab);
    }

    /** The picture for an item id as PNG bytes, or null. */
    public static byte @Nullable [] statIcon(String itemId) {
        return StatRows.icon(itemId);
    }

    // ---- waypoints ---------------------------------------------------------------------------
    // Waypoints are named by their place in this world's list, which Dusk+ reads again after each change.

    /** This world's waypoints, each {name, "x, y, z · Dimension · distance", colour (ARGB), "shown" or ""}. */
    public static List<Object[]> waypoints() {
        List<Object[]> out = new ArrayList<>();
        for (var w : dev.dusk.client.waypoints.WaypointStore.current()) {
            String dist = distanceTo(w);
            out.add(new Object[]{w.name, w.x + ", " + w.y + ", " + w.z + "  ·  " + dimName(w.dim)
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
        if (w == null || name.trim().isEmpty() || name.trim().equals(w.name)) return;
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
        w.color = nextColor(w.color, step);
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

    private static String dimName(String dim) {
        return switch (dim) {
            case "overworld" -> "Overworld";
            case "the_nether" -> "Nether";
            case "the_end" -> "End";
            default -> dim;
        };
    }

    /** How far the player is from it, or null without a player or when it doesn't show in this dimension. */
    @Nullable
    private static String distanceTo(dev.dusk.client.waypoints.WaypointStore.Waypoint w) {
        var m = dev.dusk.client.modules.misc.Waypoints.active();
        var player = Minecraft.getInstance().player;
        if (m == null || player == null) return null;
        double[] pos = m.positionIn(w, dev.dusk.client.modules.misc.Waypoints.dimension());
        if (pos == null) return null;
        double dx = pos[0] + 0.5 - player.x, dy = pos[1] - player.y, dz = pos[2] + 0.5 - player.z;
        return dev.dusk.client.modules.misc.Waypoints.formatDistance(Math.sqrt(dx * dx + dy * dy + dz * dz));
    }

    private static int nextColor(int color, int step) {
        int[] p = dev.dusk.client.modules.misc.Waypoints.PALETTE;
        int at = 0;
        for (int i = 0; i < p.length; i++) if (p[i] == (color | 0xFF000000)) at = i;
        return p[Math.floorMod(at + step, p.length)];
    }

    // ---- quests ------------------------------------------------------------------------------

    /** Blocks on Dusk's server: the boards in the modern DuskApi's shape, or why they couldn't be read, as a String. */
    public static Object quests() {
        try {
            return dev.dusk.client.social.Quests.boards();
        } catch (java.io.IOException | RuntimeException e) {
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
    }

    /** Claims a quest, "streak" or "all": {coins paid, boards}, or the error as a String. */
    public static Object claimQuest(String id) {
        try {
            return dev.dusk.client.social.Quests.claim(id);
        } catch (java.io.IOException | RuntimeException e) {
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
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
