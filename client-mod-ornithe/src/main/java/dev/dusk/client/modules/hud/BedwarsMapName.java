package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.util.HypixelLocation;

/** The Bed Wars map you're on. HyBedWars' Map Name HUD (GPL-3.0, TomekoYT). */
public class BedwarsMapName extends TextHud {
    private final BoolSetting prefix = add(new BoolSetting("prefix", "\"Map:\" prefix", true), "Text");

    public BedwarsMapName() {
        super("bedwarsmapname", "Bed Wars Map", "The Bed Wars map you're on.");
        setPosition(5, 171);
    }

    @Override
    protected String text(HudContext ctx) {
        String map = HypixelLocation.inBedwars() ? HypixelLocation.map() : null;
        return map == null ? null : (prefix.get() ? "Map: " : "") + map;
    }

    @Override
    protected String sample() { return (prefix.get() ? "Map: " : "") + "Lighthouse"; }
}
