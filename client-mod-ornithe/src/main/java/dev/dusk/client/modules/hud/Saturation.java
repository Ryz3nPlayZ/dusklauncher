package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.util.Fmt;

/** Your hidden food saturation, which drains before the hunger bar does. */
public class Saturation extends TextHud {
    public Saturation() {
        super("saturation", "Saturation", "Your food saturation, which runs out before the hunger bar drops.");
        setPosition(5, 115);
    }

    @Override
    protected String text(HudContext ctx) {
        if (ctx.player() == null) return null;
        return "Saturation: " + Fmt.fixed(ctx.player().getHungerManager().getSaturationLevel(), 1);
    }

    @Override
    protected String sample() { return "Saturation: 5.0"; }
}
