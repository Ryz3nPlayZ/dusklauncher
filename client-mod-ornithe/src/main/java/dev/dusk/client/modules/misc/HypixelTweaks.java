package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.module.setting.TextSetting;
import dev.dusk.client.util.AutoChat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.ServerListEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hypixel quality of life, from how AutoGG, HyChatter and ChatBlock behave
 * (no code taken): says gg once when a game ends (and gl as one starts), and
 * drops the lines that flood Hypixel chat. Only acts while you are on
 * Hypixel, and only sends what Hypixel's rules allow (one chat line per game).
 * Lines are matched on their plain text; the spam patterns are best guesses
 * at Hypixel's wording and kept narrow, so a miss shows the line rather than
 * hiding a real message.
 */
public class HypixelTweaks extends Module {
    private static HypixelTweaks instance;

    /** End-of-game summary lines across Hypixel's minigames, matched on the plain text. */
    private static final Pattern GAME_END = Pattern.compile(
            "^\\s*(1st Killer - |1st Place - |Winner: |Winners: |Winning Team ?[-:] |Winner #1 |1st - |Top Survivors).*");
    private static final Pattern GAME_START = Pattern.compile("^The game starts in 1 second!$");
    private static final Pattern LOBBY_JOIN = Pattern.compile(".*(joined the lobby!|spooked into the lobby!|sled into the lobby!|slid into the lobby!).*");
    /** "[MVP+] Name: gg" and the like; the part before ": " is checked for your own name. */
    private static final Pattern OTHERS_GG = Pattern.compile(
            "^(.{1,64}?): (gg|gl|glhf|gl hf|gg wp|ggwp|good game|good luck|gf)[!. ]*$", Pattern.CASE_INSENSITIVE);
    /** HyChatter's casual-event endings (GPL-3.0, TomekoYT). */
    private static final Pattern CASUAL_END = Pattern.compile("^(?:MINOR EVENT! .+ in .+ ended"
            + "|DRAGON EGG OVER! Earned [\\d,]+XP [\\d,]g clicking the egg \\d+ times|GIANT CAKE! Event ended! Cake's gone!"
            + "|PIT EVENT ENDED: .+ \\[INFO])$");
    private static final int SEND_DELAY_MS = 1000, SEND_COOLDOWN_MS = 10_000;
    private static final Random RANDOM = new Random();

    private final BoolSetting autoGg = add(new BoolSetting("autoGg", "Auto GG", true), "Chat");
    private final TextSetting ggMessage = add(new TextSetting("ggMessage", "GG message", "gg", 32), "Chat");
    // HyChatter's Auto GG extras (GPL-3.0, TomekoYT)
    private final IntSetting ggDelay = add(new IntSetting("ggDelay", "GG delay", 1, 0, 5, 1, "s"), "Chat");
    private final TextSetting ggSecond = add(new TextSetting("ggSecond", "Second GG message (blank = none)", "", 64), "Chat");
    private final IntSetting ggSecondDelay = add(new IntSetting("ggSecondDelay", "Second message delay", 1, 0, 5, 1, "s"), "Chat");
    private final BoolSetting ggRandomCase = add(new BoolSetting("ggRandomCase", "Random casing", false), "Chat");
    private final BoolSetting ggCasual = add(new BoolSetting("ggCasual", "GG after casual events too", false), "Chat");
    private final BoolSetting autoGl = add(new BoolSetting("autoGl", "Auto GL at game start", false), "Chat");
    private final TextSetting glMessage = add(new TextSetting("glMessage", "GL message", "gl", 32), "Chat");
    private final BoolSetting hideLobbyJoins = add(new BoolSetting("hideLobbyJoins", "Hide lobby join messages", true), "Chat");
    private final BoolSetting hideOthersGg = add(new BoolSetting("hideOthersGg", "Hide other players' gg/gl", false), "Chat");

    private final List<Spam> spam = new ArrayList<>();

    private record Spam(BoolSetting on, Pattern pattern) {}

    private long lastSent;

