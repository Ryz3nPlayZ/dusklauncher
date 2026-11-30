package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.TextSetting;

/** A line of your own text; § or & colour codes work. */
public class CustomText extends TextHud {
    private final TextSetting text = add(new TextSetting("text", "Text", "Custom Text"));

    public CustomText() {
        super("customtext", "Custom Text", "A line of your own text on the HUD (& or § colour codes work).");
        setPosition(5, 137);
    }

    @Override
    protected String text(HudContext ctx) {
        String t = text.get();
        return t == null || t.trim().isEmpty() ? null : t.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1");
    }

    @Override
    protected String sample() { return "Custom Text"; }
}
