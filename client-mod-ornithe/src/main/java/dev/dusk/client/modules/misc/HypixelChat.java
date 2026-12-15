package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.module.setting.TextSetting;
import dev.dusk.client.util.AutoChat;
import dev.dusk.client.waypoints.ChatWaypoints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Formatting;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hypixel chat helpers ported from HyChatter (GPL-3.0, TomekoYT): Auto WB,
 * friend and party-warp auto accept, Limbo AFK reply, party chat swapper,
 * kick notice, guild broadcasts and welcomes, Thank Watchdog, /play and
 * name tab completion, shout and chat cooldown blockers, /sendcoords with
 * clickable coords and temporary waypoints, Farm Hunt taunt waypoints, and
 * HyChatter's hiders that Hypixel Tweaks lacks. Everything it sends goes
 * through {@link AutoChat}, only on Hypixel. HyChatter reads the lobby and
 * game from Hypixel's Mod API; here Limbo comes from its chat lines and the
 * game from the sidebar title.
 */
public class HypixelChat extends Module {
    private static HypixelChat instance;
    private static final Random RANDOM = new Random();

    private static final Pattern CONNECTION = Pattern.compile("^(Friend|Guild) > (\\w{1,16}) (joined|left)\\.$");
    private static final Pattern FRIEND_REQUEST = Pattern.compile("(?m)^\\s*Friend request from (?:\\[.+?] )?(\\w{1,16})");
    private static final String WARP_CONFIRM = "Some players are still in-game, run the command again to confirm warp!";
    private static final Pattern PRIVATE_MESSAGE = Pattern.compile("^From (?:\\[.+?] )?(\\w{1,16}): .+$");
    private static final Pattern PARTY_LEFT = Pattern.compile("^(?:You have been kicked from the party by (?:\\[.+] )?\\w{1,16}"
            + "|(?:\\[.+] )?\\w{1,16} has disbanded the party!|You left the party\\.)$");
    private static final Pattern PARTY_JOINED = Pattern.compile("^(?:You have joined (?:\\[.+] )?(?:.*)|Party Members(?:\\[.+] )?\\w{1,100}"
            + "|(?:\\[.+] )?\\w{1,100} joined the(?:.*) party(?:.*))$");
    private static final Pattern CHANNEL_NOTICE = Pattern.compile("^You are now in the (ALL|GUILD|OFFICER) channel$");
    private static final Pattern ACHIEVEMENT = Pattern.compile(">> {3}Achievement Unlocked: (.+?) {3}<<");
    private static final Pattern LEVEL_UP = Pattern.compile("You are now Hypixel Level (\\d+)!");
    private static final Pattern GUILD_JOIN = Pattern.compile("^(?:\\[.*] )?(\\S{1,16}) joined the guild!$");
    private static final Pattern COORDS = Pattern.compile("^(?:\\w+\\s*>\\s*)?(?:[^:\\s]+\\s+)*(?:<(?<owner1>\\w+)>|(?<owner2>\\w+):)"
            + "\\s*x:\\s*(?<x>-?\\d+),\\s*y:\\s*(?<y>-?\\d+),\\s*z:\\s*(?<z>-?\\d+)(?:\\s*(?:\\|\\s*)?(?<text>.*))?$");
    /** Sender of a player chat line, for name completion. */
    private static final Pattern SENDER = Pattern.compile(
            "^(?:(?:Party|Guild|Officer) > |From |To )?(?:\\[[^\\]]+] )*(\\w{3,16})(?: \\[[^\\]]+])?: ");
    private static final Pattern ADS = Pattern.compile("(?i)/?(?:party join|join party|p join|party me|duel me|guild join|join guild|g join) \\w{1,16}"
            + "|/(?:visit|ah|duel \\w{1,16})|youtube\\.com|youtu\\.be|twitch\\.tv|ttv/|discord\\.gg|my ah|my smp"
            + "|lowballing|lowbaling|lowvaling|lowvaluing|lowballer");
    private static final Pattern BEGGING = Pattern.compile("(?i)(?!.+: )([^\\[](vip|mvp|mpv|vpi|\\+\\+)|(please|pls|plz|rank ?up|rank ?upgrade)"
            + "|(buy|upgrade|gift|give) (rank|me)|(gifting|gifters)|( beg |begging|beggers))");
    private static final Pattern BEDWARS_AD = Pattern.compile("(?!.+: )(([1-8]/[1-8]|[1-8]v[1-8]|[2-8]s)|(any|rbw|ranked))");
    private static final String DISCORD_WARNING = "Please be mindful of Discord links in chat as they may pose a security risk";
    private static final String[] PLAY_IDS = {
            "bedwars_eight_one", "bedwars_eight_two", "bedwars_four_three", "bedwars_four_four", "bedwars_two_four",
            "bedwars_castle", "bedwars_practice", "solo_normal", "solo_insane", "teams_normal", "teams_insane",
            "ranked_normal", "mega_normal", "mega_doubles", "duels_classic_duel", "duels_sw_duel", "duels_uhc_duel",
            "duels_op_duel", "duels_bridge_duel", "duels_bridge_doubles", "duels_bridge_threes", "duels_bridge_four",
            "duels_sumo_duel", "duels_bowspleef_duel", "duels_bow_duel", "duels_combo_duel", "duels_potion_duel",
            "duels_blitz_duel", "duels_mw_duel", "duels_boxing_duel", "duels_parkour_eight", "duels_bedwars_two_one",
            "murder_classic", "murder_double_up", "murder_assassins", "murder_infection", "tnt_tntrun", "tnt_pvprun",
            "tnt_bowspleef", "tnt_tntag", "tnt_capture", "arcade_hole_in_the_wall", "arcade_party_games_1",
            "arcade_farm_hunt", "arcade_hide_and_seek_prop_hunt", "arcade_hide_and_seek_party_pooper", "arcade_soccer",
            "arcade_zombies_dead_end", "arcade_zombies_bad_blood", "arcade_zombies_alien_arcadium", "arcade_mini_walls",
            "arcade_throw_out", "arcade_dragon_wars", "arcade_bounty_hunters", "arcade_creeper_attack",
            "arcade_ender_spleef", "arcade_starwars", "arcade_pixel_painters", "arcade_pixel_party", "arcade_dropper",
            "uhc_solo", "uhc_teams", "speed_solo_normal", "speed_team_normal", "blitz_solo_normal", "blitz_teams_normal",
            "mw_standard", "mw_face_off", "super_smash_solo_normal", "super_smash_2v2_normal", "super_smash_teams_normal",
            "wool_wool_wars_two_four", "build_battle_solo_normal", "build_battle_teams_normal", "build_battle_solo_pro",
            "build_battle_guess_the_build", "pit", "tnt_wizards", "vampirez", "walls", "quake_solo", "quake_teams",
            "paintball", "arena_1v1", "arena_2v2", "arena_4v4", "mcgo_normal", "mcgo_deathmatch",
            "warlords_ctf_mini", "warlords_domination", "warlords_team_deathmatch"};

