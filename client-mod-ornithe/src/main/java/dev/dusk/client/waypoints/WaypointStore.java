package dev.dusk.client.waypoints;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.server.integrated.IntegratedServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every waypoint, per server or singleplayer world, in
 * {@code config/duskclient-waypoints.json} (the same file and format as the
 * modern build). Loaded once, written on each change.
 */
public final class WaypointStore {
    private WaypointStore() {}

    private static final Logger LOG = LogManager.getLogger("Dusk Client");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final class Waypoint {
        public String name;
        public int x, y, z;
        /** Dimension path: overworld, the_nether, the_end. */
        public String dim;
        public int color;
        public boolean visible = true;
        /** Set by the automatic death marker, which replaces the previous one. */
        public boolean death;

        public Waypoint(String name, int x, int y, int z, String dim, int color) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.dim = dim;
            this.color = color;
        }
    }

    private static Map<String, List<Waypoint>> all;

    private static Path file() {
        return Minecraft.getInstance().gameDir.toPath().resolve("config/duskclient-waypoints.json");
    }

    private static Map<String, List<Waypoint>> all() {
        if (all == null) {
            all = new LinkedHashMap<String, List<Waypoint>>();
            try {
                Path path = file();
                if (Files.exists(path)) {
                    Map<String, List<Waypoint>> parsed = GSON.fromJson(new String(Files.readAllBytes(path), StandardCharsets.UTF_8),
                            new TypeToken<LinkedHashMap<String, List<Waypoint>>>() {}.getType());
                    if (parsed != null) all = parsed;
                }
            } catch (Exception e) {
                LOG.warn("Could not read waypoints", e);
            }
        }
        return all;
    }

    public static void save() {
        if (all == null) return;
        for (Iterator<List<Waypoint>> it = all.values().iterator(); it.hasNext(); ) if (it.next().isEmpty()) it.remove();
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            Files.write(path, GSON.toJson(all).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            LOG.warn("Could not save waypoints", e);
        }
    }

    /** Which save the player is in: a server's address or a world folder; null in the menus. */
    public static String worldKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.world == null) return null;
        IntegratedServer local = mc.getServer();
        if (local != null && mc.isIntegratedServerRunning()) {
            String dir = local.getWorldSaveName();
            return "world:" + (dir != null ? dir : local.getWorldName());
        }
        ServerListEntry server = mc.getCurrentServerEntry();
        if (server != null && server.ip != null && !server.ip.trim().isEmpty()) return "server:" + server.ip.trim().toLowerCase(Locale.ROOT);
        return null;
    }

    /** The current world's waypoints (live list; call {@link #save} after changing it). Empty in the menus. */
    public static List<Waypoint> current() {
        String key = worldKey();
        if (key == null) return new ArrayList<Waypoint>();
        Map<String, List<Waypoint>> map = all();
        List<Waypoint> list = map.get(key);
        if (list == null) map.put(key, list = new ArrayList<Waypoint>());
        return list;
    }

    /** Every other save that has waypoints, with how many, for importing. */
    public static Map<String, Integer> otherWorlds() {
        String here = worldKey();
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        for (Map.Entry<String, List<Waypoint>> e : all().entrySet()) {
            if (e.getKey().equals(here)) continue;
            int n = 0;
            for (Waypoint w : e.getValue()) if (!w.death) n++;
            if (n > 0) out.put(e.getKey(), n);
        }
        return out;
    }

    /** Copies {@code key}'s waypoints into this world, skipping death markers and names already here; returns how many. */
    public static int importFrom(String key) {
        List<Waypoint> source = all().get(key);
        String here = worldKey();
        if (source == null || here == null || key.equals(here)) return 0;
        List<Waypoint> list = current();
        int added = 0;
        for (Waypoint w : source) {
            if (w.death || find(w.name) != null) continue;
            Waypoint copy = new Waypoint(w.name, w.x, w.y, w.z, w.dim, w.color);
            copy.visible = w.visible;
            list.add(copy);
            added++;
        }
        if (added > 0) save();
        return added;
    }

    /** This world's waypoint called {@code name} (ignoring case), or null. */
    public static Waypoint find(String name) {
        for (Waypoint w : current()) if (w.name.equalsIgnoreCase(name)) return w;
        return null;
    }

    /** "server:play.example.net" → "play.example.net  ·  server" for lists. */
    public static String describe(String key) {
        int colon = key.indexOf(':');
        if (colon < 0) return key;
        String kind = key.substring(0, colon), name = key.substring(colon + 1);
        return name + (kind.equals("server") ? "  ·  server" : "  ·  singleplayer");
    }
}
