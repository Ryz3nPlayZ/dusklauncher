package dev.dusk.client.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every Bed Wars text pattern the Bed Wars pack matches, in one place. Pure
 * string code (no Minecraft types), fed what any Bed Wars server shows: the
 * sidebar lines and chat, with § codes stripped first. Kept permissive so
 * Hypixel and Hypixel-style plugins (BedWars1058 and friends) both match;
 * {@link #selfTest()} holds the sample lines.
 */
public final class BedwarsParse {
    private BedwarsParse() {}

    public enum State { BED, ALIVE, OUT }

    /** One team row of the sidebar. {@code color} is its § colour code, 0 if none. */
    public static final class TeamLine {
        public final char color;
        public final String letter, name;
        public final State state;
        public final int players;
        public final boolean you;

        TeamLine(char color, String letter, String name, State state, int players, boolean you) {
            this.color = color;
            this.letter = letter;
            this.name = name;
            this.state = state;
            this.players = players;
            this.you = you;
        }
    }

    /** One upgrade or trap from a purchase line; {@code family} keys tiers of the same upgrade. */
    public static final class Upgrade {
        public final String family, display;
        public final boolean trap;

        Upgrade(String family, String display, boolean trap) {
            this.family = family;
            this.display = display;
            this.trap = trap;
        }
    }

    // "R Red: ✔", "B Blue: ✗", "G Green: 2", "Y Yellow: ✔ YOU", "Red: ✓"
    private static final Pattern TEAM_LINE = Pattern.compile(
            "^(?:([A-Z]) )?([A-Za-z]+): ?(✔|✓|✗|✘|✖|\\d+)(\\s+YOU)?\\s*$");
    // "Notch purchased Sharpened Swords", "You purchased Reinforced Armor II"
    private static final Pattern PURCHASE = Pattern.compile("(?:^|\\s)(\\w{1,16}) purchased (.+?)[.\\s]*$");
    // "It's a trap! was set off!", "Your Alarm Trap has been set off", "TRAP TRIGGERED! ..."
    private static final Pattern TRAP_SET_OFF = Pattern.compile(
            "(?i)(trap|it's a trap).*\\b(set off|triggered|activated)\\b|\\btrap triggered\\b");
    // "Protect your bed and destroy the enemy beds.", "The game has started!"
    private static final Pattern GAME_START = Pattern.compile(
            "(?i)protect your bed and destroy|\\bthe game (?:has )?(?:started|begun)\\b|^game started");
    // "BED DESTRUCTION > Your Bed was destroyed by Notch!"
    private static final Pattern OWN_BED = Pattern.compile("(?i)\\byour bed\\b.*\\b(?:destroyed|broken|broke)\\b");
    // "BED DESTRUCTION > Red Bed was destroyed by Notch!"
    private static final Pattern TEAM_BED = Pattern.compile(
            "(?i)(?:^|>\\s*)([a-z]+) bed\\b.*\\b(?:destroyed|broken|broke)\\b");
    // "Notch was killed by Jeb. FINAL KILL!", "Notch fell into the void."
    private static final Pattern DEATH = Pattern.compile(
            "^(\\w{1,16}) (?:was|were|died|fell|got|hit|burned|drowned|tried|slipped|walked|blew|went"
                    + "|suffocated|starved|withered|froze|didn't)\\b");
    // vanilla: "Height limit for building is 256"
    private static final Pattern HEIGHT_NUMBER = Pattern.compile("(?i)height limit for building is (\\d+)");
    // "Build height limit reached!", "You can't build any higher"
    private static final Pattern HEIGHT_WORDS = Pattern.compile(
            "(?i)\\bbuild(?:ing)? height\\b|\\bheight limit\\b|\\btoo high\\b|\\bmax(?:imum)? (?:build )?height\\b"
                    + "|can'?t build any higher");
    // "You can't place blocks here!" (also used for protected areas, so only a hint)
    private static final Pattern PLACE_REFUSED = Pattern.compile(
            "(?i)\\b(?:you )?can'?t (?:place|build)(?: blocks?)?(?: here| there)\\b");

    /** The text without § codes or the emoji Hypixel pads sidebar entries with, trimmed. */
    public static String strip(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§') { i++; continue; }
            if (Character.isSurrogate(c)) continue;
            sb.append(c == ' ' ? ' ' : c);
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    /** The colour code in effect at the first visible character of {@code raw}; 0 if none. */
    public static char colorAt(String raw) {
        char color = 0;
        if (raw == null) return 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§' && i + 1 < raw.length()) {
                char code = Character.toLowerCase(raw.charAt(++i));
                if (isColor(code)) color = code;
                else if (code == 'r') color = 0;
                continue;
            }
            if (!Character.isWhitespace(c) && !Character.isSurrogate(c)) return color;
        }
        return color;
    }

    /** The last colour code in {@code raw} (a team prefix ends on the colour names take); 0 if none. */
    public static char lastColor(String raw) {
        char color = 0;
        if (raw == null) return 0;
        for (int i = 0; i + 1 < raw.length(); i++) {
            if (raw.charAt(i) != '§') continue;
            char code = Character.toLowerCase(raw.charAt(++i));
            if (isColor(code)) color = code;
        }
        return color;
    }

    private static boolean isColor(char c) { return c >= '0' && c <= '9' || c >= 'a' && c <= 'f'; }

    /** The § code of a standard Bed Wars team name, for lines that carry no colour. */
    public static char teamColor(String name) {
        switch (name.toLowerCase(Locale.ROOT)) {
            case "red": return 'c';
            case "blue": return '9';
            case "green": return 'a';
            case "yellow": return 'e';
            case "aqua": case "cyan": return 'b';
            case "white": return 'f';
            case "pink": return 'd';
            case "gray": case "grey": return '8';
            default: return 0;
        }
    }

    /** A sidebar row (as drawn, § codes and all) as a team, or null if it isn't one. */
    public static TeamLine teamLine(String raw) {
        Matcher m = TEAM_LINE.matcher(strip(raw));
        if (!m.matches()) return null;
        String name = m.group(2), status = m.group(3);
        // without a team letter only a team's own name counts ("Kills: 5" is not a team)
        if (m.group(1) == null && teamColor(name) == 0) return null;
        char color = colorAt(raw);
        if (color == 0 || color == 'f' || color == '7') color = teamColor(name) != 0 ? teamColor(name) : color;
        State state;
        int players = 0;
        if (status.equals("✔") || status.equals("✓")) state = State.BED;
        else if (Character.isDigit(status.charAt(0))) {
            players = Integer.parseInt(status);
            state = players > 0 ? State.ALIVE : State.OUT;
        } else state = State.OUT;
        String letter = m.group(1) != null ? m.group(1) : name.substring(0, 1).toUpperCase(Locale.ROOT);
        return new TeamLine(color, letter, name, state, players, m.group(4) != null);
    }

    /** The upgrade or trap a team purchase line names, or null (shop items, other chat). */
    public static Upgrade upgrade(String plain) {
        Matcher m = PURCHASE.matcher(plain);
        if (!m.find()) return null;
        String item = m.group(2).trim();
        String l = item.toLowerCase(Locale.ROOT);
        if (l.contains("trap")) return new Upgrade("trap", item, true);
        String family = l.contains("sharpened swords") || l.startsWith("sharpness") ? "swords"
                : l.contains("reinforced armor") || l.startsWith("protection") ? "armor"
                : l.contains("maniac miner") || l.startsWith("haste") ? "miner"
                : l.contains("heal pool") ? "heal"
                : l.contains("dragon buff") ? "dragon"
                : l.contains("cushioned boots") || l.contains("feather falling") ? "boots"
                : l.endsWith("forge") ? "forge" : null;
        return family == null ? null : new Upgrade(family, item, false);
    }

    /**
     * For a "trap set off" line: the trap's name as written if one is named,
     * "" if the line names none (the oldest trap went), null if it isn't one.
     */
    public static String trapSetOff(String plain) {
        if (PURCHASE.matcher(plain).find() || !TRAP_SET_OFF.matcher(plain).find()) return null;
        String l = plain.toLowerCase(Locale.ROOT);
        for (String trap : new String[] {"it's a trap", "counter-offensive trap", "alarm trap", "miner fatigue trap",
                "blindness trap", "mining fatigue trap"}) {
            if (l.contains(trap)) return trap;
        }
        return "";
    }

    public static boolean gameStart(String plain) { return GAME_START.matcher(plain).find(); }

    public static boolean ownBedDestroyed(String plain) { return OWN_BED.matcher(plain).find(); }

    /** The team whose bed a destruction line names ("Red"), or null. Check {@link #ownBedDestroyed} first. */
    public static String teamBedDestroyed(String plain) {
        Matcher m = TEAM_BED.matcher(plain);
        return m.find() ? m.group(1) : null;
    }

    /** The victim of a death line, or null. Player chat ("Name: hi") never matches. */
    public static String deathVictim(String plain) {
        Matcher m = DEATH.matcher(plain);
        return m.find() && !plain.contains(":") ? m.group(1) : null;
    }

    /** The limit vanilla states ("Height limit for building is 256"), or 0. */
    public static int heightLimitNumber(String plain) {
        Matcher m = HEIGHT_NUMBER.matcher(plain);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** A refusal that names the height limit itself. */
    public static boolean heightLimitHit(String plain) { return HEIGHT_WORDS.matcher(plain).find(); }

    /** A generic "can't place blocks here", which might be the limit or a protected area. */
    public static boolean placeRefused(String plain) { return PLACE_REFUSED.matcher(plain).find(); }

    /** Throws on the first sample line that parses wrong. */
    public static void selfTest() {
        TeamLine t = teamLine("§cR §fRed: §a✔ §7YOU");
        check(t != null && t.color == 'c' && t.letter.equals("R") && t.state == State.BED && t.you, "hypixel own row");
        t = teamLine("§9B §fBlue: §a3");
        check(t != null && t.color == '9' && t.state == State.ALIVE && t.players == 3 && !t.you, "players left");
        t = teamLine("§aG §fGreen: §c✗");
        check(t != null && t.state == State.OUT, "eliminated");
        t = teamLine("§fYellow: §a✓");
        check(t != null && t.color == 'e' && t.letter.equals("Y"), "colourless 1058 row");
        check(teamLine("§fDiamond II in §a0:30") == null, "generator row");
        check(teamLine("§fKills: §a5") == null, "kills row");

        Upgrade u = upgrade("Notch purchased Reinforced Armor II");
        check(u != null && u.family.equals("armor") && u.display.equals("Reinforced Armor II"), "armor tier");
        u = upgrade("You purchased Sharpened Swords");
        check(u != null && u.family.equals("swords"), "swords");
        u = upgrade("Notch purchased It's a trap!");
        check(u != null && u.trap && u.display.equals("It's a trap!"), "trap purchase");
        check(upgrade("Notch purchased Maniac Miner I").family.equals("miner"), "miner");
        check(upgrade("You purchased Wool") == null && upgrade("You purchased Stone Sword") == null, "shop items");
        check("it's a trap".equals(trapSetOff("It's a trap! was set off!")), "trap set off by name");
        check("".equals(trapSetOff("TRAP TRIGGERED! Your trap has been set off")), "unnamed trap set off");
        check(trapSetOff("Notch purchased Alarm Trap") == null, "purchase is not a set-off");

        check(ownBedDestroyed(strip("§f§lBED DESTRUCTION > §7Your Bed was destroyed by §9Notch§7!")), "own bed");
        check("Red".equals(teamBedDestroyed("BED DESTRUCTION > Red Bed was destroyed by Notch!")), "team bed");
        check("Notch".equals(deathVictim("Notch was killed by Jeb. FINAL KILL!")), "death");
        check("Notch".equals(deathVictim("Notch fell into the void.")), "void death");
        check(deathVictim("Notch: was anyone here") == null, "chat is not a death");
        check(colorAt("§9Notch §7was killed by §cJeb§7.") == '9', "victim colour");
        check(lastColor("§c§lR §c") == 'c', "prefix colour");
        check(gameStart("Protect your bed and destroy the enemy beds."), "game start");

        check(heightLimitNumber("Height limit for building is 256") == 256, "vanilla limit");
        check(heightLimitHit("Build height limit reached!"), "height words");
        check(placeRefused("You can't place blocks here!") && !heightLimitHit("You can't place blocks here!"), "generic refusal");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("BedwarsParse: " + what);
    }
}
