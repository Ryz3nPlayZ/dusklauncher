package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.modules.render.NoPumpkinBlur;
import net.minecraft.client.gui.Gui;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * BactroMod's "Pumpkin Overlay" on 1.21-1.21.1, where the camera overlay
 * reads the helmet straight off the inventory's armour slots.
 */
@Mixin(Gui.class)
public class CameraOverlayMixin {
    @WrapOperation(
            method = "renderCameraOverlays",
            require = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;getArmor(I)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack duskclient$hidePumpkin(Inventory inventory, int slot, Operation<ItemStack> original) {
        ItemStack stack = original.call(inventory, slot);
        if (stack.is(Items.CARVED_PUMPKIN) && NoPumpkinBlur.active()) return ItemStack.EMPTY;
        return stack;
    }
}
