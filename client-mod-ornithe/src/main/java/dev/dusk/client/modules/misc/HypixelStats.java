package dev.dusk.client.modules.misc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.module.setting.TextSetting;
import dev.dusk.client.util.HypixelLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.scoreboard.team.AbstractTeam;
import net.minecraft.util.math.Box;
import org.lwjgl.opengl.GL11;

import java.io.InputStreamReader;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Hypixel stats in front of names in the tab list and as extra lines above
 * nametags: network level, Bed Wars and SkyWars stars, Duels division for
 * the mode you are in, plus nicked and rate-limit markers. Uses your own
 * Hypixel API key when set, then Bordic's public stat cache (HyInfo's
 * fallback), which needs no key but sees the players you look up. Requests run on a small
 * daemon pool and results are cached per player, so drawing never waits.
 * HyInfo (GPL-3.0, TomekoYT).
 */
public class HypixelStats extends Module {
    private static final String HYPIXEL = "https://api.hypixel.net/v2/player?uuid=";
    // answers with Hypixel's {"player": ...} shape; HyInfo's other two fallbacks are gone or locked to their own app
    private static final String BORDIC = "https://api.bordic.xyz/v3/cache/hypixel?uuid=";
    private static final long CACHE_MS = 900_000L, FAILURE_MS = 15_000L, ERROR_MS = 60_000L, REQUEST_GAP_MS = 1000L;
    private static final float LABEL = 0.02666667f;

    private static HypixelStats instance;

    private final TextSetting apiKey = add(new TextSetting("apiKey", "Hypixel API key", "", 64), "API");

    private final BoolSetting tabBedwars = add(new BoolSetting("tabBedwars", "Bed Wars stars", true), "Tab list");
    private final BoolSetting tabSkywars = add(new BoolSetting("tabSkywars", "SkyWars stars", true), "Tab list");
    private final BoolSetting tabDuels = add(new BoolSetting("tabDuels", "Duels division", true), "Tab list");
    private final BoolSetting tabNicked = add(new BoolSetting("tabNicked", "Nicked marker", true), "Tab list");
    private final BoolSetting tabRateLimit = add(new BoolSetting("tabRateLimit", "Rate-limit marker", true), "Tab list");
    private final BoolSetting tabMultiple = add(new BoolSetting("tabMultiple", "Show several stats", false), "Tab list");

    private final BoolSetting tagBedwars = add(new BoolSetting("tagBedwars", "Bed Wars stars", true), "Nametags");
    private final BoolSetting tagSkywars = add(new BoolSetting("tagSkywars", "SkyWars stars", true), "Nametags");
    private final BoolSetting tagDuels = add(new BoolSetting("tagDuels", "Duels division", true), "Nametags");
    private final BoolSetting tagLevel = add(new BoolSetting("tagLevel", "Network level", true), "Nametags");
    private final BoolSetting tagNicked = add(new BoolSetting("tagNicked", "Nicked marker", true), "Nametags");
    private final BoolSetting tagRateLimit = add(new BoolSetting("tagRateLimit", "Rate-limit marker", true), "Nametags");
    private final BoolSetting tagMultiple = add(new BoolSetting("tagMultiple", "Show several stats", false), "Nametags");
    private final BoolSetting onlyInLobby = add(new BoolSetting("onlyInLobby", "Only in lobbies", false), "Nametags");
    private final IntSetting heightOffset = add(new IntSetting("heightOffset", "Height offset", 0, -10, 10, 1, " px"), "Nametags");

    private final TextSetting bedwarsText = add(new TextSetting("bedwarsText", "Bed Wars label", "§fBed§cWars§f: "), "Text");
    private final TextSetting skywarsText = add(new TextSetting("skywarsText", "SkyWars label", "§bSky§aWars§f: "), "Text");
    private final TextSetting duelsText = add(new TextSetting("duelsText", "Duels label", " §3Duels§f: "), "Text");
    private final TextSetting levelText = add(new TextSetting("levelText", "Level label", "§9Level§f: §e"), "Text");
    private final TextSetting nickedText = add(new TextSetting("nickedText", "Nicked marker", "§5[NICKED]"), "Text");
    private final TextSetting rateLimitText = add(new TextSetting("rateLimitText", "Rate-limit marker", "§4[RATE LIMIT]"), "Text");

