package dev.dusk.client.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Modrinth's 1.8.9 resource packs and shaders for Dusk+'s Packs page, the same calls the modern
 * PackBrowserScreen makes. Blocking; Dusk+ runs them off the game thread.
 */
final class PackSearch {
    private static final String API = "https://api.modrinth.com/v2", MC = "1.8.9";
    private static final int PAGE = 20;
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();

    private PackSearch() {}

    static Path folder(boolean shaders) {
        return Minecraft.getInstance().gameDir.toPath().resolve(shaders ? "shaderpacks" : "resourcepacks");
    }

    /** {total hits, rows}, each row {id, title, author, description, downloads, icon url or ""}. */
    static Object[] search(boolean shaders, String query, int offset) throws IOException {
        String facets = "[[\"project_type:" + (shaders ? "shader" : "resourcepack") + "\"],[\"versions:" + MC + "\"]]";
        String url = API + "/search?query=" + enc(query) + "&facets=" + enc(facets) + "&limit=" + PAGE + "&offset=" + offset
                + "&index=" + (query.isEmpty() ? "downloads" : "relevance");
        JsonObject o = new JsonParser().parse(new String(get(url), StandardCharsets.UTF_8)).getAsJsonObject();
        List<String[]> rows = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("hits")) {
            JsonObject h = e.getAsJsonObject();
            rows.add(new String[]{str(h, "project_id"), str(h, "title"), str(h, "author"), str(h, "description"),
                    h.has("downloads") ? Long.toString(h.get("downloads").getAsLong()) : "0", str(h, "icon_url")});
        }
        return new Object[]{o.get("total_hits").getAsInt(), rows};
    }

    /** Downloads the newest 1.8.9 file into the packs folder; null when it worked, else why not. */
    static String install(boolean shaders, String id) {
        try {
            JsonArray list = new JsonParser().parse(new String(get(API + "/project/" + enc(id) + "/version?game_versions="
                    + enc("[\"" + MC + "\"]")), StandardCharsets.UTF_8)).getAsJsonArray();
            if (list.size() == 0) throw new IOException("No version for " + MC);
            JsonArray files = list.get(0).getAsJsonObject().getAsJsonArray("files");
            JsonObject file = files.get(0).getAsJsonObject();
            for (JsonElement e : files) {
                JsonObject f = e.getAsJsonObject();
                if (f.has("primary") && f.get("primary").getAsBoolean()) {
                    file = f;
                    break;
                }
            }
            // a name from the network: keep only its last part so it can't climb out of the folder
            String name = Paths.get(str(file, "filename")).getFileName().toString();
            if (name.isEmpty() || name.startsWith(".")) throw new IOException("Bad file name");
            byte[] body = get(str(file, "url"));
            String sha1 = file.getAsJsonObject("hashes").get("sha1").getAsString();
            if (!sha1.equalsIgnoreCase(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(body)))) {
                throw new IOException("Checksum mismatch");
            }
            Path dir = folder(shaders);
            Files.createDirectories(dir);
            Path tmp = dir.resolve(name + ".part");
            Files.write(tmp, body);
            Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return null;
        } catch (Exception e) {
            return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
    }

    private static byte[] get(String url) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "DuskClient/1.8.9").GET().build();
        try {
            HttpResponse<byte[]> r = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() / 100 != 2) throw new IOException("Modrinth said " + r.statusCode());
            return r.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted");
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }
}
