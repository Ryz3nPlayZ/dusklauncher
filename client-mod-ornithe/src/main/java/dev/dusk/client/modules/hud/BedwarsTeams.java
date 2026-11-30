package dev.dusk.client.modules.hud;

import dev.dusk.client.BedwarsEvents;
import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.util.BedwarsParse;
import dev.dusk.client.util.BedwarsParse.TeamLine;

import java.util.ArrayList;
import java.util.List;

/**
 * Each team's bed and players from the sidebar's team rows ("R Red: ✔",
 * "B Blue: 2", "G Green: ✗"), in a compact column or row with your own team
 * highlighted (the YOU row, or your name's team colour). HyBedWars' teams
 * HUD, behaviour only.
 */
public class BedwarsTeams extends TextHud {
    private static final int GAP = 6, ROW_GAP = 1;
    private static final List<TeamLine> SAMPLE = new ArrayList<TeamLine>();

    static {
        for (String row : new String[] {"§cR §fRed: §a✔ §7YOU", "§9B §fBlue: §a2", "§aG §fGreen: §c✗", "§eY §fYellow: §a✔"}) {
            SAMPLE.add(BedwarsParse.teamLine(row));
        }
    }

    private final ChoiceSetting layout = add(new ChoiceSetting("layout", "Layout", "Column", "Column", "Row"));
    private final BoolSetting names = add(new BoolSetting("names", "Team names", false));
    private final BoolSetting highlight = add(new BoolSetting("highlight", "Highlight your team", true));

    public BedwarsTeams() {
        super("bedwarsteams", "Bed Wars Teams", "Every team's bed and players left, read from the sidebar.");
        setPosition(10, 170);
    }

    private List<TeamLine> rows(HudContext ctx) {
        List<TeamLine> rows = BedwarsEvents.teams(ctx.mc());
        return rows.isEmpty() && ctx.editing() ? SAMPLE : rows;
    }

    private static boolean mine(TeamLine t, char myColor) {
        return t.you || myColor != 0 && t.color == myColor;
    }

    private String entry(TeamLine t) {
        String status = t.state == BedwarsParse.State.BED ? "§a✔"
                : t.state == BedwarsParse.State.ALIVE ? "§e" + t.players : "§c✗";
        return "§" + (t.color == 0 ? 'f' : t.color) + (names.get() ? t.name : t.letter) + " " + status;
    }

    @Override
    protected String text(HudContext ctx) {
        return BedwarsEvents.teams(ctx.mc()).isEmpty() ? null : "";
    }

    @Override
    public int width(HudContext ctx) {
        int w = 0, n = 0;
        for (TeamLine t : rows(ctx)) {
            int tw = ctx.textWidth(entry(t));
            w = layout.is("Row") ? w + tw + (n++ > 0 ? GAP : 0) : Math.max(w, tw);
        }
        return w;
    }

    @Override
    public int height(HudContext ctx) {
        int n = rows(ctx).size();
        if (n == 0) return 0;
        return layout.is("Row") ? ctx.lineHeight() : n * ctx.lineHeight() + (n - 1) * ROW_GAP;
    }

    @Override
    public void render(Canvas c, HudContext ctx) {
        List<TeamLine> rows = rows(ctx);
        char myColor = rows == SAMPLE ? 'c' : BedwarsEvents.myColor(ctx.mc());
        boolean row = layout.is("Row");
        int x = 0, y = 0, lh = ctx.lineHeight(), w = width(ctx);
        for (TeamLine t : rows) {
            String s = entry(t);
            int tw = ctx.textWidth(s);
            if (highlight.get() && mine(t, myColor)) {
                c.fill(x - 1, y - 1, row ? x + tw + 1 : w + 1, y + lh, 0x50FFFFFF);
            }
            c.text(s, x, y, textColor(), shadow.get());
            if (row) x += tw + GAP; else y += lh + ROW_GAP;
        }
    }
}
