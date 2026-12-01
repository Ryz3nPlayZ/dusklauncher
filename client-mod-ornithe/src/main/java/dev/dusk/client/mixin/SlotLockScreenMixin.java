package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.SlotLock;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.inventory.menu.InventoryMenu;
import net.minecraft.inventory.slot.InventorySlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * SlotLock in container screens: locked slots ignore clicks (Mouse Tweaks'
 * clicks go through clickSlot too), get a red frame drawn in slot space right
 * after the items, and the lock key is polled each frame against the hovered slot.
 */
@Mixin(InventoryMenuScreen.class)
public abstract class SlotLockScreenMixin {
    @Shadow private InventorySlot hoveredSlot;
    @Shadow public InventoryMenu menu;

    @Inject(method = "clickSlot", at = @At("HEAD"), cancellable = true)
    private void dusk$lockedClick(InventorySlot slot, int slotId, int button, int action, CallbackInfo ci) {
        if (SlotLock.blocks(slot, button, action)) ci.cancel();
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/game/inventory/InventoryMenuScreen;renderLabels(II)V"))
    private void dusk$lockFrames(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        SlotLock.poll(hoveredSlot);
        SlotLock m = SlotLock.active();
        if (m == null) return;
        GlStateManager.disableDepthTest();
        for (InventorySlot s : menu.slots) {
            if (!m.isLocked(s)) continue;
            GuiElement.fill(s.x, s.y, s.x + 16, s.y + 16, SlotLock.TINT);
            GuiElement.fill(s.x, s.y, s.x + 16, s.y + 1, SlotLock.OUTLINE);
            GuiElement.fill(s.x, s.y + 15, s.x + 16, s.y + 16, SlotLock.OUTLINE);
            GuiElement.fill(s.x, s.y + 1, s.x + 1, s.y + 15, SlotLock.OUTLINE);
            GuiElement.fill(s.x + 15, s.y + 1, s.x + 16, s.y + 15, SlotLock.OUTLINE);
        }
        GlStateManager.enableDepthTest();
    }
}
