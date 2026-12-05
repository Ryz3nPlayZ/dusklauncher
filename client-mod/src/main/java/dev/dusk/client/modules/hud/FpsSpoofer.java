package dev.dusk.client.modules.hud;

import dev.dusk.client.module.Module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.IntSetting;

/**
 * FPS Spoofer: the FPS HUD and F3 show a bigger number. Only the shown number
 * changes; the game runs exactly as before.
 */
public class FpsSpoofer extends Module {
    private static FpsSpoofer instance;

    private final IntSetting multiplier = add(new IntSetting("multiplier", "Multiplier", 2, 1, 10, 1, "x"));
    private final IntSetting extra = add(new IntSetting("add", "Add", 0, 0, 1000, 10, " FPS"));

    public FpsSpoofer() {
        super("fpsspoofer", "FPS Spoofer", Category.HUD,
                "Shows a higher FPS on the FPS HUD and in F3. Only the number changes.");
        instance = this;
    }

    /** The FPS to show for a real one. */
    public static int shown(int real) {
        FpsSpoofer m = instance;
        return m == null || !m.enabled() ? real : real * m.multiplier.get() + m.extra.get();
    }

    /** F3's "144 fps ..." line with its leading number spoofed. */
    public static String line(String s) {
        if (s == null) return null;
        int i = 0;
        while (i < s.length() && i < 9 && Character.isDigit(s.charAt(i))) i++;
        return i == 0 ? s : shown(Integer.parseInt(s.substring(0, i))) + s.substring(i);
    }
}
