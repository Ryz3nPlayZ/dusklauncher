package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.util.HypixelLocation;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The Bed Wars mode you're playing, by its in-game name ("Doubles",
 * "Rush 4v4v4v4"). HyBedWars' Game Mode HUD (GPL-3.0, TomekoYT).
 */
public class BedwarsGameMode extends TextHud {
    private static final Map<String, String> NAMES = new HashMap<String, String>();

    static {
        String[] n = {
                "EIGHT_ONE", "Solo", "EIGHT_TWO", "Doubles", "FOUR_THREE", "3v3v3v3", "FOUR_FOUR", "4v4v4v4", "TWO_FOUR", "4v4",
                "CASTLE", "Castle", "PRACTICE", "Practice", "TWO_ONE_DUELS", "Bed Wars Duel", "TWO_ONE_DUELS_RUSH", "Bed Rush Duel",
                "EIGHT_ONE_ONEBLOCK", "One Block", "EIGHT_ONE_RUSH", "Rush Solo", "EIGHT_TWO_RUSH", "Rush Doubles",
                "FOUR_FOUR_RUSH", "Rush 4v4v4v4", "EIGHT_ONE_ULTIMATE", "Ultimate Solo", "EIGHT_TWO_ULTIMATE", "Ultimate Doubles",
                "FOUR_FOUR_ULTIMATE", "Ultimate 4v4v4v4", "EIGHT_TWO_LUCKY", "Lucky Doubles", "FOUR_FOUR_LUCKY", "Lucky 4v4v4v4",
                "EIGHT_TWO_VOIDLESS", "Voidless Doubles", "FOUR_FOUR_VOIDLESS", "Voidless 4v4v4v4",
                "EIGHT_TWO_ARMED", "Armed Doubles", "FOUR_FOUR_ARMED", "Armed 4v4v4v4",
                "EIGHT_TWO_SWAP", "Swappage Doubles", "FOUR_FOUR_SWAP", "Swappage 4v4v4v4",
                "EIGHT_TWO_UNDERWORLD", "Underworld Doubles", "FOUR_FOUR_UNDERWORLD", "Underworld 4v4v4v4",
                "EIGHT_TWO_TOURNEY", "Doubles (Tournament)", "FOUR_FOUR_TOURNEY", "4v4v4v4 (Tournament)",
                "TWO_FOUR_TOURNEY", "4v4 (Tournament)", "LOBBY", "Lobby"};
        for (int i = 0; i < n.length; i += 2) NAMES.put(n[i], n[i + 1]);
    }

    private final BoolSetting prefix = add(new BoolSetting("prefix", "\"Mode:\" prefix", true), "Text");

    public BedwarsGameMode() {
        super("bedwarsgamemode", "Bed Wars Mode", "The Bed Wars mode you're playing.");
        setPosition(5, 183);
    }

    /** "BEDWARS_FOUR_FOUR_RUSH" as Hypixel names it in menus; unknown modes are title-cased. */
    public static String name(String mode) {
        String key = mode.toUpperCase(Locale.ROOT).replaceFirst("^BEDWARS_", "");
        String known = NAMES.get(key);
        if (known != null) return known;
        StringBuilder out = new StringBuilder();
        for (String w : key.split("_")) {
            if (w.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(w.charAt(0)).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return out.toString();
    }

    @Override
    protected String text(HudContext ctx) {
        String mode = HypixelLocation.inBedwars() ? HypixelLocation.mode() : null;
        return mode == null ? null : (prefix.get() ? "Mode: " : "") + name(mode);
    }

    @Override
    protected String sample() { return (prefix.get() ? "Mode: " : "") + "4v4v4v4"; }
}
