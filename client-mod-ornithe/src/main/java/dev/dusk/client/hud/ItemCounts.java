package dev.dusk.client.hud;

import net.minecraft.entity.living.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** Inventory tallies and durability numbers. */
public final class ItemCounts {
    private ItemCounts() {}

    /** How many of {@code stack} the inventory holds; potions only count the same kind. */
    public static int stackCount(ItemStack stack, PlayerInventory inv) {
        boolean byMeta = stack.hasCustomData();
        int count = 0;
        for (ItemStack s : inv.items) {
            if (s == null || s.getItem() != stack.getItem()) continue;
            if (byMeta && s.getMetadata() != stack.getMetadata()) continue;
            count += s.size;
        }
        return count;
    }

    public static int itemCount(Item item, PlayerInventory inv) {
        int count = 0;
        for (ItemStack s : inv.items) if (s != null && s.getItem() == item) count += s.size;
        return count;
    }

    public static boolean hasDurability(ItemStack stack) {
        return stack != null && stack.isDamageable();
    }

    public static int durability(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamage();
    }

    public static int durabilityPercent(ItemStack stack) {
        return (int) Math.round((double) durability(stack) / stack.getMaxDamage() * 100);
    }

    /** Green to red, as the modern durability bar colours it. */
    public static int barColor(ItemStack stack) {
        float f = Math.max(0f, (float) durability(stack) / stack.getMaxDamage());
        return 0xFF000000 | java.awt.Color.HSBtoRGB(f / 3f, 1f, 1f);
    }
}
