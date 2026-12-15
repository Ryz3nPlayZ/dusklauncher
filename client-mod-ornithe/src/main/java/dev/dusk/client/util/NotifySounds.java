package dev.dusk.client.util;

import net.minecraft.client.Minecraft;

/**
 * The alert sounds Bed Wars notifications can pick from, by ChoiceSetting
 * label. HyBedWars' sound choices (GPL-3.0, TomekoYT).
 */
public final class NotifySounds {
    public static final String[] NAMES = {"Hypixel Ding", "Golem Hit", "Blaze Hit", "Anvil Land", "Horse Death",
            "Ghast Scream", "Guardian Floop", "Cat Meow", "Dog Bark"};
    private static final String[] IDS = {"random.orb", "mob.irongolem.hit", "mob.blaze.hit", "random.anvil_land",
            "mob.horse.death", "mob.ghast.scream", "mob.guardian.land.hit", "mob.cat.meow", "mob.wolf.bark"};

    private NotifySounds() {}

    /** Plays the sound at the player, as the server would (heard only by you). */
    public static void play(int index) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || index < 0 || index >= IDS.length) return;
        mc.player.playSound(IDS[index], 1f, 1f);
    }
}
