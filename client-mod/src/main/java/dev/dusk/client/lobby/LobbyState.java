package dev.dusk.client.lobby;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.LobbyCompat;
import dev.dusk.client.config.DuskConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the lobby remembers between launches: the last place you played (to
 * resume it and to pick the music), how long you play each day and in each
 * place, and when to refresh the lobby's 360° of the world (a capture taken a
 * moment after you pause, so the menu doesn't cover it).
 *
 * Stored at {@code config/duskclient/lobby/state.json}; the captures sit
 * beside it in {@code screenshots/panorama_N.png}.
 */
public final class LobbyState {
    private static final Logger LOG = LoggerFactory.getLogger("duskclient/lobby");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** a pause this long before capturing: the menu's fade has finished and the player meant to stop */
    private static final int PAUSE_TICKS = 12;
    private static final long CAPTURE_EVERY_MS = 45_000, FLUSH_EVERY_MS = 60_000, MAX_STEP_MS = 1_000;
    private static final int KEEP_DAYS = 60, KEEP_PLACES = 40;

    /** The saved shape; public fields for Gson. */
    public static final class Data {
        /** "world" or "server"; empty before the first session */
        public String kind = "";
        /** the world's folder name, or the server's address */
        public String id = "";
        /** shown to the player */
        public String name = "";
        /** "overworld", "nether", "end" or "underwater" at the last moment seen */
        public String scene = "overworld";
        public long lastPlayed;
        /** ms played per ISO day */
        public Map<String, Long> daily = new LinkedHashMap<>();
        /** ms played per place, keyed "world:<id>" or "server:<ip>" */
        public Map<String, Long> places = new LinkedHashMap<>();
        /** display names for {@link #places} */
        public Map<String, String> placeNames = new HashMap<>();
        public long longestSession;
        public int sessions;
        public long totalMs;
    }

    private static @Nullable Data data;
    private static long lastTick, sessionMs, lastFlush, lastCapture;
    private static boolean inSession, dirty;
    private static int pausedTicks;
    private static String placeKey = "";

    private LobbyState() {}

