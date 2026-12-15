package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.LobbyTweaks;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.inventory.slot.InventorySlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Left-clicks on Hypixel lobby menu items (and the Bed Wars shop) go out as
 * middle-clicks, so the item never lands on the cursor. HyLobby's
 * MiddleClickGuiItems / HyBedWars' shop mixin (GPL-3.0, TomekoYT).
 */
@Mixin(InventoryMenuScreen.class)
public abstract class MiddleClickItemsMixin {
    @Inject(method = "clickSlot", at = @At("HEAD"), cancellable = true)
    private void dusk$middleClickItems(InventorySlot slot, int slotId, int button, int clickType, CallbackInfo ci) {
        InventoryMenuScreen self = (InventoryMenuScreen) (Object) this;
        if (!LobbyTweaks.middleClick(self, slot, button, clickType)) return;
        ci.cancel();
        LobbyTweaks.runMiddleClick(() -> ((GuiContainerAccessor) self).dusk$click(slot, slotId, 2, 3));
    }
}
