package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.util.AutoChat;

import java.util.regex.Pattern;

/**
 * Tipper: sends /tipall every 15 minutes while you are on Hypixel and hides
 * the tip replies. Behaviour of the Tipper mod (OSL-3.0); own code. The hidden
 * lines are HyChatter's tip patterns (GPL-3.0, TomekoYT).
 */
public class Tipper extends Module {
    private static Tipper instance;
    private static final long EVERY_MS = 15 * 60 * 1000L, FIRST_MS = 30 * 1000L;
    private static final Pattern TIP_SPAM = Pattern.compile("^\\s*(?:"
            + "You (?:tipped|\\(anonymously\\) tipped) (?:\\d+ players? in \\d+ (?:game|different games)!|\\w{1,16} in [^!]+!|\\d+ players?!)"
            + "|You were tipped by \\d+ players? in the last \\S+!"
            + "|You already tipped everyone that has boosters active, so there isn't anybody to be tipped right now!"
            + "|You've already tipped that person today in [^!]+! Try another user!"
            + "|You've already tipped someone in the past hour in [^!]+! Wait a bit and try again!"
            + "|That player is not online, try another user!"
            + "|No one has a network booster active right now! Try again later\\."
            + "|Slow down! You can only use /tip every few seconds\\."
            + "|\\n?➲ (?:\\w{1,16}(?: and (?:\\d+ others|1 other player))? activated .+? coins for this game!"
            + "|\\w{1,16}(?: and (?:\\d+ others|1 other player))? activated .+? coins for [^!]+"
            + "|Your game was boosted by (?:\\w{1,16}'s .+? coins Network Booster!|.+? coins Network Booster by \\w{1,16}(?: and (?:\\d+ others|1 other player))?!)"
            + "|Get free coins by clicking on this message)(?: Gain XP and coins by » CLICKING HERE! «)?"
            + "|✘ \\w{1,16}'s Network Booster expired!"
            + "|(?:➲ )?(?:Buy Network Boosters|Network Boosters are available) at https?://store\\.hypixel\\.net/?"
            + ")\\s*$", Pattern.DOTALL);

    private final BoolSetting hideReplies = add(new BoolSetting("hideReplies", "Hide tip and booster messages", true));

    private long nextTip;

    public Tipper() {
        super("tipper", "Tipper", Category.MISC, "On Hypixel: sends /tipall every 15 minutes for free coins and experience.");
        instance = this;
    }

    /** False hides a tip or booster line while Tipper is on. */
    public static boolean allows(String text) {
        Tipper m = instance;
        if (m == null || !m.enabled() || !m.hideReplies.get() || !HypixelTweaks.onHypixel()) return true;
        return !TIP_SPAM.matcher(text).matches();
    }

    @Override
    public void tick() {
        AutoChat.tick();
        long now = System.currentTimeMillis();
        if (!HypixelTweaks.onHypixel()) {
            // a short wait after each join, so the first tip doesn't land in the login burst
            nextTip = 0;
            return;
        }
        if (nextTip == 0) nextTip = now + FIRST_MS;
        if (now < nextTip) return;
        nextTip = now + EVERY_MS;
        AutoChat.send("/tipall", 0);
    }

    @Override
    protected void onEnable() {
        nextTip = 0;
    }
}
