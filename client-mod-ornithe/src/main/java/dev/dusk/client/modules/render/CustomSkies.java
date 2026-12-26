package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;

/**
 * Draws the custom skies resource packs make for OptiFine ({@code optifine/sky}
 * and the older {@code mcpatcher/sky}) without OptiFine; a port of Dusk's
 * modern Custom Skies. On by default, as it is in OptiFine. Drawing is in
 * {@link dev.dusk.client.render.sky.CustomSkyRenderer}.
 */
public class CustomSkies extends Module {
    private static CustomSkies instance;

    private final BoolSetting matchFog = add(new BoolSetting("skyfog", "Match fog to the sky", true));

    public CustomSkies() {
        super("customskies", "Custom Skies", Category.RENDER,
                "Shows resource packs' OptiFine custom skies.");
        instance = this;
        setEnabled(true);
    }

    public static boolean on() {
        CustomSkies m = instance;
        return m != null && m.enabled();
    }

    public static boolean matchFog() {
        return on() && instance.matchFog.get();
    }
}
