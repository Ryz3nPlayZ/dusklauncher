package dev.dusk.client.render.sky;

import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.resource.Identifier;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.StringTokenizer;
import java.util.regex.Pattern;

/**
 * Finds a resource pack's OptiFine/MCPatcher sky layers and reads each
 * {@code skyN.properties} the way OptiFine does. Ported from Dusk's modern
 * CustomSkyLoader; 1.8.9's resource manager can't list files, so layers are
 * probed by number the way OptiFine 1.8.9 finds them.
 */
final class CustomSkyLoader {
    private static final Pattern SIGNED_RANGE = Pattern.compile("(\\d|\\))-(\\d|\\()");
    private static final String[] BLENDS = {"alpha", "add", "subtract", "multiply", "dodge", "burn", "screen", "overlay", "replace"};
    static final int ADD = 1;
    /** sky numbers missing in a row before a world's folder is taken as done */
    private static final int MAX_GAP = 10;

    private CustomSkyLoader() {}

    /** Index 0: overworld (world0), 1: the End (world1); each in skyN order. */
    static List<List<SkyLayer>> load(ResourceManager resources) {
        List<List<SkyLayer>> worlds = new ArrayList<>();
        for (int world = 0; world <= 1; world++) {
            List<SkyLayer> layers = new ArrayList<>();
            int missing = 0;
            for (int n = 0; n < 1000 && missing < MAX_GAP; n++) {
                Identifier id = null;
                for (String root : new String[]{"optifine/sky", "mcpatcher/sky"}) {
                    Identifier candidate = new Identifier("minecraft", root + "/world" + world + "/sky" + n + ".properties");
                    if (exists(resources, candidate)) {
                        id = candidate;
                        break;
                    }
                }
                if (id == null) {
                    missing++;
                    continue;
                }
                missing = 0;
                SkyLayer layer = read(resources, id);
                if (layer != null) layers.add(layer);
            }
            worlds.add(Collections.unmodifiableList(layers));
        }
        return worlds;
    }

