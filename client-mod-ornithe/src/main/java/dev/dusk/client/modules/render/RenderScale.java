package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;

/**
 * Draws the world at a share of the window's resolution and stretches it to
 * fit, while the HUD, chat and menus are drawn after it at the full size, so
 * a Retina Mac can keep the frame rate of a lowered resolution without blurry
 * text. The idea is Resolution Control's (UltimateBoomer, MIT); the 1.8.9
 * side swaps the main render target for the world pass only.
 */
public class RenderScale extends Module {
    private static RenderScale instance;

    private final IntSetting scale = add(new IntSetting("scale", "World resolution", 50, 25, 100, 5, "%"));
    private final BoolSetting sharp = add(new BoolSetting("sharp", "Sharp pixels", false));

    public RenderScale() {
        super("renderscale", "Render Scale", Category.RENDER,
                "Draws the world at a lower resolution for more FPS while the HUD and menus stay sharp.");
        instance = this;
    }

    /** The world's share of the window, 1 when off. */
    public static float factor() {
        if (instance == null || !instance.enabled()) return 1f;
        return instance.scale.get() / 100f;
    }

    /** Nearest-pixel stretch instead of the smooth one. */
    public static boolean sharp() {
        return instance != null && instance.sharp.get();
    }
}
