package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Flex-HUD's Biome Display: "Biome: Plains", the name in a colour that suits
 * the biome. 1.8.9 biomes carry their display name, so the colours are keyed
 * by it (the modern build's colours, matched to the old biomes).
 */
public class Biome extends TextHud {
    private static final String PREFIX = "Biome: ";
    private static final Map<String, Integer> COLORS = new HashMap<String, Integer>();

    static {
        color(0xFF5E9D34, "Plains");
        color(0xFFFCD500, "Sunflower Plains");
        color(0xFF9DBCF0, "Ice Plains", "Ice Plains Spikes", "Ice Mountains", "Cold Taiga", "Cold Taiga Hills",
                "Cold Taiga M", "FrozenOcean", "FrozenRiver", "Cold Beach");
        color(0xFFE5D9AF, "Desert", "DesertHills", "Desert M", "Beach");
        color(0xFF436024, "Swampland", "Swampland M");
        color(0xFF4D8A25, "Forest", "ForestHills", "Extreme Hills", "Extreme Hills+", "Extreme Hills Edge",
                "Extreme Hills M", "Extreme Hills+ M");
        color(0xFFFC7DEA, "Flower Forest");
        color(0xFFCCCCCC, "Birch Forest", "Birch Forest Hills", "Birch Forest M", "Birch Forest Hills M");
        color(0xFF366821, "Roofed Forest", "Roofed Forest M");
        color(0xFF4D6A4C, "Taiga", "TaigaHills", "Taiga M", "Mega Taiga", "Mega Taiga Hills", "Mega Spruce Taiga",
                "Redwood Taiga Hills M");
        color(0xFF807B39, "Savanna", "Savanna Plateau", "Savanna M", "Savanna Plateau M");
        color(0xFF1C6E06, "Jungle", "JungleHills", "JungleEdge", "Jungle M", "JungleEdge M");
        color(0xFFB15B25, "Mesa", "Mesa Plateau", "Mesa Plateau F", "Mesa (Bryce)", "Mesa Plateau M",
                "Mesa Plateau F M");
        color(0xFF8D8D8D, "Stone Beach");
        color(0xFF005EEC, "River", "Ocean", "Deep Ocean");
        color(0xFF746F82, "MushroomIsland", "MushroomIslandShore");
        color(0xFF880F0F, "Hell");
        color(0xFF6D00A3, "The End");
    }

    private static void color(int argb, String... names) {
        for (String n : names) COLORS.put(n, argb);
    }

    /** The biome last shown, for its colour. */
    private String name = "Plains";

    private final BoolSetting biomeColor = add(new BoolSetting("biomeSpecificColor", "Biome colours", true));

    public Biome() {
        super("biome", "Biome", "The biome you are standing in.");
        setPosition(5, 93);
    }

    @Override
    protected String text(HudContext ctx) {
        LocalClientPlayerEntity p = ctx.player();
        if (p == null || ctx.level() == null) return null;
        net.minecraft.world.biome.Biome b = ctx.level().getBiome(new BlockPos(p));
        if (b == null) return null;
        name = b.name;
        return PREFIX + name;
    }

    @Override
    protected String sample() {
        name = "Plains";
        return PREFIX + name;
    }

    @Override
    public void render(Canvas c, HudContext ctx) {
        String v = current(ctx);
        if (v == null) return;
        c.text(PREFIX, 0, 0, textColor(), shadow.get());
        Integer biome = COLORS.get(name);
        int nameColor = biomeColor.get() ? biome == null ? 0xFFFFFFFF : biome : textColor();
        c.text(v.substring(PREFIX.length()), ctx.textWidth(PREFIX), 0, nameColor, shadow.get());
    }
}
