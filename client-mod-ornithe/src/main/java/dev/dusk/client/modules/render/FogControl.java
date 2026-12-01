package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;

/**
 * BactroMod's fog switches, one per fog environment. BactroMod phrases them
 * as "show this fog"; here each setting hides one instead, so a freshly
 * enabled module still looks like vanilla until you tick something. 1.8.9
 * has no powder snow or darkness, so those two switches are left out.
 */
public class FogControl extends Module {
    private static FogControl instance;

    private final BoolSetting lava = add(new BoolSetting("lava", "Hide lava fog", true));
    private final BoolSetting blindness = add(new BoolSetting("blindness", "Hide blindness fog", false));
    private final BoolSetting water = add(new BoolSetting("water", "Hide water fog", false));
    private final BoolSetting atmospheric = add(new BoolSetting("atmospheric", "Hide distance fog", false));

    /** The fog environments this module knows how to switch off. */
    public enum Fog { LAVA, BLINDNESS, WATER, ATMOSPHERIC }

    public FogControl() {
        super("fogcontrol", "Fog Control", Category.RENDER,
                "Turns off the fog lava, blindness, water or distance adds.");
        instance = this;
    }

    public static boolean hides(Fog fog) {
        FogControl m = instance;
        if (m == null || !m.enabled()) return false;
        switch (fog) {
            case LAVA: return m.lava.get();
            case BLINDNESS: return m.blindness.get();
            case WATER: return m.water.get();
            default: return m.atmospheric.get();
        }
    }
}
