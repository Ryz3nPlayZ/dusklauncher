package dev.dusk.client.gametest;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import dev.dusk.client.DuskClient;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.module.Module;
import dev.dusk.client.modules.misc.BackgroundFps;
import jdk.jfr.Configuration;
import jdk.jfr.FlightRecorder;
import jdk.jfr.Recording;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CI performance probe, off unless {@code -Ddusk.perf.out=<file.json>} is set
 * (gametest.yml's perf mode). It records how long the game took to get to the
 * first test, the heap and loaded classes once a world is up, and the time per
 * frame over a fixed run of ticks with the camera turning, with a JFR profile
 * of that run beside the JSON. Then it ends the JVM so the other tests don't
 * run in a perf pass.
 *
 * Client gametests tick in lockstep (one frame per tick), so the figure is
 * milliseconds per tick-and-frame, not a free-running frame rate. The options
 * Dusk+ changes on its first start (vsync, the frame cap, entity shadows, the
 * idle limit) are set the same way here for every variant, so a run with Dusk+
 * and one without draw the same thing.
 */
public final class PerfGameTest implements FabricClientGameTest {
    private static final Logger LOG = LoggerFactory.getLogger("duskclient/perf");

    @Override
    public void runTest(ClientGameTestContext ctx) {
        String out = System.getProperty("dusk.perf.out");
        if (out == null || out.isBlank()) return;
        Path json = Path.of(out);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("label", System.getProperty("dusk.perf.label", "?"));
        r.put("launch_ms", ManagementFactory.getRuntimeMXBean().getUptime());
        r.put("game_loaded_ms", PerfClock.gameLoadedMs);
        dumpLaunchRecording(sibling(json, "-launch.jfr"), r);
        r.put("mods", FabricLoader.getInstance().getAllMods().size());
        r.put("duskplus", FabricLoader.getInstance().isModLoaded("polyplus"));
        r.put("screen_at_start", ctx.computeOnClient(c -> screenName(c)));
        r.put("classes_at_start", ManagementFactory.getClassLoadingMXBean().getLoadedClassCount());

        int warmup = Integer.getInteger("dusk.perf.warmup", 400);
        int ticks = Integer.getInteger("dusk.perf.ticks", 1200);
        int step = 10;

        ctx.runOnClient(client -> {
            var o = client.options;
            o.menuBackgroundBlurriness().set(0);
            o.renderDistance().set(Integer.getInteger("dusk.perf.rd", 4));
            o.enableVsync().set(false);
            o.entityShadows().set(false);
            o.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            // a fixed cap every set-up reaches, so each renders the same frames
            // and CPU per tick compares like with like (0 = uncapped)
            int fps = Integer.getInteger("dusk.perf.fps", 60);
            o.framerateLimit().set(fps > 0 && accepts(o.framerateLimit(), fps) ? fps : unlimited(o.framerateLimit()));
            BackgroundFps bg = DuskClient.modules().get(BackgroundFps.class);
            if (bg != null) bg.setEnabled(false);
        });
        r.put("frame_limit", ctx.computeOnClient(c -> c.options.framerateLimit().get()));
        r.put("dusk_modules_on", ctx.computeOnClient(c -> {
            List<String> on = new ArrayList<>();
            for (Module m : DuskClient.modules().all()) if (m.enabled()) on.add(m.id());
            return String.join(",", on);
        }));

        // Dusk+ wraps the create-world and connecting screens in its own, and
        // Fabric's world builder needs the vanilla ones: use those for this
        // run (not saved). Play itself is unchanged.
        if (Boolean.TRUE.equals(r.get("duskplus"))) {
            r.put("duskplus_vanilla_world_screens", ctx.computeOnClient(c -> vanillaWorldScreens()));
        }

        long worldStart = System.nanoTime();
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            HarnessCompat.waitForChunksRender(sp);
            r.put("world_ms", (System.nanoTime() - worldStart) / 1_000_000);
            ctx.runOnClient(client -> {
                Screen s = Compat.currentScreen(client);
                if (s != null) {
                    LOG.info("[DuskPerf] closing {} before the run", s.getClass().getName());
                    Compat.setScreen(client, null);
                }
            });
            ctx.waitTicks(warmup);
            r.put("screen_in_world", ctx.computeOnClient(c -> screenName(c)));
            ctx.takeScreenshot("perf-" + r.get("label"));

            settle();
            var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            r.put("heap_after_gc_mb", heap.getUsed() / 1048576.0);
            r.put("metaspace_mb", metaspace() / 1048576.0);
            r.put("classes_in_world", ManagementFactory.getClassLoadingMXBean().getLoadedClassCount());

            long renderThread = ctx.computeOnClient(c -> Thread.currentThread().threadId());
            r.put("render_thread_id", renderThread);
            ThreadMXBean threads = ManagementFactory.getThreadMXBean();
            long alloc0 = allocatedBytes(threads, renderThread);
            long cpu0 = threads.getThreadCpuTime(renderThread);
            long[] gc0 = gc();

            Recording jfr = null;
            try {
                jfr = new Recording(Configuration.getConfiguration("profile"));
                jfr.setName("dusk-perf");
                jfr.setDestination(sibling(json, ".jfr"));
                jfr.start();
            } catch (Exception e) {
                LOG.warn("[DuskPerf] no JFR recording: {}", e.toString());
                jfr = null;
            }

            double[] perTick = new double[ticks / step];
            double fpsSum = 0;
            long runStart = System.nanoTime();
            for (int i = 0; i < perTick.length; i++) {
                ctx.runOnClient(client -> {
                    if (client.player != null) client.player.setYRot(client.player.getYRot() + 15f);
                });
                long t = System.nanoTime();
                ctx.waitTicks(step);
                perTick[i] = (System.nanoTime() - t) / 1e6 / step;
                fpsSum += ctx.computeOnClient(Minecraft::getFps);
            }
            long runNs = System.nanoTime() - runStart;

            if (jfr != null) {
                try {
                    jfr.stop();
                } catch (Exception e) {
                    LOG.warn("[DuskPerf] JFR stop failed: {}", e.toString());
                }
                jfr.close();
            }
            long[] gc1 = gc();
            long alloc1 = allocatedBytes(threads, renderThread);
            long cpu1 = threads.getThreadCpuTime(renderThread);

            double[] sorted = perTick.clone();
            Arrays.sort(sorted);
            r.put("ticks", perTick.length * step);
            r.put("run_s", runNs / 1e9);
            r.put("ms_per_tick_mean", Arrays.stream(perTick).average().orElse(0));
            r.put("ms_per_tick_p50", pct(sorted, 0.50));
            r.put("ms_per_tick_p95", pct(sorted, 0.95));
            double fps = fpsSum / perTick.length;
            double frames = fps * runNs / 1e9;
            r.put("fps_mean", fps);
            r.put("render_cpu_ms_per_tick", cpu0 < 0 || cpu1 < 0 ? -1 : (cpu1 - cpu0) / 1e6 / (perTick.length * step));
            r.put("render_cpu_ms_per_frame", cpu0 < 0 || cpu1 < 0 || frames <= 0 ? -1 : (cpu1 - cpu0) / 1e6 / frames);
            r.put("render_alloc_kb_per_tick", alloc0 < 0 || alloc1 < 0 ? -1 : (alloc1 - alloc0) / 1024.0 / (perTick.length * step));
            r.put("gc_count", gc1[0] - gc0[0]);
            r.put("gc_ms", gc1[1] - gc0[1]);
            r.put("per_tick_ms", perTick);
        }

        try {
            Files.createDirectories(json.toAbsolutePath().getParent());
            Files.writeString(json, new GsonBuilder().setPrettyPrinting().create().toJson(r));
        } catch (IOException e) {
            throw new AssertionError("could not write " + json, e);
        }
        LOG.info("[DuskPerf] {}", new GsonBuilder().create().toJson(r));
        // the result is on disk; skip the rest of the suite and the shutdown
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }

    /** The recording gametest.yml starts with the JVM (-XX:StartFlightRecording, name=launch), up to now. */
    private static void dumpLaunchRecording(Path to, Map<String, Object> r) {
        try {
            for (Recording rec : FlightRecorder.getFlightRecorder().getRecordings()) {
                if (!"launch".equals(rec.getName())) continue;
                rec.dump(to);
                rec.stop();
                rec.close();
                r.put("launch_jfr", to.getFileName().toString());
            }
        } catch (Exception e) {
            LOG.warn("[DuskPerf] launch recording: {}", e.toString());
        }
    }

    /** The value the frame-limit slider stores for Unlimited (260 in vanilla, more with some mods). */
    private static boolean vanillaWorldScreens() {
        try {
            Class<?> config = Class.forName("org.polyfrost.polyplus.client.PolyPlusScreensConfig");
            for (String setter : new String[] {"setCustomWorlds", "setCustomConnecting"}) {
                config.getMethod(setter, boolean.class).invoke(null, false);
            }
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warn("[DuskPerf] could not switch Dusk+ to the vanilla world screens", e);
            return false;
        }
    }

    private static int unlimited(OptionInstance<Integer> option) {
        int low = 260, high = 100_000;
        if (!accepts(option, low)) return option.get();
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (accepts(option, mid)) low = mid;
            else high = mid - 1;
        }
        return low;
    }

    private static boolean accepts(OptionInstance<Integer> option, int v) {
        return option.codec().parse(JsonOps.INSTANCE, new JsonPrimitive(v)).result().isPresent();
    }

    private static String screenName(Minecraft client) {
        Screen s = Compat.currentScreen(client);
        return s == null ? "none" : s.getClass().getName();
    }

    private static void settle() {
        for (int i = 0; i < 3; i++) {
            System.gc();
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static long metaspace() {
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getName().equals("Metaspace")) return pool.getUsage().getUsed();
        }
        return -1;
    }

    private static long[] gc() {
        long n = 0, ms = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) {
            n += Math.max(0, b.getCollectionCount());
            ms += Math.max(0, b.getCollectionTime());
        }
        return new long[] {n, ms};
    }

    /** com.sun.management.ThreadMXBean#getThreadAllocatedBytes, without a compile-time tie to it. */
    private static long allocatedBytes(ThreadMXBean threads, long id) {
        try {
            // through the exported interface: the bean's own class sits in a closed package
            var m = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", long.class);
            return (long) m.invoke(threads, id);
        } catch (Exception e) {
            return -1;
        }
    }

    private static double pct(double[] sorted, double p) {
        if (sorted.length == 0) return 0;
        return sorted[Math.min(sorted.length - 1, (int) Math.floor(p * (sorted.length - 1) + 0.5))];
    }

    private static Path sibling(Path json, String suffix) {
        String name = json.getFileName().toString().replaceFirst("\\.json$", "");
        return json.resolveSibling(name + suffix);
    }
}
