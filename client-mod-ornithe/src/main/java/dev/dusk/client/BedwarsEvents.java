package dev.dusk.client;

import dev.dusk.client.module.ModuleManager;
import dev.dusk.client.modules.hud.BedwarsUpgrades;
import dev.dusk.client.modules.misc.BedwarsAlerts;
import dev.dusk.client.modules.render.HeightLimit;
import dev.dusk.client.util.BedwarsParse;
import dev.dusk.client.util.BedwarsParse.TeamLine;
import dev.dusk.client.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Bed Wars pack's hooks and shared reads: incoming chat (from
 * BedwarsChatMixin), the world-last pass, and the sidebar's team rows. Only
 * what every Bed Wars server shows is read — sidebar, teams and chat.
 */
public final class BedwarsEvents {
    private BedwarsEvents() {}

    private static ClientWorld teamsWorld;
    private static long teamsTime = Long.MIN_VALUE;
    private static List<TeamLine> teams = Collections.emptyList();

    /** A chat line from the server (not the action bar), on the client thread. */
    public static void chat(Text message, byte type) {
        ModuleManager modules = DuskClient.modules();
        if (modules == null || message == null || type == 2) return;
        final String raw = message.getFormattedString();
        final String plain = BedwarsParse.strip(raw);
        if (plain.isEmpty()) return;
        final BedwarsUpgrades upgrades = modules.get(BedwarsUpgrades.class);
        if (upgrades != null && upgrades.enabled()) Guard.run("Bed Wars Upgrades chat", upgrades, () -> upgrades.onChat(plain));
        final HeightLimit limit = modules.get(HeightLimit.class);
        if (limit != null && limit.enabled()) Guard.run("Height Limit chat", limit, () -> limit.onChat(plain));
        final BedwarsAlerts alerts = modules.get(BedwarsAlerts.class);
        if (alerts != null && alerts.enabled()) Guard.run("Bed Wars Alerts chat", alerts, () -> alerts.onChat(raw, plain));
    }

    public static void worldLast(final float partialTicks) {
        ModuleManager modules = DuskClient.modules();
        if (modules == null) return;
        final HeightLimit limit = modules.get(HeightLimit.class);
        if (limit != null && limit.enabled()) {
            Guard.run("Height Limit", limit, () -> limit.renderWorld(Minecraft.getInstance(), partialTicks));
        }
    }

    /** Hardcore heart sprites once your bed is gone (Bed Wars Alerts' setting). */
    public static boolean hardcoreHearts() {
        return DuskClient.modules() != null && BedwarsAlerts.hardcoreHearts();
    }

    /** The sidebar's team rows, top first; read once per tick. */
    public static List<TeamLine> teams(Minecraft mc) {
        ClientWorld world = mc.world;
        if (world == null) return Collections.emptyList();
        if (world == teamsWorld && world.getTime() == teamsTime) return teams;
        teamsWorld = world;
        teamsTime = world.getTime();
        teams = readTeams(world.getScoreboard());
        return teams;
    }

    private static List<TeamLine> readTeams(Scoreboard scoreboard) {
        ScoreboardObjective sidebar = scoreboard.getDisplayObjective(1);
        if (sidebar == null) return Collections.emptyList();
        List<TeamLine> out = new ArrayList<TeamLine>();
        for (ScoreboardScore score : scoreboard.getScores(sidebar)) {
            String owner = score.getOwner();
            if (owner == null || owner.startsWith("#")) continue;
            TeamLine line = BedwarsParse.teamLine(Team.getMemberDisplayName(scoreboard.getTeamOfMember(owner), owner));
            if (line != null) out.add(line);
        }
        // scores come lowest first, which the sidebar draws at the bottom
        Collections.reverse(out);
        return out;
    }

    /** Your team's colour code: the sidebar row marked YOU, else your scoreboard team's prefix; 0 if unknown. */
    public static char myColor(Minecraft mc) {
        for (TeamLine t : teams(mc)) if (t.you) return t.color;
        if (mc.world == null || mc.player == null) return 0;
        Team team = mc.world.getScoreboard().getTeamOfMember(mc.player.getName());
        return team == null ? 0 : BedwarsParse.lastColor(team.getPrefix());
    }

    /** Your team's sidebar row, or null. */
    public static TeamLine myTeam(Minecraft mc) {
        List<TeamLine> rows = teams(mc);
        for (TeamLine t : rows) if (t.you) return t;
        char color = myColor(mc);
        if (color == 0) return null;
        for (TeamLine t : rows) if (t.color == color) return t;
        return null;
    }
}
