package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;

/** How many players the tab list shows. */
public class PlayerCount extends TextHud {
    public PlayerCount() {
        super("playercount", "Player Count", "How many players are in the tab list.");
        setPosition(5, 159);
    }

    @Override
    protected String text(HudContext ctx) {
        ClientPlayNetworkHandler net = ctx.mc().getNetworkHandler();
        return net == null ? null : "Players: " + net.getOnlinePlayers().size();
    }

    @Override
    protected String sample() { return "Players: 12"; }
}
