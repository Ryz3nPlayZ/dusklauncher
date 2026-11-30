package dev.dusk.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Flex-HUD's PingUtils: a ping request to the server every second, averaged
 * over the last answers. The pongs come in through PingMixin. Servers that
 * never answer play-phase pings (vanilla before 1.21.2 has no handler, and
 * some networks drop them) get the latency the server reports in the tab list
 * instead — the same number vanilla shows, just without the dead air.
 */
public final class PingTracker {
    private static final int MAX = 10;
    /** No pong for this long → the probe is presumed dead; retry slowly, show the tab value. */
    private static final long PONG_STALE_MS = 5000;
    private static final Deque<Long> pings = new ArrayDeque<>();
    private static long sum;
    private static long lastSent;
    private static volatile long lastPongAt;

    private PingTracker() {}

    /** Called every client tick while the Ping element is on. */
    public static void tick(Minecraft mc) {
        var conn = mc.getConnection();
        if (conn == null) return;
        long now = System.currentTimeMillis();
        long interval = probeAlive(now) ? 1000 : 5000;
        if (now - lastSent < interval) return;
        lastSent = now;
        conn.send(new ServerboundPingRequestPacket(now));
    }

    /** Called from the network thread by PingMixin. */
    public static void onPong(long sentAt) {
        long ping = System.currentTimeMillis() - sentAt;
        if (ping < 0 || ping > 60_000) return; // torn or bogus payload, not a measurement
        synchronized (PingTracker.class) {
            pings.addLast(ping);
            sum += ping;
            if (pings.size() > MAX) sum -= pings.removeFirst();
        }
        lastPongAt = System.currentTimeMillis();
    }

    /** The local player's latency: our measurement when fresh, the given value otherwise. */
    public static int ownLatency(int serverReported) {
        // one lock for freshness and the average: reset() runs on the netty thread and can
        // clear the deque between two separate checks, which would divide by zero
        synchronized (PingTracker.class) {
            if (pings.isEmpty() || System.currentTimeMillis() - lastPongAt >= PONG_STALE_MS) {
                return serverReported;
            }
            return (int) (sum / pings.size());
        }
    }

    /** The Ping HUD value: measured when the probe answers, else what the server reports. */
    public static int ping(Minecraft mc) {
        var conn = mc.getConnection();
        var player = mc.player;
        var info = conn == null || player == null ? null : conn.getPlayerInfo(player.getUUID());
        return ownLatency(info == null ? 0 : Math.max(0, info.getLatency()));
    }

    private static boolean probeAlive(long now) {
        long lastPong = lastPongAt;
        synchronized (PingTracker.class) {
            return !pings.isEmpty() && now - lastPong < PONG_STALE_MS;
        }
    }

    public static void reset() {
        synchronized (PingTracker.class) {
            pings.clear();
            sum = 0;
        }
        lastSent = 0;
        lastPongAt = 0;
    }
}
