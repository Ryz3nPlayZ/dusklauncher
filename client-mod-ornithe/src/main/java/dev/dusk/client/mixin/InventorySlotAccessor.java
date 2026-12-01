package dev.dusk.client.mixin;

import net.minecraft.inventory.slot.InventorySlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A slot's index inside its inventory (0–8 hotbar, 9–35 main, 36–39 armour for yours). */
@Mixin(InventorySlot.class)
public interface InventorySlotAccessor {
    @Accessor("id")
    int dusk$inventoryIndex();
}
