package dev.dusk.client.compat;

import java.util.Set;

/**
 * Which version-bound modules this game version carries, by module id.
 * 1.21.11+ has them all; the older layers list the ones ported to them.
 */
public final class Features {
    private Features() {}

    private static final Set<String> PORTED = Set.of(
            "fogcontrol", "timechanger", "weatherchanger", "damagetint", "hitbox", "nametags", "glintcolor", "itemphysics", "particles", "customskies", "blockhighlight",
            "lowfire", "nopumpkinblur", "hideworldborder", "nonightvision", "gamemodeswitcher", "itemscale", "boatmap",
            "scoreboard", "bossbar", "tabping", "backgroundfps", "cooldowns", "chatcopy", "totemtweaks", "shieldtweaks", "colorsaturation", "fancythirdperson", "emotes");

    public static boolean has(String id) {
        return PORTED.contains(id);
    }
}
