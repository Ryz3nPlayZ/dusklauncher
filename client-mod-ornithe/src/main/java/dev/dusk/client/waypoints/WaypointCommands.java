package dev.dusk.client.waypoints;

import dev.dusk.client.modules.misc.Waypoints;
import dev.dusk.client.waypoints.WaypointStore.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * /waypoint (alias /wp), the chat side of the waypoint list: add (here or
 * at coordinates), remove, rename, move, show, hide, list, copy and import.
 * Names with spaces go in quotes. 1.8.9 has no client command API, so
 * WaypointChatMixin hands the typed line here before it reaches the server.
 */
public final class WaypointCommands {
    private WaypointCommands() {}

    private static final String GOLD = "§6", GREY = "§7", RED = "§c", WHITE = "§f";
    private static final String USAGE = "/waypoint [list | add [name [x y z]] | remove <name> | rename <name> <newName>"
            + " | move <name> [x y z] | show <name> | hide <name> | copy <name> | import <world>]";

    /** True when {@code message} is a /waypoint or /wp line, which is then handled here and not sent. */
    public static boolean handle(String message) {
        if (message == null || !message.startsWith("/")) return false;
        List<String> args = tokens(message.substring(1));
        if (args.isEmpty()) return false;
        String root = args.remove(0).toLowerCase();
        if (!root.equals("waypoint") && !root.equals("wp")) return false;
        run(args);
        return true;
    }

    private static void run(List<String> a) {
        String sub = a.isEmpty() ? "list" : a.get(0).toLowerCase();
        int n = a.size();
        if (sub.equals("list") && n <= 1) {
            list();
        } else if (sub.equals("add") && (n <= 2 || n == 5)) {
            add(n >= 2 ? a.get(1) : null, n == 5 ? xyz(a, 2) : null, n == 5);
        } else if (sub.equals("remove") && n == 2) {
            remove(a.get(1));
        } else if (sub.equals("rename") && n == 3) {
            rename(a.get(1), a.get(2));
        } else if (sub.equals("move") && (n == 2 || n == 5)) {
            move(a.get(1), n == 5 ? xyz(a, 2) : null, n == 5);
        } else if ((sub.equals("show") || sub.equals("hide")) && n == 2) {
            visible(a.get(1), sub.equals("show"));
        } else if (sub.equals("copy") && n == 2) {
            copy(a.get(1));
        } else if (sub.equals("import") && n == 2) {
            importWorld(a.get(1));
        } else {
            fail("Usage: " + USAGE);
        }
    }

    /* ── commands ── */

    private static void list() {
        List<Waypoint> list = WaypointStore.current();
        if (list.isEmpty()) {
            fail("No waypoints in this world. /waypoint add <name> makes one where you stand.");
            return;
        }
        say(GOLD + "Waypoints (" + list.size() + "):");
        LocalClientPlayerEntity player = Minecraft.getInstance().player;
        Waypoints m = Waypoints.active();
        for (Waypoint w : list) {
            String dist = "";
            if (player != null && m != null) {
                double[] pos = m.positionIn(w, Waypoints.dimension());
                if (pos != null) dist = "  " + Waypoints.formatDistance(Math.sqrt(player.squaredDistanceTo(pos[0] + 0.5, pos[1], pos[2] + 0.5)));
            }
            say(nearest(w.color) + " ■ " + (w.visible ? WHITE : GREY) + w.name
                    + GREY + "  " + w.x + " " + w.y + " " + w.z + "  " + w.dim + dist + (w.visible ? "" : "  (hidden)"));
        }
    }

    private static void add(String name, int[] at, boolean wantedAt) {
        LocalClientPlayerEntity player = Minecraft.getInstance().player;
        if (player == null || WaypointStore.worldKey() == null) {
            fail("Join a world first.");
            return;
        }
        if (wantedAt && at == null) return;
        if (name != null && WaypointStore.find(name) != null) {
            fail("There is already a waypoint called \"" + name + "\".");
            return;
        }
        Waypoint w = Waypoints.add(player, name);
        if (at != null) {
            w.x = at[0];
            w.y = at[1];
            w.z = at[2];
            WaypointStore.save();
        }
        ok("Added \"" + w.name + "\" at " + w.x + " " + w.y + " " + w.z + ".");
    }

