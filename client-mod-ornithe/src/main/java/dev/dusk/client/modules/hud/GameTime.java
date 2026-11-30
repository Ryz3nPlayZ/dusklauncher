package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.util.Fmt;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

/** Flex-HUD's In-Game Time: the world clock, where tick 0 is 06:00. */
public class GameTime extends TextHud {
    private final BoolSetting twentyFour = add(new BoolSetting("twentyFourHour", "24-hour format", Fmt.localeIs24Hour()));
    private final BoolSetting seconds = add(new BoolSetting("showSeconds", "Show seconds", false));

    public GameTime() {
        super("gametime", "In-Game Time", "Time of day in the world.");
        setPosition(150, 16);
    }

    private String format(long dayTime) {
        long timeOfDay = (dayTime % 24000 + 6000) % 24000;
        SimpleDateFormat f = Fmt.clock(twentyFour.get(), seconds.get());
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(Math.round(timeOfDay * 3.6) * 1000));
    }

    @Override
    protected String text(HudContext ctx) {
        return ctx.level() == null ? null : format(ctx.level().getTimeOfDay());
    }

    @Override
    protected String sample() { return format(12000); }
}
