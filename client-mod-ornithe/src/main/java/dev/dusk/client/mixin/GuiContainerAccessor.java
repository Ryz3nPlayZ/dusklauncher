package dev.dusk.client.mixin;

import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.inventory.slot.InventorySlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What Mouse Tweaks needs from a container screen: the hovered slot, a real click, and vanilla's drag state. */
@Mixin(InventoryMenuScreen.class)
public interface GuiContainerAccessor {
    @Invoker("getSlot")
    InventorySlot dusk$slotAt(int x, int y);

    @Invoker("clickSlot")
    void dusk$click(InventorySlot slot, int slotId, int button, int mode);

    @Accessor("isDraggingItem")
    boolean dusk$dragSplitting();

    @Accessor("isDraggingItem")
    void dusk$setDragSplitting(boolean value);

    @Accessor("clickDragButton")
    int dusk$dragSplittingButton();

    @Accessor("cancelNextMouseRelease")
    void dusk$setIgnoreMouseUp(boolean value);
}
