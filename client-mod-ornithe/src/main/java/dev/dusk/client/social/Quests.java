package dev.dusk.client.social;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.dusk.client.account.DuskAccount;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.ServerListEntry;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Dusk's quests on 1.8.9, the subset of the modern Social client the Quests
 * page needs: the boards, claiming, and the play tick a minute that earns
 * quest time (the service credits the real time between ticks, capped).
 * Rows come out in the shape DuskApi hands to Dusk+.
 */
public final class Quests {
    private static final long PLAY_S = 60, IDLE_MS = 5 * 60_000L;
    private static final ScheduledExecutorService POLL = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "duskclient-quests");
        t.setDaemon(true);
        return t;
    });

    // written on the client thread, read on POLL
    private static volatile boolean inWorld;
    private static volatile String server;
    private static volatile long lastInput;
    private static float lastYaw, lastPitch;
    private static double lastX, lastZ;

    private Quests() {}

    public static void start() {
        POLL.scheduleWithFixedDelay(Quests::play, PLAY_S, PLAY_S, TimeUnit.SECONDS);
    }

    /** Client tick: whether you're in a world, on which server, and when you last moved or looked around. */
    public static void tick(Minecraft mc) {
        inWorld = mc.world != null && mc.player != null;
        ServerListEntry entry = mc.getCurrentServerEntry();
        server = entry == null ? null : entry.ip;
        if (mc.player == null) return;
        var p = mc.player;
        if (p.yaw != lastYaw || p.pitch != lastPitch || p.x != lastX || p.z != lastZ) {
            lastYaw = p.yaw;
            lastPitch = p.pitch;
            lastX = p.x;
            lastZ = p.z;
            lastInput = System.currentTimeMillis();
        }
    }

    private static void play() {
        if (!inWorld || !DuskAccount.canSignIn()) return;
        try {
            JsonObject b = new JsonObject();
            b.addProperty("active", System.currentTimeMillis() - lastInput < IDLE_MS);
            if (server != null) b.addProperty("server", server);
            DuskAccount.api("POST", "/v1/me/play", b);
        } catch (Exception ignored) {
            // the next tick tries again; the service only credits time between ticks it saw
        }
    }

    /** The boards as DuskApi.quests describes them. */
    public static Object[] boards() throws IOException {
        return boards(DuskAccount.api("GET", "/v1/me/quests", null).getAsJsonObject());
    }

    /** Claims a quest, "streak" or "all": {coins paid, boards}. */
    public static Object[] claim(String id) throws IOException {
        JsonObject b = new JsonObject();
        b.addProperty("id", id);
        JsonObject o = DuskAccount.api("POST", "/v1/me/quests/claim", b).getAsJsonObject();
        return new Object[]{num(o, "paid"), boards(o.getAsJsonObject("quests"))};
    }

    private static Object[] boards(JsonObject o) {
        JsonObject s = o.getAsJsonObject("streak");
        JsonArray c = arr(s.get("cycle"));
        long[] cycle = new long[c.size()];
        for (int i = 0; i < cycle.length; i++) cycle[i] = c.get(i).getAsLong();
        Object[] streak = {num(s, "days"), num(s, "todayMinutes"), num(s, "needMinutes"), num(s, "coins"),
                bool(s, "done"), bool(s, "claimed"), cycle, (int) num(s, "cycleDay")};
        return new Object[]{num(o, "coins"), (int) num(o, "claimable"), num(o, "dailyReset"), num(o, "weeklyReset"), streak,
                rows(o.get("daily")), rows(o.get("weekly")), rows(o.get("achievements"))};
    }

    private static List<Object[]> rows(JsonElement e) {
        List<Object[]> out = new ArrayList<>();
        for (JsonElement x : arr(e)) {
            JsonObject q = x.getAsJsonObject();
            long progress = num(q, "progress"), goal = num(q, "goal");
            String unit = str(q, "unit");
            String count = amount(Math.min(progress, goal), unit) + " / " + amount(goal, unit);
            double done = goal <= 0 ? 1.0 : Math.min(1.0, progress / (double) goal);
            out.add(new Object[]{str(q, "id"), str(q, "title"), count, done, num(q, "coins"), bool(q, "done"), bool(q, "claimed")});
        }
        return out;
    }

    static String amount(long n, String unit) {
        if (!unit.equals("min")) return Long.toString(n);
        if (n < 60) return n + "m";
        return n % 60 == 0 ? n / 60 + "h" : n / 60 + "h " + n % 60 + "m";
    }

    private static JsonArray arr(JsonElement e) {
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    private static long num(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsLong() : 0;
    }

    private static boolean bool(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() && e.getAsBoolean();
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }
}
