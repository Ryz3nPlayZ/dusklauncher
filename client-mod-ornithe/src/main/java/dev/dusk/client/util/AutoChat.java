package dev.dusk.client.util;

import dev.dusk.client.modules.misc.HypixelTweaks;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * The one queue every automatic Hypixel chat line goes through (Auto GG, Auto
 * WB, Tipper...): sent only while on Hypixel, never more than one every few
 * seconds, and a burst past a handful of lines is dropped rather than queued.
 * Driven by the tick of whichever Hypixel module is on.
 */
public final class AutoChat {
    private AutoChat() {}

    private static final long GAP_MS = 3_500, STALE_MS = 30_000;
    private static final int MAX_QUEUED = 4;

    private record Line(String text, long due) {}

    private static final List<Line> queue = new ArrayList<>();
    private static long lastSent;

    /** Sends {@code line} (a chat line or /command) after {@code delayMs}, if the queue has room. */
    public static void send(String line, long delayMs) {
        if (line == null || line.isBlank() || queue.size() >= MAX_QUEUED || !HypixelTweaks.onHypixel()) return;
        queue.add(new Line(line.trim(), System.currentTimeMillis() + Math.max(0, delayMs)));
    }

    public static void tick() {
        if (queue.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !HypixelTweaks.onHypixel()) {
            queue.clear();
            return;
        }
        long now = System.currentTimeMillis();
        queue.removeIf(l -> now - l.due() > STALE_MS);
        if (now - lastSent < GAP_MS) return;
        Line next = null;
        for (Line l : queue) if (l.due() <= now && (next == null || l.due() < next.due())) next = l;
        if (next == null) return;
        queue.remove(next);
        lastSent = now;
        // 1.8.9 sends commands as chat, leading "/" and all
        mc.player.sendChat(next.text());
    }
}
