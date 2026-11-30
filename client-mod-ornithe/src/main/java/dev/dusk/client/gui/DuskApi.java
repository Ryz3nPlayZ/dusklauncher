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
