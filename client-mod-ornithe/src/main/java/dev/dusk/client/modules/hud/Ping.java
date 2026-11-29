package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.util.Fmt;
import dev.dusk.client.util.PingTracker;
import net.minecraft.client.Minecraft;

/** "42 ms": measured on a status connection (the tab-list value behind proxies is fiction). */
public class Ping extends TextHud {
    private static final int GREEN = 0xFF55FF55, RED = 0xFFFF5555;
    private final BoolSetting dynamicColor = add(new BoolSetting("dynamicColor", "Colour by latency", true));
    private final BoolSetting hideWhenOffline = add(new BoolSetting("hideWhenOffline", "Hide in singleplayer", true));

    public Ping() {
        super("ping", "Ping", "Your latency to the server.");
        setPosition(5, 27);
        setEnabled(true);
    }

    public static int ping(Minecraft mc) {
        if (mc.player == null || mc.getNetworkHandler() == null) return 0;
        return PingTracker.measure(mc);
    }

    @Override
    protected String text(HudContext ctx) {
        if (ctx.player() == null) return null;
        if (ctx.mc().isSingleplayer()) return hideWhenOffline.get() ? null : "Offline";
        return ping(ctx.mc()) + " ms";
    }

    @Override
    protected String sample() { return "20 ms"; }

    @Override
    protected int color(HudContext ctx) {
        if (!dynamicColor.get()) return textColor();
        int ping = ctx.editing() && ctx.mc().isSingleplayer() ? 20 : ping(ctx.mc());
        return Fmt.lerpColor(GREEN, RED, ping / 1000f);
    }
}
