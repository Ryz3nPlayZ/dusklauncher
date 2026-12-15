package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.util.GlFence;
import net.minecraft.client.Minecraft;

/**
 * Shortens the time between moving the mouse and that turn being drawn, on a
 * Mac. What adds up is frames queueing behind the GPU and motion that arrives
 * after the game's last event poll. So just before the frame reads the mouse,
 * this waits for the previous frame to finish on the GPU. The wait falls after
 * the tick, so ticking still overlaps the GPU, and it only runs while you're
 * steering the camera.
 *
 * <p>The frame-end sync with a wait at the next frame is the idea of Sodium's
 * CPU Render-Ahead Limit (LGPL; written from how it behaves, not its code).
 * On this old GL the fence needs GL 3.2 or ARB_sync, which the macOS 2.1
 * context may not have — without it the module simply does nothing.
 */
public class LowInputLag extends Module {
    /** A frame slower than this isn't worth holding the next one for. */
    private static final long MAX_WAIT_NANOS = 50_000_000L;

    private static LowInputLag instance;
    /** The previous frame's GL fence (see GlFence), null for none. Main thread only. */
    private static Object sync;

    public LowInputLag() {
        super("lowinputlag", "Low Input Lag", Category.MISC,
                "Makes the mouse feel more direct: frames stop queueing behind the GPU. Can lower FPS a little "
                        + "when the GPU is at its limit.");
        instance = this;
        // Off unless the player turns it on: waiting on the GPU every frame
        // stops the CPU and GPU from working on frames at the same time,
        // which costs a lot of FPS, and Argentum already limits how far the
        // CPU runs ahead (its CPU render-ahead limit).
    }

    /** Marks states saved since it turned off by default. */
    private static final int DEFAULTS = 2;

    @Override
    public java.util.Map<String, Object> saveState() {
        java.util.Map<String, Object> m = super.saveState();
        m.put("defaults", DEFAULTS);
        return m;
    }

    /** A state saved while it was on by default comes back off. */
    @Override
    public void loadState(java.util.Map<?, ?> m) {
        super.loadState(m);
        Object v = m.get("defaults");
        if (!(v instanceof Number) || ((Number) v).intValue() < DEFAULTS) setEnabled(false);
    }

    /** Only on a Mac for now, where the measuring was done. */
    public static boolean available() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    private static boolean steering() {
        LowInputLag m = instance;
        Minecraft mc = Minecraft.getInstance();
        return m != null && m.enabled() && mc.world != null && mc.focused;
    }

    /** Right before the frame turns the camera with the accumulated mouse motion. */
    public static void beforeMouseRead() {
        if (sync == null) return;
        Object s = sync;
        sync = null;
        try {
            if (steering()) {
                long before = System.nanoTime();
                GlFence.clientWait(s, GlFence.FLUSH_COMMANDS_BIT, MAX_WAIT_NANOS);
                dev.dusk.client.util.PerfLog.gpuWait(System.nanoTime() - before);
                dev.dusk.client.perf.Perf.gpuWait(System.nanoTime() - before);
            }
        } finally {
            GlFence.delete(s);
        }
    }

    /** The end of each frame: everything it drew is now behind this sync. */
    public static void frameEnd() {
        if (sync == null && steering() && GlFence.supported()) sync = GlFence.fence();
    }
}
