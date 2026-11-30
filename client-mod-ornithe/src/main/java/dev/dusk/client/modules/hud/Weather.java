package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.HudElement;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.resource.Identifier;

import java.util.HashMap;
import java.util.Map;

/** Flex-HUD's Weather: clear, rain or thunder as an icon, with a day and a night set. */
public class Weather extends HudElement {
    private static final int SIZE = 16;
    private static final Map<String, Identifier> ICONS = new HashMap<String, Identifier>();

    public Weather() {
        super("weather", "Weather", "Clear, rain or thunder, as an icon.");
        setPosition(150, 38);
    }

    @Override
    public boolean visible(HudContext ctx) {
        ClientWorld level = ctx.level();
        return ctx.player() != null && level != null && !level.dimension.hasNoSky();
    }

    @Override
    public int width(HudContext ctx) {
        return SIZE;
    }

    @Override
    public int height(HudContext ctx) {
        return SIZE;
    }

    @Override
    public void render(Canvas c, HudContext ctx) {
        String icon = icon(ctx);
        Identifier tex = ICONS.get(icon);
        if (tex == null) ICONS.put(icon, tex = new Identifier("duskclient", "textures/hud/weather/" + icon + ".png"));
        c.blit(tex, 0, 0, 0, 0, SIZE, SIZE, SIZE, SIZE);
    }

    private static String icon(HudContext ctx) {
        ClientWorld level = ctx.level();
        if (level == null) return "clear_day";
        long t = Math.floorMod(level.getTimeOfDay(), 24000L);
        String time = t >= 12750 && t < 23250 ? "night" : "day";
        if (level.isThundering()) return "thunder_" + time;
        if (level.isRaining()) return "rain_" + time;
        return "clear_" + time;
    }
}