    // Auto replies
    private final BoolSetting autoWb = add(new BoolSetting("autoWb", "Auto WB", false), "Auto WB");
    private final BoolSetting wbFriends = add(new BoolSetting("wbFriends", "Welcome back friends", true), "Auto WB");
    private final BoolSetting wbGuild = add(new BoolSetting("wbGuild", "Welcome back guild members", true), "Auto WB");
    private final ChoiceSetting wbMode = add(new ChoiceSetting("wbMode", "Mode", "Message", "Message", "Random Message", "/boop", "/boo"), "Auto WB");
    private final IntSetting wbDelay = add(new IntSetting("wbDelay", "Delay", 2, 0, 10, 1, "s"), "Auto WB");
    private final TextSetting wbMessage = add(new TextSetting("wbMessage", "Message (%player% = name)", "Welcome Back!", 100), "Auto WB");
    private final TextSetting wbRandom = add(new TextSetting("wbRandom", "Random messages (| between)",
            "Welcome Back!|Welcome back... General %player%|WB!|Greetings! %player%|Welcome Back! <3", 256), "Auto WB");

    private final BoolSetting autoFriend = add(new BoolSetting("autoFriend", "Auto accept friend requests", false), "Auto replies");
    private final BoolSetting autoWarp = add(new BoolSetting("autoWarp", "Auto confirm party warp", false), "Auto replies");
    private final BoolSetting afkReply = add(new BoolSetting("afkReply", "AFK reply in Limbo", false), "Auto replies");
    private final TextSetting afkMessage = add(new TextSetting("afkMessage", "AFK reply", "Hey %player%, I am currently AFK!", 100), "Auto replies");
    private final BoolSetting kickNotify = add(new BoolSetting("kickNotify", "Tell party when kicked", false), "Auto replies");
    private final BoolSetting kickCaps = add(new BoolSetting("kickCaps", "Kick notice in caps", false), "Auto replies");
    private final BoolSetting thankWatchdog = add(new BoolSetting("thankWatchdog", "Thank Watchdog", false), "Auto replies");

