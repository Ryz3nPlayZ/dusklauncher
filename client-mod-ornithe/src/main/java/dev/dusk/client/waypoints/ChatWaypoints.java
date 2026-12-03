package dev.dusk.client.waypoints;

import dev.dusk.client.modules.misc.Waypoints;
import dev.dusk.client.waypoints.WaypointStore.Waypoint;

import java.util.ArrayList;
import java.util.List;

/**
 * Short-lived waypoints from chat (coords someone sent, a Farm Hunt taunt),
 * drawn with the saved ones but never written to the waypoint file. From
 * HyChatter's coords and taunt waypoints (GPL-3.0, TomekoYT).
 */
public final class ChatWaypoints {
    private ChatWaypoints() {}

    private record Temp(Waypoint point, long until) {}

    private static final List<Temp> temps = new ArrayList<>();

    public static void add(String name, int x, int y, int z, int color, int seconds) {
        // same name replaces, so repeated coords from one player don't stack
        temps.removeIf(t -> t.point().name.equals(name));
        if (temps.size() >= 16) temps.remove(0);
        temps.add(new Temp(new Waypoint(name, x, y, z, Waypoints.dimension(), color),
                System.currentTimeMillis() + seconds * 1000L));
    }

    /** {@code saved} plus the live temporary waypoints; {@code saved} itself when there are none. */
    public static List<Waypoint> with(List<Waypoint> saved) {
        if (temps.isEmpty()) return saved;
        long now = System.currentTimeMillis();
        temps.removeIf(t -> t.until() < now);
        if (temps.isEmpty()) return saved;
        List<Waypoint> all = new ArrayList<>(saved);
        for (Temp t : temps) all.add(t.point());
        return all;
    }

    public static void clear() {
        temps.clear();
    }
}
