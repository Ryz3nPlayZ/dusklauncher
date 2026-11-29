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