    private static void remove(String name) {
        Waypoint w = named(name);
        if (w == null) return;
        WaypointStore.current().remove(w);
        WaypointStore.save();
        ok("Removed \"" + w.name + "\".");
    }

    private static void rename(String name, String newName) {
        Waypoint w = named(name);
        if (w == null) return;
        String next = newName.trim();
        if (next.isEmpty()) {
            fail("The new name is empty.");
            return;
        }
        Waypoint clash = WaypointStore.find(next);
        if (clash != null && clash != w) {
            fail("There is already a waypoint called \"" + next + "\".");
            return;
        }
        String old = w.name;
        w.name = next;
        WaypointStore.save();
        ok("Renamed \"" + old + "\" to \"" + next + "\".");
    }

    private static void move(String name, int[] at, boolean wantedAt) {
        if (wantedAt && at == null) return;
        Waypoint w = named(name);
        if (w == null) return;
        LocalClientPlayerEntity player = Minecraft.getInstance().player;
        if (at == null) {
            if (player == null) {
                fail("Join a world first.");
                return;
            }
            at = new int[] {MathHelper.floor(player.x), MathHelper.floor(player.y), MathHelper.floor(player.z)};
        }
        w.x = at[0];
        w.y = at[1];
        w.z = at[2];
        w.dim = Waypoints.dimension();
        WaypointStore.save();
        ok("Moved \"" + w.name + "\" to " + w.x + " " + w.y + " " + w.z + ".");
    }

    private static void visible(String name, boolean on) {
        Waypoint w = named(name);
        if (w == null) return;
        w.visible = on;
        WaypointStore.save();
        ok((on ? "Showing" : "Hiding") + " \"" + w.name + "\".");
    }

    private static void copy(String name) {
        Waypoint w = named(name);
        if (w == null) return;
        Screen.setClipboard(w.x + " " + w.y + " " + w.z);
        ok("Copied \"" + w.name + "\"'s coordinates.");
    }

    private static void importWorld(String key) {
        if (!WaypointStore.otherWorlds().containsKey(key)) {
            fail("No other world called \"" + key + "\" has waypoints.");
            return;
        }
        int n = WaypointStore.importFrom(key);
        ok("Imported " + n + " waypoint" + (n == 1 ? "" : "s") + " from " + WaypointStore.describe(key) + ".");
    }

    /* ── helpers ── */

    private static Waypoint named(String name) {
        Waypoint w = WaypointStore.find(name);
        if (w == null) fail("No waypoint called \"" + name + "\".");
        return w;
    }

    private static int[] xyz(List<String> a, int from) {
        try {
            return new int[] {Integer.parseInt(a.get(from)), Integer.parseInt(a.get(from + 1)), Integer.parseInt(a.get(from + 2))};
        } catch (NumberFormatException e) {
            fail("Coordinates must be whole numbers.");
            return null;
        }
    }

    /** Splits on spaces, keeping "quoted names" (with \" and \\ escapes) whole. */
    private static List<String> tokens(String line) {
        List<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false, any = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted && ch == '\\' && i + 1 < line.length()) {
                cur.append(line.charAt(++i));
            } else if (ch == '"') {
                quoted = !quoted;
                any = true;
            } else if (ch == ' ' && !quoted) {
                if (any || cur.length() > 0) out.add(cur.toString());
                cur.setLength(0);
                any = false;
            } else {
                cur.append(ch);
            }
        }
        if (any || cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /** The chat colour code closest to {@code rgb}, for the list's colour squares. */
    private static String nearest(int rgb) {
        int[] palette = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
                0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
        int best = 15;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < 16; i++) {
            int dr = (rgb >> 16 & 0xFF) - (palette[i] >> 16 & 0xFF);
            int dg = (rgb >> 8 & 0xFF) - (palette[i] >> 8 & 0xFF);
            int db = (rgb & 0xFF) - (palette[i] & 0xFF);
            long d = (long) dr * dr + (long) dg * dg + (long) db * db;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return "§" + "0123456789abcdef".charAt(best);
    }

    private static void ok(String msg) {
        say(GOLD + msg);
    }

    private static void fail(String msg) {
        say(RED + msg);
    }

    private static void say(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null) return;
        Text text = new LiteralText(msg);
        mc.gui.getChat().addMessage(text);
    }
}
