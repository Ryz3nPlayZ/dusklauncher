package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.util.HypixelLocation;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ItemStack;

/**
 * Hides the leather armour everyone spawns in during Hypixel Bed Wars, so
 * only bought armour shows. HyBedWars' Hide Armor (GPL-3.0, TomekoYT).
 */
public class HideArmor extends Module {
    private static HideArmor instance;

    public HideArmor() {
        super("hidearmor", "Hide Leather Armor", Category.RENDER,
                "Hides leather armour in Hypixel Bed Wars games (not Lucky Blocks).");
        instance = this;
    }

    /** True when this armour piece shouldn't be drawn on this entity. */
    public static boolean hides(LivingEntity entity, ItemStack stack) {
        HideArmor m = instance;
        if (m == null || !m.enabled() || stack == null || entity == null || entity.isInvisible()) return false;
        if (!(stack.getItem() instanceof ArmorItem) || ((ArmorItem) stack.getItem()).getTier() != ArmorItem.Tier.CLOTH) return false;
        String mode = HypixelLocation.mode();
        return HypixelLocation.inGame() && HypixelLocation.inBedwars() && mode != null && !mode.contains("LUCKY");
    }
}
