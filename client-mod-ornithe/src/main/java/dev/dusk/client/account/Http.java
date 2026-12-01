package dev.dusk.client.account;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Small blocking HTTP client for the Dusk service, through the game's proxy. Worker threads only. */
public final class Http {
    private static final int TIMEOUT_MS = 15_000;
    public static final String USER_AGENT = "Dusk-Client/" + FabricLoader.getInstance().getModContainer("duskclient")
            .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("dev") + " (dusk launcher)";

    public record Response(int code, byte[] body) {
        public boolean ok() {
            return code / 100 == 2;
        }

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }

        public JsonElement json() throws IOException {
            try {
                return new JsonParser().parse(text());
            } catch (RuntimeException e) {
                throw new IOException("bad response (HTTP " + code + ")");
            }
        }

        /** The {@code error}/{@code errorMessage} of a JSON error body, else the status. */
        public String error(String service) {
            try {
                JsonElement e = new JsonParser().parse(text());
                if (e.isJsonObject()) {
                    JsonObject o = e.getAsJsonObject();
                    for (String k : new String[] {"errorMessage", "error", "description"}) {
                        if (o.has(k) && o.get(k).isJsonPrimitive()) return service + ": " + o.get(k).getAsString();
                    }
                }
            } catch (RuntimeException ignored) {
            }
            return service + " returned HTTP " + code;
        }
    }

    private Http() {}

    public static Response json(String method, String url, @Nullable String bearer, @Nullable JsonElement body) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection(Minecraft.getInstance().getNetworkProxy());
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "application/json");
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer " + bearer);
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            byte[] bytes = in == null ? new byte[0] : in.readAllBytes();
            if (in != null) in.close();
            return new Response(code, bytes);
        } finally {
            conn.disconnect();
        }
    }
}