    private final BoolSetting swapper = add(new BoolSetting("partySwapper", "Party chat swapper", false), "Party chat swapper");
    private final ChoiceSetting returnChannel = add(new ChoiceSetting("returnChannel", "Channel after leaving", "ALL", "ALL", "GUILD", "OFFICER"), "Party chat swapper");
    private final BoolSetting hideChannelNotice = add(new BoolSetting("hideChannelNotice", "Hide \"You are now in the ALL channel\"", true), "Party chat swapper");

    private final BoolSetting broadcastAchievements = add(new BoolSetting("broadcastAchievements", "Tell guild about achievements", false), "Guild");
    private final BoolSetting broadcastLevel = add(new BoolSetting("broadcastLevel", "Tell guild about level ups", false), "Guild");
    private final BoolSetting guildWelcome = add(new BoolSetting("guildWelcome", "Welcome new guild members", false), "Guild");
    private final IntSetting guildWelcomeDelay = add(new IntSetting("guildWelcomeDelay", "Delay", 2, 0, 10, 1, "s"), "Guild");
    private final TextSetting guildWelcomeText = add(new TextSetting("guildWelcomeText", "Message (%player% = name)", "Welcome to the guild %player%!", 100), "Guild");
    private final BoolSetting guildWelcomeRandom = add(new BoolSetting("guildWelcomeRandom", "Use random messages", false), "Guild");
    private final TextSetting guildWelcomeList = add(new TextSetting("guildWelcomeList", "Random messages (| between)",
            "Welcome to the guild %player%!|Welcome aboard %player%!|Greetings, %player%!|Glad to have you here %player%!"
                    + "|Welcome to the family %player%!|Hey %player%, welcome!|Nice to have you with us %player%!"
                    + "|Welcome, %player%!|Enjoy your stay %player%!|Welcome to the guild <3 %player%!", 400), "Guild");

    private final BoolSetting playComplete = add(new BoolSetting("playComplete", "Tab complete /play modes", true), "Tab complete");
    private final BoolSetting nameComplete = add(new BoolSetting("nameComplete", "Tab complete names seen in chat", true), "Tab complete");

    private final BoolSetting shoutBlocker = add(new BoolSetting("shoutBlocker", "Block /shout while on cooldown", false), "Cooldowns");
    private final BoolSetting chatCooldownBlocker = add(new BoolSetting("chatCooldownBlocker", "Block chat during the no-rank cooldown", false), "Cooldowns");

    private final BoolSetting coordsWaypoints = add(new BoolSetting("coordsWaypoints", "Waypoints from coords in chat", true), "Coords");
    private final IntSetting coordsSeconds = add(new IntSetting("coordsSeconds", "Coords waypoint time", 60, 10, 300, 10, "s"), "Coords");
    private final ChoiceSetting sendCoordsMode = add(new ChoiceSetting("sendCoordsMode", "/sendcoords default chat", "All", "All", "Party", "Guild"), "Coords");
    private final BoolSetting tauntWaypoints = add(new BoolSetting("tauntWaypoints", "Farm Hunt taunt waypoints", true), "Coords");

    private final BoolSetting hideGuildMotd = add(new BoolSetting("hideGuildMotd", "Guild message of the day", false), "Hide");
    private final BoolSetting hideAds = add(new BoolSetting("hideAds", "Player ads and rank begging", false), "Hide");
    private final BoolSetting hideBedwarsAds = add(new BoolSetting("hideBedwarsAds", "Bed Wars party ads", false), "Hide");
    private final BoolSetting hideDiscordWarning = add(new BoolSetting("hideDiscordWarning", "Discord link warning", false), "Hide");
    private final List<Hider> hiders = new ArrayList<>();

    private record Hider(BoolSetting on, Pattern pattern) {}