    private static boolean exists(ResourceManager resources, Identifier id) {
        try (InputStream ignored = resources.getResource(id).asStream()) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static SkyLayer read(ResourceManager resources, Identifier id) {
        Properties p = new Properties();
        try (InputStream in = resources.getResource(id).asStream()) {
            p.load(in);
        } catch (Exception e) {
            return null;
        }
        Identifier texture = texture(p.getProperty("source"), id);
        if (texture == null || !exists(resources, texture)) return null;

        int[] fade = fade(p);
        if (fade == null) return null;
        float speed = parseFloat(p.getProperty("speed"), 1);
        if (speed < 0) return null;
        int daysLoop = 8;
        if (p.containsKey("daysLoop")) {
            daysLoop = parseInt(p.getProperty("daysLoop"), 8);
            if (daysLoop <= 0) return null;
        }
        int[][] days = p.containsKey("days") ? ranges(p.getProperty("days"), false) : null;

        float[] axis = {1, 0, 0};
        float[] given = axis(p.getProperty("axis"));
        if (given != null) axis = new float[]{given[2], given[1], -given[0]};

        boolean clear = true, rain = false, thunder = false;
        if (p.containsKey("weather")) {
            List<String> weather = tokens(p.getProperty("weather"), " ");
            clear = weather.contains("clear");
            rain = weather.contains("rain");
            thunder = weather.contains("thunder");
        }

        boolean biomeCondition = p.containsKey("biomes"), biomeInclusion = true;
        List<String> biomes = new ArrayList<>();
        if (biomeCondition) {
            String raw = p.getProperty("biomes", "").trim();
            if (raw.startsWith("!")) {
                biomeInclusion = false;
                raw = raw.substring(1);
            }
            for (String name : tokens(raw, " ")) biomes.add(SkyLayer.compact(name));
        }
        int[][] heights = p.containsKey("heights") ? ranges(p.getProperty("heights"), true) : null;

        SkyLayer layer = new SkyLayer(texture, blend(p.getProperty("blend")), fade,
                parseBoolean(p.getProperty("rotate"), true), speed, axis, clear, rain, thunder,
                parseFloat(p.getProperty("transition"), 1),
                biomeCondition, biomeInclusion, biomes, heights, days, daysLoop);
        try (InputStream in = resources.getResource(texture).asStream()) {
            layer.sheet = SkyFog.shrink(in);
        } catch (Exception e) {
            // the fog just keeps vanilla's colour
        }
        return layer;
    }

    /** {@code {}} for always on, the four normalised times, or null for a fade OptiFine rejects. */
    private static int[] fade(Properties p) {
        boolean sfi = p.containsKey("startFadeIn"), efi = p.containsKey("endFadeIn"),
                sfo = p.containsKey("startFadeOut"), efo = p.containsKey("endFadeOut");
        if (!sfi && !efi && !sfo && !efo) return new int[0];
        if (!sfi || !efi || !efo) return null;
        int startFadeIn = clockTime(p.getProperty("startFadeIn"));
        int endFadeIn = clockTime(p.getProperty("endFadeIn"));
        int endFadeOut = clockTime(p.getProperty("endFadeOut"));
        if (startFadeIn < 0 || endFadeIn < 0 || endFadeOut < 0) return null;
        int fadeIn = SkyLayer.normalizeTime(endFadeIn - startFadeIn);
        int startFadeOut = sfo ? clockTime(p.getProperty("startFadeOut")) : -1;
        if (startFadeOut < 0) {
            startFadeOut = SkyLayer.normalizeTime(endFadeOut - fadeIn);
            if (SkyLayer.containsTime(startFadeOut, startFadeIn, endFadeIn)) startFadeOut = endFadeIn;
        }
        int cycle = fadeIn + SkyLayer.normalizeTime(startFadeOut - endFadeIn)
                + SkyLayer.normalizeTime(endFadeOut - startFadeOut)
                + SkyLayer.normalizeTime(startFadeIn - endFadeOut);
        if (cycle != 0 && cycle != SkyLayer.DAY) return null;
        return new int[]{startFadeIn, endFadeIn, startFadeOut, endFadeOut};
    }

    /** "hh:mm" as day ticks (06:00 is tick 0), or -1. */
    private static int clockTime(String time) {
        if (time == null) return -1;
        String[] parts = time.split(":");
        if (parts.length != 2) return -1;
        int hour = parseInt(parts[0], -1), minute = parseInt(parts[1], -1);
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return -1;
        hour -= 6;
        if (hour < 0) hour += 24;
        return hour * 1000 + (int) (minute / 60.0 * 1000.0);
    }

    private static int blend(String name) {
        if (name != null) {
            String n = name.trim().toLowerCase(Locale.ROOT);
            for (int i = 0; i < BLENDS.length; i++) {
                if (BLENDS[i].equals(n)) return i;
            }
        }
        return ADD;
    }

    // where the texture is: OptiFine's path rules

    private static Identifier texture(String source, Identifier properties) {
        String file = properties.getPath().substring(properties.getPath().lastIndexOf('/') + 1);
        String path = (source != null ? source : "./" + file.replace(".properties", ".png")).trim();
        if (path.isEmpty()) return null;
        if (path.startsWith("minecraft:")) return new Identifier("minecraft", png(path.substring("minecraft:".length())));
        String dir = properties.getPath().substring(0, Math.max(0, properties.getPath().lastIndexOf('/')));
        if (path.startsWith("assets/minecraft/")) {
            path = path.substring("assets/minecraft/".length());
        } else if (path.startsWith("./")) {
            path = dir + "/" + path.substring(2);
        } else {
            if (path.startsWith("/~")) path = path.substring(1);
            if (path.startsWith("~/")) path = "optifine/" + path.substring(2);
            else if (path.startsWith("/")) path = "optifine/" + path.substring(1);
        }
        path = png(path);
        String[] asset = path.split("/", 3);
        if (asset.length == 3 && asset[0].equals("assets")) return new Identifier(asset[1], asset[2]);
        if (path.contains(":")) return new Identifier(path);
        return new Identifier(properties.getNamespace(), path);
    }

    private static String png(String path) {
        return path.endsWith(".png") ? path : path + ".png";
    }

    // the property value parsers OptiFine uses

    private static List<String> tokens(String source, String delimiters) {
        List<String> out = new ArrayList<>();
        if (source == null) return out;
        StringTokenizer t = new StringTokenizer(source.trim(), delimiters);
        while (t.hasMoreTokens()) out.add(t.nextToken());
        return out;
    }

    private static boolean parseBoolean(String value, boolean fallback) {
        if (value == null) return fallback;
        String v = value.trim().toLowerCase(Locale.ROOT);
        return v.equals("true") || !v.equals("false") && fallback;
    }

    private static float parseFloat(String value, float fallback) {
        if (value == null) return fallback;
        try {
            return Float.parseFloat(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static float[] axis(String value) {
        List<String> parts = tokens(value, " ");
        if (parts.size() != 3) return null;
        float[] axis = new float[3];
        for (int i = 0; i < 3; i++) {
            axis[i] = parseFloat(parts.get(i), Float.NaN);
            if (Float.isNaN(axis[i])) return null;
        }
        return axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2] < 0.00001f ? null : axis;
    }

    /** "1-3 7" style ranges; heights may be negative ("(-64)-0"). Null when any part doesn't parse. */
    private static int[][] ranges(String source, boolean signed) {
        List<int[]> out = new ArrayList<>();
        for (String part : tokens(source, " ,")) {
            int[] r = signed ? signedRange(part) : unsignedRange(part);
            if (r == null) return null;
            out.add(r);
        }
        return out.toArray(new int[0][]);
    }

    private static int[] unsignedRange(String value) {
        if (value.contains("-")) {
            String[] parts = value.split("-");
            if (parts.length != 2) return null;
            int a = parseInt(parts[0], -1), b = parseInt(parts[1], -1);
            return a >= 0 && b >= 0 ? new int[]{Math.min(a, b), Math.max(a, b)} : null;
        }
        int v = parseInt(value, -1);
        return v >= 0 ? new int[]{v, v} : null;
    }

    private static int[] signedRange(String value) {
        if (value.contains("=")) return null;
        String split = SIGNED_RANGE.matcher(value).replaceAll("$1=$2");
        if (split.contains("=")) {
            String[] parts = split.split("=");
            if (parts.length != 2) return null;
            int a = parseInt(unbracket(parts[0]), Integer.MIN_VALUE), b = parseInt(unbracket(parts[1]), Integer.MIN_VALUE);
            return a != Integer.MIN_VALUE && b != Integer.MIN_VALUE ? new int[]{Math.min(a, b), Math.max(a, b)} : null;
        }
        int v = parseInt(unbracket(value), Integer.MIN_VALUE);
        return v != Integer.MIN_VALUE ? new int[]{v, v} : null;
    }

    private static String unbracket(String value) {
        return value.startsWith("(") && value.endsWith(")") ? value.substring(1, value.length() - 1) : value;
    }
}