    public static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("duskclient/lobby");
    }

    public static synchronized Data data() {
        if (data == null) {
            data = load();
            Runtime.getRuntime().addShutdownHook(new Thread(LobbyState::save, "duskclient-lobby-save"));
        }
        return data;
    }

    private static Data load() {
        Path f = dir().resolve("state.json");
        try {
            if (Files.isRegularFile(f)) {
                Data d = GSON.fromJson(Files.readString(f), Data.class);
                if (d != null) {
                    if (d.daily == null) d.daily = new LinkedHashMap<>();
                    if (d.places == null) d.places = new LinkedHashMap<>();
                    if (d.placeNames == null) d.placeNames = new HashMap<>();
                    return d;
                }
            }
        } catch (Exception e) {
            LOG.warn("Couldn't read lobby state", e);
        }
        return new Data();
    }

    public static synchronized void save() {
        if (data == null) return;
        try {
            Files.createDirectories(dir());
            Path f = dir().resolve("state.json"), tmp = dir().resolve("state.json.tmp");
            Files.writeString(tmp, GSON.toJson(data));
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
        } catch (Exception e) {
            LOG.warn("Couldn't save lobby state", e);
        }
    }

    /** ms played on a day, or 0 */
    public static long playedOn(LocalDate day) {
        Long v = data().daily.get(day.toString());
        return v == null ? 0 : v;
    }

    /** this session so far, 0 outside a world */
    public static long sessionMs() {
        return inSession ? sessionMs : 0;
    }

    public static boolean hasLastPlace() {
        Data d = data();
        return !d.kind.isEmpty() && !d.id.isEmpty();
    }

    /** Called at the end of every client tick. */
    public static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        boolean playing = mc.level != null && mc.player != null;
        if (!playing) {
            if (inSession) endSession(now);
            pausedTicks = 0;
            lastTick = now;
            return;
        }
        Data d = data();
        if (!inSession) startSession(mc, d, now);

        long step = Math.max(0, Math.min(MAX_STEP_MS, now - lastTick));
        lastTick = now;
        // paused singleplayer doesn't count as play time
        boolean frozen = mc.isPaused();
        if (!frozen && step > 0) {
            sessionMs += step;
            d.totalMs += step;
            d.daily.merge(LocalDate.now().toString(), step, Long::sum);
            if (!placeKey.isEmpty()) d.places.merge(placeKey, step, Long::sum);
            d.longestSession = Math.max(d.longestSession, sessionMs);
            dirty = true;
        }
        d.lastPlayed = now;
        String scene = sceneOf(mc);
        if (!scene.equals(d.scene)) {
            d.scene = scene;
            dirty = true;
        }
        if (dirty && now - lastFlush > FLUSH_EVERY_MS) {
            lastFlush = now;
            save();
        }

        if (Compat.currentScreen(mc) instanceof PauseScreen) pausedTicks++;
        else pausedTicks = 0;
        DuskConfig cfg = DuskConfig.get();
        if (pausedTicks == PAUSE_TICKS && cfg.lobby && cfg.lobbyCapture && "world".equals(cfg.lobbyBackdrop)
                // Dusk+'s lobby has its own backdrop; capturing for one nothing will ever show
                && !dev.dusk.client.gui.DuskLobbyScreen.yieldsToDuskPlus()
                && LobbyCompat.backdropSupported() && now - lastCapture > CAPTURE_EVERY_MS) {
            lastCapture = now;
            capture(mc);
        }
    }

    /** Takes the 360° now; the six faces are written synchronously on this thread, one scene render each. */
    public static void capture(Minecraft mc) {
        try {
            Files.createDirectories(dir().resolve("screenshots"));
            LobbyCompat.capture(mc, dir());
        } catch (Throwable t) {
            LOG.warn("Lobby capture failed", t);
        }
    }

    private static void startSession(Minecraft mc, Data d, long now) {
        inSession = true;
        sessionMs = 0;
        lastTick = now;
        lastFlush = now;
        pausedTicks = 0;
        // the first capture of a session waits for a pause like the rest
        lastCapture = 0;
        IntegratedServer server = mc.getSingleplayerServer();
        ServerData remote = mc.getCurrentServer();
        placeKey = "";
        try {
            if (server != null) {
                Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
                String folder = root.getFileName() != null ? root.getFileName().toString() : "";
                if (folder.isEmpty() || ".".equals(folder)) folder = root.getParent().getFileName().toString();
                d.kind = "world";
                d.id = folder;
                d.name = server.getWorldData().getLevelName();
                placeKey = "world:" + folder;
            } else if (remote != null && remote.ip != null && !remote.ip.isBlank()) {
                d.kind = "server";
                d.id = remote.ip;
                d.name = remote.name == null || remote.name.isBlank() ? remote.ip : remote.name;
                placeKey = "server:" + remote.ip;
            }
        } catch (Throwable t) {
            LOG.warn("Couldn't name the current place", t);
        }
        if (!placeKey.isEmpty()) d.placeNames.put(placeKey, d.name);
        d.sessions++;
        trim(d);
        dirty = true;
        save();
    }

    private static void endSession(long now) {
        inSession = false;
        placeKey = "";
        if (data != null) {
            data.lastPlayed = now;
            save();
        }
    }

    private static String sceneOf(Minecraft mc) {
        if (mc.player != null && mc.player.isUnderWater()) return "underwater";
        if (mc.level == null) return "overworld";
        if (mc.level.dimension() == Level.NETHER) return "nether";
        if (mc.level.dimension() == Level.END) return "end";
        return "overworld";
    }

    private static void trim(Data d) {
        String cutoff = LocalDate.now().minusDays(KEEP_DAYS).toString();
        d.daily.keySet().removeIf(day -> day.compareTo(cutoff) < 0);
        if (d.places.size() > KEEP_PLACES) {
            var keep = d.places.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .limit(KEEP_PLACES).map(Map.Entry::getKey).toList();
            d.places.keySet().retainAll(keep);
            d.placeNames.keySet().retainAll(keep);
        }
    }
}
