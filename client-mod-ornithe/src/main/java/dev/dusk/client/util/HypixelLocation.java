package dev.dusk.client.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dusk.client.modules.misc.HypixelTweaks;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.c2s.play.CustomPayloadC2SPacket;
import net.minecraft.world.World;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Where you are on Hypixel (server, game type, lobby, mode, map): the Hypixel
 * Mod API's location event, with one hidden /locraw per world as a fallback
 * when the server never sends it. Shared by the HyLobby, HyBedWars, HyBridge
 * and HyInfo ports; HyLobby's HypixelPackets (GPL-3.0, TomekoYT), rewritten.
 */
public final class HypixelLocation {
    private static final String HELLO = "hypixel:hello", REGISTER = "hypixel:register", LOCATION = "hyevent:location";
    private static final int LOCRAW_DELAY = 40;

    private static String serverName, serverType, lobbyName, mode, map;
    private static boolean hello, modApi, locrawSent;
    private static int worldTicks;
    private static World lastWorld;
    private static long hideLocrawUntil;

    private HypixelLocation() {}

    public static boolean onHypixel() { return hello || HypixelTweaks.onHypixel(); }
    public static String server() { return serverName; }
    public static String type() { return serverType; }
    public static String lobby() { return lobbyName; }
    public static String mode() { return mode; }
    public static String map() { return map; }

    public static boolean inLobby() { return onHypixel() && lobbyName != null; }
    public static boolean inGame() { return onHypixel() && serverType != null && lobbyName == null; }
    public static boolean inLimbo() { return onHypixel() && "limbo".equalsIgnoreCase(serverName); }
    public static boolean is(String type) { return onHypixel() && type.equals(serverType); }
    public static boolean inBedwars() { return is("BEDWARS"); }
    public static boolean inSkywars() { return is("SKYWARS"); }
    public static boolean inDuels() { return is("DUELS"); }
    public static boolean inSkyblock() { return is("SKYBLOCK"); }
    public static boolean inBridge() { return inDuels() && mode != null && mode.startsWith("DUELS_BRIDGE_"); }

    /** Every custom payload, on the client thread. */
    public static void onPayload(ClientPlayNetworkHandler net, String channel, PacketByteBuf data) {
        try {
            if (HELLO.equals(channel)) {
                hello = true;
                PacketByteBuf out = new PacketByteBuf(Unpooled.buffer());
                out.writeVarInt(1);
                out.writeVarInt(1);
                out.writeString(LOCATION);
                out.writeVarInt(1);
                net.sendPacket(new CustomPayloadC2SPacket(REGISTER, out));
                return;
            }
            if (!LOCATION.equals(channel)) return;
            // a copy, so vanilla's reader index stays put
            PacketByteBuf in = new PacketByteBuf(data.duplicate());
            if (!in.readBoolean()) return;
            in.readVarInt();
            String server = in.readString(Short.MAX_VALUE);
            set(server, optional(in), optional(in), optional(in), optional(in));
            modApi = true;
        } catch (Throwable ignored) {
            // a malformed or newer packet leaves the last known location
        }
    }

    private static String optional(PacketByteBuf in) {
        return in.readBoolean() ? in.readString(Short.MAX_VALUE) : null;
    }

    /** After joining a server: tell Hypixel we listen on the Mod API channels. */
    public static void onLogin(ClientPlayNetworkHandler net) {
        try {
            if (!HypixelTweaks.onHypixel()) return;
            byte[] channels = (HELLO + "\0" + REGISTER + "\0" + LOCATION).getBytes(StandardCharsets.UTF_8);
            net.sendPacket(new CustomPayloadC2SPacket("REGISTER", new PacketByteBuf(Unpooled.wrappedBuffer(channels))));
        } catch (Throwable ignored) {
        }
    }

    private static void set(String server, String type, String lobby, String m, String mp) {
        serverName = server;
        // "Bed Wars", "BEDWARS" and "BUILD_BATTLE" all become one spelling
        serverType = type == null ? null : type.toUpperCase(Locale.ROOT).replace(" ", "").replace("_", "");
        lobbyName = blank(lobby) ? null : lobby;
        mode = blank(m) ? null : m;
        map = blank(mp) ? null : mp;
        // some /locraw lobby replies carry mode "lobby" and no lobby name
        if ("LOBBY".equalsIgnoreCase(mode) && lobbyName == null) lobbyName = server;
    }

    private static boolean blank(String s) { return s == null || s.trim().isEmpty(); }

    public static void tick(Minecraft mc) {
        World w = mc.world;
        if (w == null) {
            if (lastWorld != null) {
                set(null, null, null, null, null);
                hello = modApi = false;
            }
            lastWorld = null;
            return;
        }
        if (w != lastWorld) {
            lastWorld = w;
            worldTicks = 0;
            locrawSent = false;
            if (!modApi) set(null, null, null, null, null);
        }
        if (modApi || locrawSent || mc.player == null || !HypixelTweaks.onHypixel()) return;
        if (++worldTicks < LOCRAW_DELAY) return;
        locrawSent = true;
        hideLocrawUntil = System.currentTimeMillis() + 5000;
        mc.player.sendChat("/locraw");
    }

    /** Incoming chat as plain text: reads the /locraw reply, and hides it when we asked. */
    public static boolean allows(String plain) {
        if (plain == null || !plain.startsWith("{") || !plain.contains("\"server\"")) return true;
        try {
            JsonElement parsed = new JsonParser().parse(plain);
            if (!parsed.isJsonObject()) return true;
            JsonObject o = parsed.getAsJsonObject();
            if (!modApi) set(str(o, "server"), str(o, "gametype"), str(o, "lobbyname"), str(o, "mode"), str(o, "map"));
        } catch (Throwable ignored) {
            return true;
        }
        return System.currentTimeMillis() > hideLocrawUntil;
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }
}