    /** A fetch result: what the tab and nametags show, worked out once off-thread. */
    private static final class Stats {
        final String level, bedwars, skywars;
        final JsonObject duels;

        Stats(String level, String bedwars, String skywars, JsonObject duels) {
            this.level = level;
            this.bedwars = bedwars;
            this.skywars = skywars;
            this.duels = duels;
        }
    }

    private static final class Entry {
        final Stats stats;
        final long retryAt;
        final boolean pending;

        Entry(Stats stats, long retryAt, boolean pending) {
            this.stats = stats;
            this.retryAt = retryAt;
            this.pending = pending;
        }
    }

    private static final ConcurrentHashMap<UUID, Entry> CACHE = new ConcurrentHashMap<UUID, Entry>();
    private static final ConcurrentHashMap<UUID, Long> LAST_REQUEST = new ConcurrentHashMap<UUID, Long>();
    private static final Set<UUID> RATE_LIMITED = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, Long> COOLDOWN = new ConcurrentHashMap<String, Long>();
    private static ThreadPoolExecutor pool;

    public HypixelStats() {
        super("hypixelstats", "Hypixel Stats", Category.MISC,
                "Hypixel levels, stars and Duels divisions in the tab list and above nametags.");
        instance = this;
    }

    // ---- fetching ---------------------------------------------------------------

