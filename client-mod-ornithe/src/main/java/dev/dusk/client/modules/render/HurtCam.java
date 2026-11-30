package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.IntSetting;

/**
 * Scales the camera shake when you take damage, from none to vanilla's.
 * Behaviour after OneClient's BetterHurtCam (no code taken).
 */
public class HurtCam extends Module {
    private static HurtCam instance;

    private final IntSetting strength = add(new IntSetting("strength", "Shake", 100, 0, 100, 5, "%"));

    public HurtCam() {
        super("hurtcam", "Hurt Cam", Category.RENDER,
                "Turns the camera shake when you take damage down, or off.");
        instance = this;
    }

    /** How much of vanilla's shake to keep, 0..1. */
    public static float scale() {
        HurtCam m = instance;
        return m == null || !m.enabled() ? 1f : m.strength.get() / 100f;
    }
}
