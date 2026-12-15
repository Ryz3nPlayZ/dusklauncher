package dev.dusk.client.account;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dusk.client.cosmetics.DuskProvider;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * The Dusk cosmetics service as the signed-in player (what the launcher's
 * dusk.rs does): sign-in by joining a random server id at Mojang's session
 * server, then authenticated calls (friends, messages). Shares
 * the launcher's token cache in its data directory, and publishes the
 * loadout Dusk+ wears.
 * Offline play (no Mojang session) signs in with its name and the
 * launcher's device key instead. Blocking; worker threads only.
 */
public final class DuskAccount {
    private static final String MOJANG_JOIN = "https://sessionserver.mojang.com/session/minecraft/join";

    private DuskAccount() {}

    /** The launcher's data directory (parent of {@code -Ddusk.loadout}), or null outside the launcher. */
    @Nullable
    public static Path dataDir() {
        String p = System.getProperty("dusk.loadout");
        if (p == null || p.isBlank()) return null;
        Path parent = Path.of(p).toAbsolutePath().getParent();
        return parent;
    }

    /** Whether this game can sign in to Dusk: a Microsoft session, or offline play from the launcher. */
    public static boolean canSignIn() {
        return !offline() || dataDir() != null;
    }

    /** An authenticated JSON call to the Dusk service (friends, messages, outfits...). */
    public static JsonElement api(String method, String path, @Nullable JsonElement body) throws IOException {
        return call(method, path, body);
    }

    /** Publish {@code loadout} (absent slots are unequipped) and keep the launcher's copy in step. */
    public static java.util.Map<String, JsonElement> publish(java.util.Map<String, JsonElement> loadout) throws IOException {
        JsonObject body = new JsonObject();
        loadout.forEach(body::add);
        JsonElement saved = call("PUT", "/v1/me/loadout", body);
        java.util.Map<String, JsonElement> out = new java.util.LinkedHashMap<>();
        if (saved != null && saved.isJsonObject()) saved.getAsJsonObject().entrySet().forEach(e -> out.put(e.getKey(), e.getValue()));
        Path dir = dataDir();
        if (dir != null && saved != null) {
            try {
                Files.write(dir.resolve("cosmetics.json"), saved.toString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                // the launcher refetches from the service anyway
            }
        }
        return out;
    }

    /**
     * The session token, for connections that send it themselves (the voice
     * socket). {@code fresh} signs in again, for after the service refused it.
     */
    public static String bearer(boolean fresh) throws IOException {
        return fresh ? signIn() : token();
    }

    // ---- auth -----------------------------------------------------------------

    /** The session token this game last used, so polling doesn't re-join Mojang every call. */
    @Nullable
    private static volatile String cached;

    /** Another account signed in: drop the old one's token. */
    public static void forget() {
        cached = null;
    }

    private static JsonElement call(String method, String path, @Nullable JsonElement body) throws IOException {
        String token = token();
        for (int attempt = 0; ; attempt++) {
            Http.Response r = Http.json(method, DuskProvider.apiBase() + path, token, body);
            if (r.code() == 401 && attempt == 0) {
                token = signIn();
                continue;
            }
            if (!r.ok()) throw new IOException(r.error("Dusk service"));
            return r.json();
        }
    }

    private static String token() throws IOException {
        String t = cached;
        return t != null ? t : fileToken();
    }

    private static String fileToken() throws IOException {
        Path dir = dataDir();
        if (dir != null) {
            try {
                JsonObject t = new JsonParser().parse(Files.readString(dir.resolve("dusk-session.json"))).getAsJsonObject();
                String self = undashed(Minecraft.getInstance().getSession().getUuid());
                if (self.equals(undashed(t.get("uuid").getAsString()))) return cached = t.get("token").getAsString();
            } catch (Exception ignored) {
                // none cached, or another account's
            }
        }
        return signIn();
    }

    /** Playing without a Microsoft account (a cracked/offline launch). */
    public static boolean offline() {
        String access = Minecraft.getInstance().getSession().getAccessToken();
        return access == null || access.length() < 20;
    }

    // one at a time: Mojang keeps only the last joined server id, so overlapping sign-ins fail each other
    private static synchronized String signIn() throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (offline()) return signInOffline(mc);
        String access = mc.getSession().getAccessToken();
        byte[] raw = new byte[20];
        new SecureRandom().nextBytes(raw);
        String serverId = HexFormat.of().formatHex(raw);
        JsonObject join = new JsonObject();
        join.addProperty("accessToken", access);
        join.addProperty("selectedProfile", undashed(mc.getSession().getUuid()));
        join.addProperty("serverId", serverId);
        Http.Response j = Http.json("POST", MOJANG_JOIN, null, join);
        if (!j.ok()) throw new IOException("Mojang rejected the session (HTTP " + j.code() + ")");
        JsonObject auth = new JsonObject();
        auth.addProperty("username", mc.getSession().getUsername());
        auth.addProperty("serverId", serverId);
        Http.Response r = Http.json("POST", DuskProvider.apiBase() + "/v1/auth/minecraft", null, auth);
        if (!r.ok()) throw new IOException(r.error("Dusk service"));
        JsonObject t = obj(r.json());
        Path dir = dataDir();
        if (dir != null) {
            try {
                Files.write(dir.resolve("dusk-session.json"), t.toString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
            }
        }
        return cached = t.get("token").getAsString();
    }

    /** Offline play: the name, held on Dusk by the key the launcher keeps for this device. */
    private static String signInOffline(Minecraft mc) throws IOException {
        Path dir = dataDir();
        if (dir == null) throw new IOException("Not signed in with a Microsoft account");
        Path keyFile = dir.resolve("dusk-device.key");
        String key;
        try {
            key = Files.readString(keyFile).trim();
        } catch (IOException e) {
            key = "";
        }
        if (key.length() < 32 || !key.chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            key = HexFormat.of().formatHex(raw);
            Files.writeString(keyFile, key);
        }
        JsonObject auth = new JsonObject();
        auth.addProperty("username", mc.getSession().getUsername());
        auth.addProperty("key", key);
        Http.Response r = Http.json("POST", DuskProvider.apiBase() + "/v1/auth/offline", null, auth);
        if (!r.ok()) throw new IOException(r.error("Dusk service"));
        JsonObject t = obj(r.json());
        try {
            Files.write(dir.resolve("dusk-session.json"), t.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
        return cached = t.get("token").getAsString();
    }

    private static String undashed(String uuid) {
        return uuid.replace("-", "");
    }

    private static JsonObject obj(JsonElement e) throws IOException {
        if (e == null || !e.isJsonObject()) throw new IOException("bad response from Dusk service");
        return e.getAsJsonObject();
    }
}