    public HypixelTweaks() {
        super("hypixel", "Hypixel Tweaks", Category.MISC,
                "On Hypixel: says gg when a game ends and hides the lobby join spam.");
        instance = this;
        spam("hideTips", "Tip messages",
                "^(You tipped .+|You were tipped by .+|You already tipped everyone.+|You've already tipped .+)$");
        spam("hideKarma", "+Karma", "^\\+[\\d,]+ Karma!$");
        spam("hideCoins", "+coins", "^\\+[\\d,]+ coins!.*");
        spam("hideWatchdog", "Watchdog announcements",
                "^(\\[WATCHDOG ANNOUNCEMENT\\]|Watchdog has banned [\\d,]+ players? in the last 7 days\\."
                        + "|Staff have banned an additional [\\d,]+ in the last 7 days\\."
                        + "|Blacklisted modifications are a bannable offense!)$");
        spam("hideTicketMachine", "Ticket Machine", "^.+ the Ticket Machine!$");
        spam("hideSoulWell", "Soul Well", "^.+ has found .+ in the Soul Well!$");
        spam("hideMysteryBox", "Mystery Box", "^(.+ found (a|an) .+ Mystery Box!|\\[Mystery Box\\] .+)$");
        spam("hideAfkStatus", "\"You are now online/AFK\"", "^You are (now |no longer )?(AFK|online)([.!].*)?$");
        spam("hideGameTips", "Game tips", "^(\\[TIP\\]|TIP:|Tip:) .+");
        spam("hideSeasonal", "Seasonal collectibles", "^(YAY! )?You (found|collected) (a|an) .+[!.] ?[\\[(]\\d+/\\d+[\\])]$");
        spam("hideReplay", "\"Game recorded\" replay notice", "^This game has been recorded\\. Click here to watch the Replay!$");
    }

    private void spam(String id, String name, String regex) {
        spam.add(new Spam(add(new BoolSetting(id, name, false), "Hide spam"), Pattern.compile(regex)));
    }

    public static boolean onHypixel() {
        ServerListEntry server = Minecraft.getInstance().getCurrentServerEntry();
        if (server == null || server.ip == null) return false;
        String ip = server.ip.toLowerCase(Locale.ROOT);
        int colon = ip.lastIndexOf(':');
        if (colon > 0) ip = ip.substring(0, colon);
        return ip.equals("hypixel.net") || ip.endsWith(".hypixel.net");
    }

    /** Called with each incoming chat line as plain text; false hides it. */
    public static boolean allows(String text) {
        HypixelTweaks m = instance;
        if (m == null || !m.enabled() || !onHypixel()) return true;
        if (m.hideLobbyJoins.get() && LOBBY_JOIN.matcher(text).matches()) return false;
        for (Spam s : m.spam) if (s.on().get() && s.pattern().matcher(text).matches()) return false;
        if (m.hideOthersGg.get()) {
            Matcher gg = OTHERS_GG.matcher(text);
            String own = Minecraft.getInstance().getSession().getUsername();
            if (gg.matches() && !gg.group(1).toLowerCase(Locale.ROOT).contains(own.toLowerCase(Locale.ROOT))) return false;
        }
        boolean ended = GAME_END.matcher(text).matches() || (m.ggCasual.get() && CASUAL_END.matcher(text).matches());
        if (m.autoGg.get() && ended) {
            if (m.queue(m.ggMessage.get(), m.ggDelay.get() * 1000L) && !m.ggSecond.get().isBlank()) {
                AutoChat.send("/ac " + m.casing(m.ggSecond.get()), (m.ggDelay.get() + m.ggSecondDelay.get()) * 1000L);
            }
        } else if (m.autoGl.get() && GAME_START.matcher(text).matches()) m.queue(m.glMessage.get(), SEND_DELAY_MS);
        return true;
    }

    /** Queues one /ac line unless one went out in the last few seconds; true when queued. */
    private boolean queue(String message, long delayMs) {
        long now = System.currentTimeMillis();
        if (message.isBlank() || now - lastSent <= SEND_COOLDOWN_MS) return false;
        lastSent = now;
        // /ac reaches everyone in the game even from party or guild chat
        AutoChat.send("/ac " + casing(message), delayMs);
        return true;
    }

    private String casing(String s) {
        if (!ggRandomCase.get()) return s.trim();
        StringBuilder b = new StringBuilder();
        for (char c : s.trim().toCharArray()) b.append(RANDOM.nextBoolean() ? Character.toUpperCase(c) : Character.toLowerCase(c));
        return b.toString();
    }

    @Override
    public void tick() {
        AutoChat.tick();
    }
}
