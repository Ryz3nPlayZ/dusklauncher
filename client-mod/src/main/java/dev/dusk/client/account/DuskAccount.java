package dev.dusk.client.account;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dusk.client.config.DuskConfig;
import dev.dusk.client.cosmetics.CosmeticsManager;
import dev.dusk.client.cosmetics.DuskProvider;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The Dusk cosmetics service as the signed-in player (what the launcher's
 * dusk.rs does): sign-in by joining a random server id at Mojang's session
 * server, reading what the account owns and publishing the loadout. Shares
 * the launcher's token cache and loadout file in its data directory.
 * Offline play (no Mojang session) signs in with its name and the
 * launcher's device key instead. Blocking; worker threads only.
 */
public final class DuskAccount {
    private static final String MOJANG_JOIN = "https://sessionserver.mojang.com/session/minecraft/join";

    /** {@code GET /v1/me}: owned registry ids and the published loadout. */
    public record Me(Set<Integer> owned, Map<String, JsonElement> loadout) {}

    private DuskAccount() {}

    /** The launcher's data directory (parent of {@code -Ddusk.loadout}), or null outside the launcher. */
    @Nullable
    public static Path dataDir() {
        String p = System.getProperty("dusk.loadout");
        if (p == null || p.isBlank()) return null;
        Path parent = Path.of(p).toAbsolutePath().getParent();
        return parent;
    }

    public static Me me() throws IOException {
        JsonObject o = obj(call("GET", "/v1/me", null));
        Set<Integer> owned = new LinkedHashSet<>();
        if (o.has("owned") && o.get("owned").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("owned")) if (e.isJsonPrimitive()) owned.add(e.getAsInt());
        }
        return new Me(owned, map(o.get("loadout")));
    }

    /** What the account owns when the service cannot be reached: the launcher's cache. */
    public static Set<Integer> cachedOwned() {
        Set<Integer> owned = new LinkedHashSet<>();
        Path dir = dataDir();
        if (dir == null) return owned;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(dir.resolve("inventory.json"))).getAsJsonObject();
            for (JsonElement e : o.getAsJsonArray("owned")) owned.add(e.getAsInt());
        } catch (Exception ignored) {
        }
        return owned;
    }

    /**
     * Publish {@code loadout} (absent slots are unequipped), then wear what
     * the service answered: the launcher's loadout file and this game's config.
     */
    public static Map<String, JsonElement> publish(Map<String, JsonElement> loadout) throws IOException {
        JsonObject body = new JsonObject();
        loadout.forEach(body::add);
        Map<String, JsonElement> saved = map(call("PUT", "/v1/me/loadout", body));
        Path dir = dataDir();
        if (dir != null) {
            JsonObject out = new JsonObject();
            saved.forEach(out::add);
            try {
                Files.writeString(dir.resolve("cosmetics.json"), new GsonBuilder().setPrettyPrinting().create().toJson(out));
            } catch (IOException ignored) {
                // the launcher refetches from the service anyway
            }
        }
        Minecraft.getInstance().execute(() -> {
            DuskConfig.get().cosmetics.loadout = new LinkedHashMap<>(saved);
            DuskConfig.save();
            CosmeticsManager.reloadLocal();
        });
        return saved;
    }

    /** Whether this game can sign in to Dusk: a Microsoft session, or offline play from the launcher. */
    public static boolean canSignIn() {
        return !offline() || dataDir() != null;
    }

    /** An authenticated JSON call to the Dusk service (friends, messages, outfits...). */
    public static JsonElement api(String method, String path, @Nullable JsonElement body) throws IOException {
        return call(method, path, body);
    }

    /** An authenticated raw request: {@code GET} bytes back, or upload {@code bytes} as {@code contentType}. */
    public static Http.Response raw(String method, String path, @Nullable String contentType, byte @Nullable [] bytes) throws IOException {
        String token = token();
        for (int attempt = 0; ; attempt++) {
            Http.Response r = Http.send(method, DuskProvider.apiBase() + path, token, contentType, bytes);
            if (r.code() == 401 && attempt == 0) {
                token = signIn();
                continue;
            }
            return r;
        }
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
                JsonObject t = JsonParser.parseString(Files.readString(dir.resolve("dusk-session.json"))).getAsJsonObject();
                String self = undashed(Minecraft.getInstance().getUser().getProfileId().toString());
                if (self.equals(undashed(t.get("uuid").getAsString()))) return cached = t.get("token").getAsString();
            } catch (Exception ignored) {
                // none cached, or another account's
            }
        }
        return signIn();
    }

    /** Playing without a Microsoft account (a cracked/offline launch). */
    public static boolean offline() {
        String access = Minecraft.getInstance().getUser().getAccessToken();
        return access == null || access.length() < 20;
    }

    // one at a time: Mojang keeps only the last joined server id, so overlapping sign-ins fail each other
    private static synchronized String signIn() throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (offline()) return signInOffline(mc);
        String access = mc.getUser().getAccessToken();
        byte[] raw = new byte[20];
        new SecureRandom().nextBytes(raw);
        String serverId = HexFormat.of().formatHex(raw);
        JsonObject join = new JsonObject();
        join.addProperty("accessToken", access);
        join.addProperty("selectedProfile", undashed(mc.getUser().getProfileId().toString()));
        join.addProperty("serverId", serverId);
        Http.Response j = Http.json("POST", MOJANG_JOIN, null, join);
        if (!j.ok()) throw new IOException("Mojang rejected the session (HTTP " + j.code() + ")");
        JsonObject auth = new JsonObject();
        auth.addProperty("username", mc.getUser().getName());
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
        auth.addProperty("username", mc.getUser().getName());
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

    private static Map<String, JsonElement> map(@Nullable JsonElement e) {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        if (e != null && e.isJsonObject()) e.getAsJsonObject().entrySet().forEach(en -> out.put(en.getKey(), en.getValue()));
        return out;
    }
}