    private final Set<String> seenNames = new LinkedHashSet<>();
    private final Map<String, Long> afkReplied = new HashMap<>();
    private ClientWorld world;
    private boolean inLimbo, inMotd;
    private Boolean ranked;
    private long swappedAt, lastWarpConfirm, lastKickNotice, lastWatchdog, lastPlainChat, shoutReadyAt;
    private String pendingShout;

    public HypixelChat() {
        super("hypixelchat", "Hypixel Chat", Category.MISC,
                "On Hypixel: Auto WB, auto accepts, party chat swapper, /sendcoords, tab completion and more chat hiders.");
        instance = this;
        hide("hideConnections", "Friend/guild joined and left", "(?:Friend|Guild) > \\w{1,16} (?:joined|left)\\.");
        hide("hideGameAnnouncements", "\"Game available to join\"",
                "➤ A (?:.+ game is available to join|game of .+ is (?:available to join|starting in .+ seconds))! CLICK HERE to join!");
        hide("hideRankGifting", "Rank gift totals", "They have gifted \\d+ (?:rank|ranks) so far!");
        hide("hideSimulator", "Event egg/gift/candy finds",
                "You found (?:an egg|a gift|a candy)! .\\d{1,3} total.|\\W{0,3}\\w*\\S{0,3}\\s?\\w{1,16} has reached \\d{2,3} (?:gifts|eggs|candy)!");
        hide("hideServerConnected", "\"Sending you to...\"", "You are currently connected to server \\S+|Sending you to \\S+!?"
                + "|Sending to server \\S+|SERVER FOUND! Sending to \\S+!|Warping you to your SkyBlock island\\.{3}|Warping\\.{3}"
                + "|Sending a visit request\\.{3}|Finding player\\.{3}|Request join for (?:Hub|Dungeon Hub) (?:.{2,4} \\S+|\\S+)"
                + "|Found an in-progress .+ game! Teleporting you to \\S+|Returning you to the lobby!|Teleporting you to suspect");
        hide("hideEarned", "Earned coins and experience", "\\W\\d+ .* Experience.*|\\W\\d+ Soul.*|\\W\\d+ coins.*|\\W\\d+ gold.*"
                + "|.*\\W\\d+ Event EXP.*|\\W\\d+ tokens.*|You earned \\d+ GEXP from playing.+!|.+ just earned .+ as a Guild Level Reward!"
                + "|YOU GOT LUCKY!You will receive DOUBLE EXP this game!");
        hide("hideOnlineStatus", "Online status reminder", "REMINDER: Your Online Status is currently set to (?:Appear Offline|Busy|Away)");
        hide("hideHyGameTips", "Game rules and hints", "If you get disconnected use /rejoin to join back in the game\\."
                + "|You may use /mmreport <skin name> to chat report in this mode!|Teaming with the .+ is not allowed!|Teaming is not allowed.+"
                + "|Cross Teaming / Teaming with other teams is not allowed!|Cross-teaming is not allowed! Report cross-teamers using /report\\."
                + "|Cages opened! FIGHT!|Queued! Use the bed to return to lobby!|Queued! Use the bed to cancel!"
                + "|You can use /ic <message> to communicate with your fellow infected!|To leave .+, type /lobby"
                + "|Consider sharing some of your resources with your team mates by clicking the Banker NPC at your base\\."
                + "|You didn't pick up any more \\S+ because you have too much on you!"
                + "|As a Spectator, you can talk in chat with fellow Spectators\\.|Contents of .+ Ender Chest have been dropped into their fountain\\."
                + "|Alive players cannot see dead players' chat\\.|The game has started!|You have 15s to spread out before it starts!"
                + "|You will respawn next round!|Jumping before dropping can sometimes give you an advantage!"
                + "|You can skip the level if you fail too many times on easy or medium difficulties!|DROP!|Reset location!"
                + "|Dropper is currently in the Prototype Lobby, please report bugs at https://hypixel\\.net/bugs!"
                + "|Atlas verdict submitted! Thank you :\\)|You can activate bridge building by left clicking with wool in your hand!");
        hide("hideStatsLink", "\"Click to view the stats\"", "Click to view the stats of your .* game!");
        hide("hideTicketAnnouncer", "Ticket finds", "(?!You )\\w{1,16} has found an? .+");
        hide("hideLobbyFishing", "Lobby fishing catches", "(?:\\[\\S+] )?(?!You )\\w{1,16} caught .+");
        hide("hideHotPotato", "Hot potato deaths", "\\w{1,16} burnt to a crisp due to a hot potato!");
        hide("hideDuelsNoStats", "Duels \"stats did not change\"", "Your stats did not change because you /duel'ed your opponent!"
                + "|Your stats did not change because you dueled someone in your party!|No stats will be affected in this round!");
        hide("hideHypeLimit", "Hype limit reminder", "(?s)➤ You have reached your Hype limit!.*");
        hide("hideOwnGoal", "Bridge own goal", "You just jumped through your own goal, enjoy the void death! :\\)");
        hide("hideCurseOfSpam", "Curse of Spam", "KALI HAS STRIKEN YOU WITH THE CURSE OF SPAM");
        hide("hideBlockTrail", "Duels block trail notice", "Your block trail aura is disabled in this mode!");
        hide("hideSkyblockWelcome", "SkyBlock welcome", "Welcome to Hypixel SkyBlock!");
        hide("hideQuests", "Quest auto-activations", "Automatically activated:.*");
    }