    private static synchronized ThreadPoolExecutor pool() {
        if (pool == null) {
            pool = new ThreadPoolExecutor(4, 4, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), r -> {
                Thread t = new Thread(r, "Dusk Hypixel stats");
                t.setDaemon(true);
                return t;
            });
            pool.allowCoreThreadTimeOut(true);
        }
        return pool;
    }

    /** Cached stats for a player, asking for them in the background when due; never blocks. */
    private Stats stats(UUID id) {
        Entry e = CACHE.get(id);
        long now = System.currentTimeMillis();
        if (e != null && (e.pending || now < e.retryAt)) return e.stats;
        String key = apiKey.get().trim();
        Long last = LAST_REQUEST.get(id);
        if (last != null && now - last < REQUEST_GAP_MS) return e == null ? null : e.stats;
        LAST_REQUEST.put(id, now);
        final Stats old = e == null ? null : e.stats;
        CACHE.put(id, new Entry(old, 0, true));
        pool().execute(() -> fetch(id, key, old));
        return old;
    }

    private static void fetch(UUID id, String key, Stats old) {
        List<String> urls = new ArrayList<String>(2);
        if (!key.isEmpty()) urls.add(HYPIXEL);
        urls.add(BORDIC);
        long retry = FAILURE_MS;
        for (String base : urls) {
            Long until = COOLDOWN.get(base);
            if (until != null && System.currentTimeMillis() < until) continue;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(base + id).openConnection();
                c.setConnectTimeout(3000);
                c.setReadTimeout(3000);
                c.setRequestProperty("Accept", "application/json");
                if (base == HYPIXEL) c.setRequestProperty("API-Key", key);
                int code = c.getResponseCode();
                if (code == 200) {
                    JsonObject body;
                    try (Reader r = new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8)) {
                        body = new JsonParser().parse(r).getAsJsonObject();
                    }
                    JsonElement p = body.get("player");
                    // a player who never joined comes back as null: cache "no stats", not a failure
                    CACHE.put(id, new Entry(build(p != null && p.isJsonObject() ? p.getAsJsonObject() : new JsonObject()),
                            System.currentTimeMillis() + CACHE_MS, false));
                    RATE_LIMITED.remove(id);
                    return;
                }
                long seconds = c.getHeaderFieldLong("Retry-After", 60);
                if (code == 429) COOLDOWN.put(base, System.currentTimeMillis() + seconds * 1000L);
                else retry = Math.max(retry, Math.min(ERROR_MS, seconds * 1000L));
            } catch (Exception ignored) {
                // timeouts and bad JSON fall through to the next source
            }
        }
        RATE_LIMITED.add(id);
        CACHE.put(id, new Entry(old, System.currentTimeMillis() + retry, false));
    }

    private static Stats build(JsonObject player) {
        JsonObject stats = obj(player, "stats");
        double exp = num(player, "networkExp");
        int level = (int) ((Math.sqrt(exp + 15312.5) - 88.38834764831844) / 35.35533905932738);
        int bw = (int) num(obj(player, "achievements"), "bedwars_level");
        long swExp = (long) num(obj(stats, "SkyWars"), "skywars_experience");
        return new Stats(String.valueOf(level), stars(bw, BW_AT, BW_FMT), stars(skywarsLevel(swExp), SW_AT, SW_FMT),
                obj(stats, "Duels"));
    }

    private static JsonObject obj(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    private static double num(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsDouble() : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    // ---- formatting -------------------------------------------------------------

    private static final long[] SW_XP = {0, 10, 35, 75, 125, 250, 500, 1000, 1750, 2750, 4000, 5550, 7300, 9300, 11800,
            14800, 18300, 22300, 26800};

    private static int skywarsLevel(long exp) {
        if (exp >= 31800) return (int) (19 + (exp - 26800) / 5000);
        int level = 1;
        for (int i = 1; i < SW_XP.length; i++) if (exp >= SW_XP[i]) level = i + 1;
        return level;
    }

    // HyInfo's prestige colours, one colour code per character of "[N✫]", the last one repeating;
    // "~" marks the obfuscated-bracket prestiges. Generated from HypixelStatsFetcher.kt.
    private static final int[] BW_AT = {10000, 9900, 9800, 9700, 9600, 9500, 9400, 9300, 9200, 9100, 9000, 8900, 8800, 8700, 8600, 8500, 8400, 8300, 8200, 8100, 8000, 7900, 7800, 7700, 7600, 7500, 7400, 7300, 7200, 7100, 7000, 6900, 6800, 6700, 6600, 6500, 6400, 6300, 6200, 6100, 6000, 5900, 5800, 5700, 5600, 5500, 5400, 5300, 5200, 5100, 5000, 4900, 4800, 4700, 4600, 4500, 4400, 4300, 4200, 4100, 4000, 3900, 3800, 3700, 3600, 3500, 3400, 3300, 3200, 3100, 3000, 2900, 2800, 2700, 2600, 2500, 2400, 2300, 2200, 2100, 2000, 1900, 1800, 1700, 1600, 1500, 1400, 1300, 1200, 1100, 1000, 900, 800, 700, 600, 500, 400, 300, 200, 100, 0};
    private static final String[] BW_FMT = {"✥9bffffc4", "✥87fffef", "✥0888880", "✥ddeebe", "✥eee00e0", "✥008877f", "✥e648888", "✥f8888ff", "✥2dddda2", "✥0c66cc4", "✥ddddd58", "✥9bbb339", "✥444ccff", "✥8666668", "✥dffffed", "✥36666e3", "✥fdddaaf", "✥8844cc8", "✥fffffaf", "✥87fb391", "✥2aaac42", "✥6f262f6", "✥87fffe8", "✥dcccc6d", "✥fff77c8", "✥6622fff", "✥88888d8", "✥233bba2", "✥2af2af8", "✥4c6ec6e", "✥3bbbbf3", "✥aaaa228", "✥066eeff", "✥5ddddf5", "✥9ddddb9", "✥33aafa3", "✥bbcccaa", "✥aeeeea2", "✥efe66fe", "✥6efffb3", "✥cffffcf", "✥7087ff7", "✥5c6fb39", "✥4623958", "✥4cefec4", "✥2aefbd5", "✥3a282a3", "✥5defed5", "✥193bfe1", "✥4cc6ef4", "✥4459910", "✥2afffa2", "✥55c66b3", "✥f4cc919", "✥3bee6d5", "✥ffbb333", "✥22ae65d", "✥0588550", "✥193bf77", "✥ee6cdd5", "✥55cc66e", "✥ccaa399", "✥11955d1", "✥44ccb33", "✥aaab991", "✥cc442aa", "✥2add552", "✥999dcc4", "✥c4774cc", "✥993366e", "⚝ee66cc4", "⚝bb33991", "⚝aa2266e", "⚝eeff888", "⚝44ccdd5", "⚝77aa222", "⚝bbff778", "⚝55dd6ee", "⚝66ffb33", "⚝77ee666", "✪87ff778", "✪7555587", "✪7999917", "✪7dddd57", "✪7cccc47", "✪7333397", "✪7aaaa27", "✪7bbbb37", "✪7eeee67", "✪7ffff77", "✫c6eabd5", "✫5", "✫9", "✫d", "✫4", "✫3", "✫2", "✫b", "✫6", "✫f", "✫7"};
    private static final int[] SW_AT = {500, 490, 480, 470, 460, 450, 440, 430, 420, 410, 400, 390, 380, 370, 360, 350, 340, 330, 320, 310, 300, 290, 280, 270, 260, 250, 240, 230, 220, 210, 200, 190, 180, 170, 160, 150, 140, 130, 120, 110, 100, 90, 80, 70, 60, 50, 40, 30, 20, 10, 0};
    private static final String[] SW_FMT = {"~✯bdc6ea", "✯9bffc4", "✯1193bf", "✯087f78", "✯9b3d44", "✯44c6ef", "✯a2aeff", "✯66ffb3", "✯057750", "✯3bbbb3", "~✯abdc6e", "✯2aaaa2", "✯cfccfc", "✯eeff88", "✯13bfee", "✯ffee66", "✯babdaa", "✯ecccce", "✯daaaad", "✯877778", "~✯eabdc6", "✯9bbbb9", "✯a2aea2", "✯133331", "✯0e66e0", "✯c6ee6c", "✯0", "✯dbbbbd", "✯8", "✯5dddd5", "~✯6eadbc", "✯4eeee4", "✯3", "✯199991", "✯2", "✯6eeee6", "✯4", "✯cffffc", "✯1", "✯4cccc4", "~✯c6eabd", "✯a", "✯e", "✯1", "✯5", "✯d", "✯c", "✯b", "✯6", "✯f", "✯7"};

    private static String stars(int stars, int[] at, String[] fmt) {
        int i = 0;
        while (i < at.length - 1 && stars < at[i]) i++;
        String f = fmt[i];
        boolean obfuscated = f.startsWith("~");
        if (obfuscated) f = f.substring(1);
        String text = "[" + stars + f.charAt(0) + "]";
        StringBuilder out = new StringBuilder();
        for (int c = 0; c < text.length(); c++) {
            out.append('§').append(f.charAt(Math.min(c + 1, f.length() - 1)));
            if (obfuscated && (c == 0 || c == text.length() - 1)) out.append("§k");
            out.append(text.charAt(c));
        }
        return out.append("§r").toString();
    }

    /** Duels mode id pattern, label, division ladder (S short, L long, O overall) and the win fields it sums. */
    private static final Object[][] DUELS = {
            {"DUELS_SW_\\w+", "§bSky§aWars", 'S', new String[]{"sw_duel_wins", "sw_doubles_wins"}},
            {"DUELS_BRIDGE_\\w+", "§5The Bridge", 'L', new String[]{"bridge_duel_wins", "bridge_doubles_wins", "bridge_threes_wins", "bridge_four_wins"}},
            {"BEDWARS_TWO_ONE_DUELS(?:_RUSH)?", "§fBed§cWars", 'S', new String[]{"bedwars_two_one_duels_wins", "bedwars_two_one_duels_rush_wins"}},
            {"DUELS_CLASSIC_\\w+", "§fClassic", 'S', new String[]{"classic_duel_wins", "classic_doubles_wins"}},
            {"DUELS_UHC_\\w+", "§6UHC", 'S', new String[]{"uhc_duel_wins", "uhc_doubles_wins", "uhc_threes_wins", "uhc_four_wins"}},
            {"DUELS_SUMO_DUEL", "§bSumo", 'S', new String[]{"sumo_duel_wins"}},
            {"DUELS_BOW_DUEL", "§6Bow", 'S', new String[]{"bow_duel_wins"}},
            {"DUELS_MW_DUEL", "§8Mega Walls", 'L', new String[]{"mw_duel_wins"}},
            {"DUELS_PARKOUR_EIGHT", "§eParkour", 'L', new String[]{"parkour_eight_wins"}},
            {"DUELS_QUAKE_DUEL", "§7Quakecraft", 'S', new String[]{"quake_duel_wins"}},
            {"DUELS_(?:BOW)?SPLEEF_DUEL", "§9Spleef", 'S', new String[]{"spleef_duel_wins", "bowspleef_duel_wins"}},
            {"DUELS_OP_\\w+", "§5OP", 'S', new String[]{"op_duel_wins", "op_doubles_wins"}},
            {"DUELS_BLITZ_DUEL", "§6Blitz", 'S', new String[]{"blitz_duel_wins"}},
            {"DUELS_COMBO_DUEL", "§cCombo", 'S', new String[]{"combo_duel_wins"}},
            {"DUELS_BOXING_DUEL", "§4Boxing", 'L', new String[]{"boxing_duel_wins"}},
            {"DUELS_POTION_DUEL", "§dNoDebuff", 'L', new String[]{"potion_duel_wins"}},
    };
    private static final Object[] OVERALL = {null, "§eOverall", 'O', new String[]{"wins"}};
    private static final Pattern[] DUELS_PATTERNS = new Pattern[DUELS.length];

    static {
        for (int i = 0; i < DUELS.length; i++) DUELS_PATTERNS[i] = Pattern.compile((String) DUELS[i][0]);
    }

    private static Object[] duelsMode() {
        String mode = HypixelLocation.mode();
        if (mode != null) {
            for (int i = 0; i < DUELS.length; i++) if (DUELS_PATTERNS[i].matcher(mode).matches()) return DUELS[i];
        }
        return OVERALL;
    }

    private static final String[] TITLES = {"§cAscended ", "§dDivine ", "§9Celestial ", "§5Godlike ", "§cGrandmaster ",
            "§4Legend ", "§2Master ", "§bDiamond ", "§6Gold ", "§fIron ", "§7Rookie "};
    // {start wins, wins per roman step} per title, for the overall, short and long ladders
    private static final int[][] OVERALL_LADDER = {{200_000, 20_000}, {100_000, 20_000}, {50_000, 10_000}, {20_000, 6_000},
            {10_000, 2_000}, {4_000, 1_200}, {2_000, 400}, {1_000, 200}, {500, 100}, {200, 60}, {100, 20}};
    private static final int[][] SHORT_LADDER = {{100_000, 10_000}, {50_000, 10_000}, {25_000, 5_000}, {10_000, 3_000},
            {5_000, 1_000}, {2_000, 600}, {1_000, 200}, {500, 100}, {250, 50}, {100, 30}, {50, 10}};
    private static final int[][] LONG_LADDER = {{50_000, 5_000}, {25_000, 5_000}, {12_500, 2_500}, {5_000, 1_500},
            {2_500, 500}, {1_000, 300}, {500, 100}, {250, 50}, {125, 25}, {50, 15}, {25, 5}};

    private static String division(JsonObject duels, Object[] mode) {
        int wins = 0;
        for (String field : (String[]) mode[3]) wins += (int) num(duels, field);
        char type = (Character) mode[2];
        int[][] ladder = type == 'S' ? SHORT_LADDER : type == 'L' ? LONG_LADDER : OVERALL_LADDER;
        for (int i = 0; i < ladder.length; i++) {
            if (wins >= ladder[i][0]) return TITLES[i] + roman((wins - ladder[i][0]) / ladder[i][1] + 1);
        }
        return "§8Unranked";
    }

    private static final int[] ROMAN_VALUES = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
    private static final String[] ROMAN = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};

    private static String roman(int n) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < ROMAN_VALUES.length; i++) {
            while (n >= ROMAN_VALUES[i]) {
                out.append(ROMAN[i]);
                n -= ROMAN_VALUES[i];
            }
        }
        return out.toString();
    }

    // ---- what to show -----------------------------------------------------------

    private static boolean assassins() {
        String mode = HypixelLocation.mode();
        return mode != null && mode.contains("ASSASSINS");
    }

    /** Stat lines in priority order (duels, Bed Wars, SkyWars, level); the first only unless "several" is on. */
    private List<String> lines(UUID id, boolean tab) {
        List<String> out = new ArrayList<String>(4);
        // Hypixel nicks are version-1 UUIDs; NPCs and other servers' fakes use other versions
        if (id.version() == 1) {
            if ((tab ? tabNicked : tagNicked).get() && !assassins()) out.add(nickedText.get());
            return out;
        }
        if (id.version() != 4) return out;
        boolean bw = HypixelLocation.inBedwars() && (tab ? tabBedwars : tagBedwars).get();
        boolean sw = HypixelLocation.inSkywars() && (tab ? tabSkywars : tagSkywars).get();
        boolean duels = HypixelLocation.inDuels() && (tab ? tabDuels : tagDuels).get();
        boolean level = !tab && tagLevel.get();
        if (!bw && !sw && !duels && !level) return out;
        Stats s = stats(id);
        if (RATE_LIMITED.contains(id)) {
            if ((tab ? tabRateLimit : tagRateLimit).get()) out.add(rateLimitText.get());
            return out;
        }
        if (s == null) return out;
        boolean several = (tab ? tabMultiple : tagMultiple).get();
        if (duels && s.duels != null) {
            Object[] mode = duelsMode();
            String division = division(s.duels, mode);
            out.add(tab ? division : mode[1] + duelsText.get() + division);
        }
        if (bw && (out.isEmpty() || several)) out.add(tab ? s.bedwars : bedwarsText.get() + s.bedwars);
        if (sw && (out.isEmpty() || several)) out.add(tab ? s.skywars : skywarsText.get() + s.skywars);
        if (level && (out.isEmpty() || several)) out.add(levelText.get() + s.level);
        return out;
    }

    /** The tab list name with the stats put in front; the name unchanged when there is nothing to add. */
    public static String tabName(PlayerInfo info, String name) {
        HypixelStats m = instance;
        if (m == null || !m.enabled() || name == null || info == null || info.getProfile().getId() == null
                || !HypixelLocation.onHypixel()) return name;
        try {
            List<String> lines = m.lines(info.getProfile().getId(), true);
            if (lines.isEmpty()) return name;
            StringBuilder out = new StringBuilder();
            for (String line : lines) out.append(line).append("§r ");
            return out.append(name).toString();
        } catch (RuntimeException e) {
            return name;
        }
    }

    // ---- nametag lines ----------------------------------------------------------

    public static void renderWorldLast(Minecraft mc, float partialTicks) {
        HypixelStats m = instance;
        if (m == null || !m.enabled() || mc.world == null || mc.player == null || mc.options.hideGui) return;
        if (!HypixelLocation.onHypixel() || m.onlyInLobby.get() && !HypixelLocation.inLobby()) return;
        EntityRenderDispatcher cam = mc.getEntityRenderDispatcher();
        boolean belowName = mc.world.getScoreboard() != null && mc.world.getScoreboard().getDisplayObjective(2) != null;
        for (PlayerEntity p : mc.world.players) {
            if (p == mc.player || p.removed || p.isSneaking() || p.isInvisibleTo(mc.player) || !teamShows(mc, p)) continue;
            double distSq = p.squaredDistanceTo(mc.player);
            if (distSq > 64 * 64) continue;
            List<String> lines = m.lines(p.getUuid(), false);
            if (lines.isEmpty()) continue;
            double x = p.prevX + (p.x - p.prevX) * partialTicks - cam.cameraX;
            double y = p.prevY + (p.y - p.prevY) * partialTicks - cam.cameraY + p.height + 0.5;
            double z = p.prevZ + (p.z - p.prevZ) * partialTicks - cam.cameraZ;
            // vanilla's name sits at y; lift past it, the lobby hologram above it and the below-name score
            int px = 10 + m.heightOffset.get() + (HypixelLocation.inLobby() && armorStandAbove(mc, p) ? 12 : 0)
                    + (belowName && distSq < 100 ? 10 : 0);
            for (String line : lines) {
                label(mc, line, x, y + px * LABEL, z, cam);
                px += 10 + m.heightOffset.get();
            }
        }
    }

    private static boolean teamShows(Minecraft mc, PlayerEntity p) {
        AbstractTeam team = p.getScoreboardTeam();
        if (team == null) return true;
        AbstractTeam.Visibility v = team.getNameTagVisibility();
        if (v == AbstractTeam.Visibility.NEVER) return false;
        if (v == AbstractTeam.Visibility.HIDE_FOR_OTHER_TEAMS) return p.isInSameTeam(mc.player);
        if (v == AbstractTeam.Visibility.HIDE_FOR_OWN_TEAM) return !p.isInSameTeam(mc.player);
        return true;
    }

    /** A named armour stand 1.5–4.5 blocks over the player: a lobby rank or hologram line. */
    private static boolean armorStandAbove(Minecraft mc, PlayerEntity p) {
        Box box = new Box(p.x - 0.81, p.y + 1.49, p.z - 0.81, p.x + 0.81, p.y + 4.51, p.z + 0.81);
        for (Entity e : mc.world.getEntities(p, box)) {
            if (!(e instanceof ArmorStandEntity) || !e.hasCustomName()) continue;
            double dx = e.x - p.x, dz = e.z - p.z, dy = e.y - p.y;
            if (dx * dx + dz * dz <= 0.64 && dy >= 1.5 && dy <= 4.5) return true;
        }
        return false;
    }

    /** Vanilla's nametag look: faded see-through pass, then the solid text, on a dark plate. */
    private static void label(Minecraft mc, String text, double x, double y, double z, EntityRenderDispatcher cam) {
        TextRenderer font = mc.textRenderer;
        int half = font.getWidth(text) / 2;
        GlStateManager.pushMatrix();
        GlStateManager.translated(x, y, z);
        GL11.glNormal3f(0f, 1f, 0f);
        GlStateManager.rotatef(-cam.cameraYaw, 0f, 1f, 0f);
        GlStateManager.rotatef(mc.options.perspective == 2 ? -cam.cameraPitch : cam.cameraPitch, 1f, 0f, 0f);
        GlStateManager.scalef(-LABEL, -LABEL, LABEL);
        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);
        GlStateManager.disableDepthTest();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture();
        Tesselator t = Tesselator.getInstance();
        BufferBuilder b = t.getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
        b.vertex(-half - 1, -1, 0).color(0f, 0f, 0f, 0.25f).nextVertex();
        b.vertex(-half - 1, 8, 0).color(0f, 0f, 0f, 0.25f).nextVertex();
        b.vertex(half + 1, 8, 0).color(0f, 0f, 0f, 0.25f).nextVertex();
        b.vertex(half + 1, -1, 0).color(0f, 0f, 0f, 0.25f).nextVertex();
        t.end();
        GlStateManager.enableTexture();
        font.draw(text, -half, 0, 0x20FFFFFF);
        GlStateManager.enableDepthTest();
        GlStateManager.depthMask(true);
        font.draw(text, -half, 0, 0xFFFFFFFF);
        GlStateManager.enableLighting();
        GlStateManager.disableBlend();
        GlStateManager.color4f(1f, 1f, 1f, 1f);
        GlStateManager.popMatrix();
    }
}
