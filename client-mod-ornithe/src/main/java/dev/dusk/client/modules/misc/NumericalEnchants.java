package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;

/**
 * Enchantment and potion levels as numbers ("Sharpness 5", "Speed 2")
 * instead of Roman numerals. NumericalEnchantsMixin answers the
 * enchantment.level.N and potion.potency.N translation keys.
 */
public class NumericalEnchants extends Module {
    private static final String ENCHANT = "enchantment.level.", POTION = "potion.potency.";
    private static NumericalEnchants instance;

    public NumericalEnchants() {
        super("numericalenchants", "Numerical Enchantments", Category.MISC,
                "Shows enchantment and potion levels as numbers instead of Roman numerals.");
        instance = this;
    }

    /** The level as a number for a level key, else null to translate as usual. */
    public static String translate(String key) {
        NumericalEnchants m = instance;
        if (m == null || !m.enabled() || key == null) return null;
        if (key.startsWith(ENCHANT)) {
            int n = number(key, ENCHANT.length());
            return n < 0 ? null : Integer.toString(n);
        }
        if (key.startsWith(POTION)) {
            // potency 0 is level I, which vanilla leaves unnumbered
            int n = number(key, POTION.length());
            return n < 0 ? null : n == 0 ? "" : Integer.toString(n + 1);
        }
        return null;
    }

    private static int number(String key, int from) {
        if (from >= key.length() || key.length() - from > 6) return -1;
        for (int i = from; i < key.length(); i++) if (!Character.isDigit(key.charAt(i))) return -1;
        return Integer.parseInt(key.substring(from));
    }
}
