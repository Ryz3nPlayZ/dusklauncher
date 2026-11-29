package dev.dusk.client.gui;

import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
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

    /** The key that opens and closes the menu (Right Shift unless rebound). */
    public static boolean isMenuKey(int key, int scancode) {
        return DuskScreen.isSettingsKey(key, scancode);
    }
}