    private void hide(String id, String name, String regex) {
        hiders.add(new Hider(add(new BoolSetting(id, name, false), "Hide"), Pattern.compile("^\\s*(?:" + regex + ")\\s*$")));
    }

    private static HypixelChat active() {
        HypixelChat m = instance;
        return m != null && m.enabled() && HypixelTweaks.onHypixel() ? m : null;
    }

    /** Each incoming chat line as plain text; false hides it. Never throws. */
    public static boolean allows(String text) {
        HypixelChat m = active();
        if (m == null) return true;
        try {
            return m.handle(text);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private boolean handle(String text) {
        long now = System.currentTimeMillis();
        String own = Minecraft.getInstance().getSession().getUsername();
        rememberSender(text, own);

        if (pendingShout != null && text.contains(pendingShout)) {
            shoutReadyAt = now + shoutCooldown() * 1000L;
            pendingShout = null;
        }
        if (text.equals("You can't shout until the game has started!") || text.equals("You can't use /shout before the game has started.")
                || text.equals("You can't use /shout after the game has finished.") || text.equals("You are not allowed to use commands as a spectator!")) {
            shoutReadyAt = 0;
        }
        if (text.equals("You were spawned in Limbo.") || text.startsWith("You are AFK. Move around")) inLimbo = true;

        if (text.startsWith("A kick")) {
            inLimbo = true;
            if (kickNotify.get() && now - lastKickNotice > 30_000) {
                lastKickNotice = now;
                AutoChat.send(kickCaps.get() ? "/pc REQUEUE, I'VE BEEN KICKED!" : "/pc ---------I've been kicked, please requeue!---------", 500);
            }
        }

        Matcher c = CONNECTION.matcher(text);
        if (c.matches() && c.group(3).equals("joined") && autoWb.get() && !c.group(2).equalsIgnoreCase(own)) {
            boolean guild = c.group(1).equals("Guild");
            if (guild ? wbGuild.get() : wbFriends.get()) welcomeBack(c.group(2), guild);
        }

        if (autoFriend.get() && text.contains("[ACCEPT]")) {
            Matcher f = FRIEND_REQUEST.matcher(text);
            if (f.find()) AutoChat.send("/friend accept " + f.group(1), 1000);
        }

        if (text.equals(WARP_CONFIRM) && autoWarp.get()) {
            if (now - lastWarpConfirm > 10_000) {
                lastWarpConfirm = now;
                AutoChat.send("/p warp", 1500);
            }
            return false;
        }

        if (afkReply.get() && inLimbo) {
            Matcher pm = PRIVATE_MESSAGE.matcher(text);
            if (pm.matches()) {
                String who = pm.group(1);
                Long last = afkReplied.get(who.toLowerCase(Locale.ROOT));
                // one reply a minute per player, so two auto-repliers can't ping-pong
                if (last == null || now - last > 60_000) {
                    afkReplied.put(who.toLowerCase(Locale.ROOT), now);
                    AutoChat.send("/msg " + who + " " + afkMessage.get().replace("%player%", who), 500);
                }
            }
        }

        if (swapper.get()) {
            if (PARTY_LEFT.matcher(text).matches()) {
                swappedAt = now;
                AutoChat.send("/chat " + (returnChannel.is("GUILD") ? "g" : returnChannel.is("OFFICER") ? "o" : "a"), 0);
            } else if (PARTY_JOINED.matcher(text).matches()) {
                swappedAt = now;
                AutoChat.send("/chat p", 0);
            }
            if (now - swappedAt < 20_000) {
                if (text.equals("You're already in this channel!")) return false;
                if (hideChannelNotice.get() && CHANNEL_NOTICE.matcher(text).matches()) return false;
            }
        }

        if (broadcastAchievements.get() && !text.contains(": ")) {
            Matcher a = ACHIEVEMENT.matcher(text);
            if (a.find()) AutoChat.send("/gc Achievement unlocked! I unlocked the " + a.group(1) + " achievement!", 1000);
        }
        if (broadcastLevel.get() && !text.contains(": ")) {
            Matcher l = LEVEL_UP.matcher(text);
            if (l.find()) AutoChat.send("/gc Level up! I am now Hypixel Level " + l.group(1) + "!", 1000);
        }
        if (guildWelcome.get()) {
            Matcher g = GUILD_JOIN.matcher(text);
            if (g.matches() && !g.group(1).equalsIgnoreCase(own)) {
                String msg = guildWelcomeRandom.get() ? pick(guildWelcomeList.get()) : guildWelcomeText.get();
                AutoChat.send("/gc " + msg.replace("%player%", g.group(1)), guildWelcomeDelay.get() * 1000L);
            }
        }
        if (thankWatchdog.get() && (text.contains("[WATCHDOG ANNOUNCEMENT]") || text.startsWith("A player has been removed from your"))
                && now - lastWatchdog > 60_000) {
            lastWatchdog = now;
            AutoChat.send("/ac Thanks Watchdog!", 1000);
        }

        if (tauntWaypoints.get()) taunt(text);

        if (hideGuildMotd.get()) {
            if (text.contains("Guild: Message Of The Day")) inMotd = true;
            if (inMotd) {
                if (!text.isEmpty() && text.chars().allMatch(ch -> ch == '-')) inMotd = false;
                return false;
            }
        }
        if (playerLine(text, own)) {
            if (hideAds.get() && ADS.matcher(text).find() && BEGGING.matcher(text).find()) return false;
            if (hideBedwarsAds.get() && sidebar().contains("BED WARS") && !text.startsWith("Party >") && !text.startsWith("P >")
                    && !text.startsWith("Guild >") && !text.startsWith("G >") && !text.startsWith("From ")
                    && !text.startsWith("To ") && !text.startsWith("PM") && BEDWARS_AD.matcher(text).find()) return false;
        }
        for (Hider h : hiders) if (h.on().get() && h.pattern().matcher(text).matches()) return false;
        return true;
    }

    private static boolean playerLine(String text, String own) {
        boolean separator = (text.startsWith("-") && text.endsWith("-")) || (text.startsWith("▬") && text.endsWith("▬"))
                || (text.startsWith("≡") && text.endsWith("≡"));
        return !separator && text.contains(": ") && !text.toLowerCase(Locale.ROOT).contains(own.toLowerCase(Locale.ROOT));
    }

    private void welcomeBack(String player, boolean guild) {
        long delay = wbDelay.get() * 1000L;
        if (wbMode.is("/boop")) AutoChat.send("/boop " + player, delay);
        else if (wbMode.is("/boo")) AutoChat.send("/boo " + player, delay);
        else {
            String msg = (wbMode.is("Random Message") ? pick(wbRandom.get()) : wbMessage.get()).replace("%player%", player);
            AutoChat.send(guild ? "/gc " + msg : "/msg " + player + " " + msg, delay);
        }
    }

    private static String pick(String list) {
        List<String> options = new ArrayList<>();
        for (String s : list.split("\\|")) if (!s.isBlank()) options.add(s.trim());
        return options.isEmpty() ? "" : options.get(RANDOM.nextInt(options.size()));
    }

    private void rememberSender(String text, String own) {
        Matcher s = SENDER.matcher(text);
        String name = s.find() ? s.group(1) : null;
        Matcher c = CONNECTION.matcher(text);
        if (c.matches()) name = c.group(2);
        if (name == null) return;
        if (name.equalsIgnoreCase(own)) {
            // own line in public chat (not party/guild/PM): a [RANK] before the name means no chat cooldown
            String q = Pattern.quote(name);
            if (text.matches("^(?:\\[[^\\]]+] )*" + q + ": .*")) ranked = text.matches("^(?:\\[\\d+.?] )?\\[[A-Z+]+] " + q + ": .*");
            return;
        }
        seenNames.remove(name);
        seenNames.add(name);
        if (seenNames.size() > 300) seenNames.remove(seenNames.iterator().next());
    }

    // Farm Hunt: "A Chicken taunted from 12 blocks away! They are around: (10, -4)."
    private void taunt(String text) {
        String[] w = text.split(" ");
        if (w.length != 12 || !(w[0].equals("A") || w[0].equals("An")) || !w[3].equals("from") || !w[5].equals("blocks")
                || !w[6].equals("away!") || !w[7].equals("They") || !w[8].equals("are") || !w[9].equals("around:")
                || w[10].length() < 3 || w[11].length() < 2) return;
        int x, z;
        try {
            x = Integer.parseInt(w[10].substring(1, w[10].length() - 1));
            z = Integer.parseInt(w[11].substring(0, w[11].length() - 1));
        } catch (NumberFormatException e) {
            return;
        }
        int color = switch (w[1]) {
            case "Chicken" -> 0xFFFFFF00;
            case "Sheep" -> 0xFFFFFFFF;
            case "Pig" -> 0xFFFFC0CB;
            case "Cow" -> 0xFF000000;
            case "Horse" -> 0xFF964B00;
            case "Ocelot" -> 0xFFF1E2C9;
            case "Wolf" -> 0xFFD3D3D3;
            case "Donkey" -> 0xFF808080;
            default -> 0xFF00FF00;
        };
        ChatWaypoints.add(w[1], x, groundY(x, z), z, color, 15);
    }

    private static int groundY(int x, int z) {
        Minecraft mc = Minecraft.getInstance();
        int y = 0;
        while (y < 256 && mc.world.isAir(new BlockPos(x, y, z))) y++;
        while (y < 256 && !mc.world.isAir(new BlockPos(x, y, z))) y++;
        // unloaded column reads as all air
        return y >= 256 ? MathHelper.floor(mc.player.y) : y;
    }

    /** The chat line about to be stored: coords become clickable (and a temporary waypoint), the Discord warning goes. */
    public static Text decorate(Text text) {
        HypixelChat m = active();
        if (m == null) return text;
        try {
            return m.coords(m.stripDiscordWarning(text));
        } catch (RuntimeException e) {
            return text;
        }
    }

    private Text stripDiscordWarning(Text text) {
        if (!hideDiscordWarning.get() || !text.getString().contains(DISCORD_WARNING)) return text;
        Text copy = text.copy();
        copy.getSiblings().removeIf(t -> Formatting.strip(t.getString()).trim().equals(DISCORD_WARNING));
        List<Text> sib = copy.getSiblings();
        while (!sib.isEmpty() && sib.get(sib.size() - 1).getString().isBlank()) sib.remove(sib.size() - 1);
        return copy;
    }

    private Text coords(Text text) {
        if (!coordsWaypoints.get()) return text;
        Matcher m = COORDS.matcher(Formatting.strip(text.getString()));
        if (!m.matches()) return text;
        String owner = m.group("owner1") != null ? m.group("owner1") : m.group("owner2");
        int x = Integer.parseInt(m.group("x")), y = Integer.parseInt(m.group("y")), z = Integer.parseInt(m.group("z"));
        String note = m.group("text") == null ? "" : m.group("text").replace("\"", "").trim();
        String name = note.isEmpty() ? owner : owner + " " + note;
        if (name.length() > 32) name = name.substring(0, 32);
        ChatWaypoints.add(owner, x, y, z, Waypoints.PALETTE[Math.floorMod(owner.hashCode(), Waypoints.PALETTE.length)], coordsSeconds.get());
        Text copy = text.copy();
        copy.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wp add \"" + name + "\" " + x + " " + y + " " + z))
                .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new LiteralText("§aClick to save as a waypoint")));
        return copy;
    }

    /** A chat line or command you send; true cancels it. Never throws. */
    public static boolean outgoing(String message) {
        HypixelChat m = active();
        if (m == null) return false;
        try {
            return m.handleOutgoing(message);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean handleOutgoing(String message) {
        Minecraft mc = Minecraft.getInstance();
        String lower = message.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        if (lower.equals("/sendcoords") || lower.startsWith("/sendcoords ")) {
            sendCoords(mc, message.substring("/sendcoords".length()).trim());
            return true;
        }
        if (shoutBlocker.get() && lower.startsWith("/shout ")) {
            if (now < shoutReadyAt) {
                info(mc, "§cShout command is on cooldown. Please wait " + seconds(shoutReadyAt - now)
                        + " more seconds before shouting another message.");
                return true;
            }
            pendingShout = message.substring("/shout ".length()).trim();
            return false;
        }
        if (chatCooldownBlocker.get() && !message.startsWith("/") && Boolean.FALSE.equals(ranked)) {
            if (now - lastPlainChat < 3000) {
                info(mc, "§cYour freedom of speech is on cooldown. Please wait " + seconds(3000 - (now - lastPlainChat))
                        + " more second(s) before sending another message.");
                return true;
            }
            lastPlainChat = now;
        }
        return false;
    }

    private void sendCoords(Minecraft mc, String args) {
        String mode = sendCoordsMode.get();
        String[] parts = args.split(" ", 2);
        String first = parts[0].toLowerCase(Locale.ROOT);
        if (first.equals("all") || first.equals("party") || first.equals("guild")) {
            mode = first;
            args = parts.length > 1 ? parts[1].trim() : "";
        }
        String prefix = mode.equalsIgnoreCase("party") ? "/pc" : mode.equalsIgnoreCase("guild") ? "/gc" : "/ac";
        String line = prefix + " x: " + MathHelper.floor(mc.player.x) + ", y: " + MathHelper.floor(mc.player.y)
                + ", z: " + MathHelper.floor(mc.player.z) + (args.isEmpty() ? "" : " | " + args);
        mc.player.sendChat(line);
    }

    private static long seconds(long ms) {
        return (ms + 999) / 1000;
    }

    private static void info(Minecraft mc, String msg) {
        mc.gui.getChat().addMessage(new LiteralText(msg));
    }

    private static String sidebar() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.world == null) return "";
        ScoreboardObjective o = mc.world.getScoreboard().getDisplayObjective(1);
        return o == null ? "" : Formatting.strip(o.getDisplayName()).toUpperCase(Locale.ROOT);
    }

    // HyChatter's per-game /shout cooldowns; arcade is not told apart from its sidebar, so it gets none
    private static int shoutCooldown() {
        String s = sidebar();
        if (s.contains("BED WARS")) return 60;
        if (s.contains("SKYWARS")) return 3;
        if (s.contains("UHC")) return 90;
        return 0;
    }

    /**
     * The server's tab-completion answer for {@code beforeCursor}, plus /play
     * modes and names seen in chat that start with the word being completed.
     */
    public static String[] complete(String beforeCursor, String[] fromServer) {
        HypixelChat m = active();
        if (m == null || beforeCursor == null) return fromServer;
        try {
            String word = beforeCursor.substring(beforeCursor.lastIndexOf(' ') + 1).toLowerCase(Locale.ROOT);
            Set<String> out = new LinkedHashSet<>(Arrays.asList(fromServer));
            Set<String> lower = new LinkedHashSet<>();
            for (String s : fromServer) lower.add(s.toLowerCase(Locale.ROOT));
            List<String> extra = new ArrayList<>();
            if (m.playComplete.get() && beforeCursor.toLowerCase(Locale.ROOT).matches("^/play \\S*$")) {
                for (String id : PLAY_IDS) if (id.startsWith(word)) extra.add(id);
            } else if (m.nameComplete.get() && !word.isEmpty() && !word.startsWith("/")) {
                for (String n : m.seenNames) if (n.toLowerCase(Locale.ROOT).startsWith(word)) extra.add(n);
            }
            for (String e : extra) if (lower.add(e.toLowerCase(Locale.ROOT))) out.add(e);
            return out.size() == fromServer.length ? fromServer : out.toArray(new String[0]);
        } catch (RuntimeException e) {
            return fromServer;
        }
    }

    @Override
    public void tick() {
        AutoChat.tick();
        Minecraft mc = Minecraft.getInstance();
        if (mc.world != world) {
            world = mc.world;
            inLimbo = false;
            inMotd = false;
            pendingShout = null;
            ChatWaypoints.clear();
        }
    }

    @Override
    protected void onDisable() {
        ChatWaypoints.clear();
    }
}
