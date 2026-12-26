package dev.dusk.client.render.sky;

import net.minecraft.resource.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.List;
import java.util.Locale;

/**
 * One OptiFine custom sky layer ({@code skyN.properties}): a texture on a cube
 * around the camera, faded by time of day, weather, biome and height, and
 * turned with the sun. Ported from Dusk's modern SkyLayer, which follows
 * OptiFine's rules as Nuit Interop (MIT, FlashyReese) reads them.
 */
final class SkyLayer {
    static final int DAY = 24000;
    private static final float UNSET = -1;

    final Identifier texture;
    /** the texture shrunk for {@link SkyFog}, or null if it couldn't be read */
    int[] sheet;
    final int blend;
    /** no fade times given: shown all day */
    final boolean alwaysOn;
    final int startFadeIn, endFadeIn, startFadeOut, endFadeOut;
    final boolean rotate;
    final float speed;
    /** already in sky space: OptiFine's (x, y, z) as (z, y, -x) */
    final float axisX, axisY, axisZ;
    final boolean clear, rain, thunder;
    final float transition;
    final boolean biomeCondition, heightCondition;
    /** false for "biomes=!..." */
    final boolean biomeInclusion;
    /** compacted names ("deepocean"), matched against 1.8.9's display names */
    final List<String> biomes;
    final int[][] heights;
    /** empty: every day */
    final int[][] days;
    final int daysLoop;

    private float positionAlpha = UNSET;
    private long positionAlphaMs;

    SkyLayer(Identifier texture, int blend, int[] fade, boolean rotate, float speed, float[] axis,
             boolean clear, boolean rain, boolean thunder, float transition,
             boolean biomeCondition, boolean biomeInclusion, List<String> biomes,
             int[][] heights, int[][] days, int daysLoop) {
        this.texture = texture;
        this.blend = blend;
        this.alwaysOn = fade.length == 0;
        this.startFadeIn = alwaysOn ? 0 : fade[0];
        this.endFadeIn = alwaysOn ? 0 : fade[1];
        this.startFadeOut = alwaysOn ? 0 : fade[2];
        this.endFadeOut = alwaysOn ? 0 : fade[3];
        this.rotate = rotate;
        this.speed = speed;
        this.axisX = axis[0];
        this.axisY = axis[1];
        this.axisZ = axis[2];
        this.clear = clear;
        this.rain = rain;
        this.thunder = thunder;
        this.transition = transition;
        this.biomeCondition = biomeCondition;
        this.biomeInclusion = biomeInclusion;
        this.biomes = biomes;
        this.heightCondition = heights != null;
        this.heights = heights == null ? new int[0][] : heights;
        this.days = days == null ? new int[0][] : days;
        this.daysLoop = daysLoop;
    }

    void resetPosition() {
        positionAlpha = UNSET;
        positionAlphaMs = 0;
    }

    /** Outside its fade window, or on a day the loop skips. */
    boolean showing(long dayTime, int timeOfDay) {
        if (!alwaysOn && containsTime(timeOfDay, endFadeOut, startFadeIn)) return false;
        if (days.length == 0) return true;
        long adjusted = dayTime - startFadeIn;
        while (adjusted < 0) adjusted += (long) DAY * daysLoop;
        int day = (int) ((adjusted / DAY) % daysLoop);
        return inAny(day, days);
    }

    float alpha(World world, BlockPos camera, int timeOfDay, float rainLevel, float thunderLevel) {
        float fade = alwaysOn ? 1 : fadeAlpha(timeOfDay);
        float weather = 0;
        if (clear) weather += 1 - rainLevel;
        if (rain) weather += rainLevel - thunderLevel;
        if (thunder) weather += thunderLevel;
        weather = clamp(weather);
        return clamp(positionAlpha(world, camera) * weather * fade);
    }

    /** Degrees around the axis for this frame; {@code celestial} is 0..1 through the day. */
    float rotation(long dayTime, float celestial) {
        float dayStart = 0;
        if (speed != (float) Math.round(speed)) {
            long day = (dayTime + 18000L) / DAY;
            dayStart = (float) ((day * (double) (speed % 1)) % 1);
        }
        return 360 * (dayStart + celestial * speed);
    }

    private float fadeAlpha(int time) {
        if (containsTime(time, endFadeIn, startFadeOut)) return 1;
        if (containsTime(time, startFadeIn, endFadeIn)) {
            return (float) cyclicDistance(startFadeIn, time) / cyclicDistance(startFadeIn, endFadeIn);
        }
        if (containsTime(time, startFadeOut, endFadeOut)) {
            return 1 - (float) cyclicDistance(startFadeOut, time) / cyclicDistance(startFadeOut, endFadeOut);
        }
        return 0;
    }

    private float positionAlpha(World world, BlockPos camera) {
        if (!biomeCondition && !heightCondition) return 1;
        float target = camera != null && matchesPosition(world, camera) ? 1 : 0;
        long now = System.currentTimeMillis();
        if (positionAlpha == UNSET) {
            positionAlphaMs = now;
            return positionAlpha = target;
        }
        float seconds = (now - positionAlphaMs) / 1000f;
        positionAlphaMs = now;
        return positionAlpha = smooth(positionAlpha, target, seconds, transition);
    }

    private boolean matchesPosition(World world, BlockPos pos) {
        if (biomeCondition) {
            Biome biome = world.getBiome(pos);
            if (biome == null || biome.name == null) return false;
            if (biomes.contains(compact(biome.name)) != biomeInclusion) return false;
        }
        return !heightCondition || inAny(pos.getY(), heights);
    }

    /** OptiFine names biomes loosely: "Deep Ocean", "DeepOcean" and "minecraft:deep_ocean" are one biome. */
    static String compact(String name) {
        String n = name.startsWith("minecraft:") ? name.substring("minecraft:".length()) : name;
        return n.replace(" ", "").replace("_", "").toLowerCase(Locale.ROOT);
    }

    // OptiFine's time and easing maths

    static int normalizeTime(int time) {
        int t = time % DAY;
        return t < 0 ? t + DAY : t;
    }

    /** {@code time} within [start, end], wrapping past midnight. */
    static boolean containsTime(int time, int start, int end) {
        return start <= end ? time >= start && time <= end : time >= start || time <= end;
    }

    static int cyclicDistance(int start, int end) {
        return (end - start + DAY) % DAY;
    }

    static boolean inAny(int value, int[][] ranges) {
        for (int[] r : ranges) {
            if (value >= r[0] && value <= r[1]) return true;
        }
        return false;
    }

    static float smooth(float from, float to, float seconds, float fadeSeconds) {
        if (seconds <= 0) return from;
        float delta = to - from;
        if (fadeSeconds > 0 && seconds < fadeSeconds && Math.abs(delta) > 1e-6f) {
            float updates = fadeSeconds / seconds;
            float correction = 4.61f - 1 / (0.13f + updates / 10);
            return from + delta * Math.max(0, Math.min(1, seconds / fadeSeconds * correction));
        }
        return to;
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
