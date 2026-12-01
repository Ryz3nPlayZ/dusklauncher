package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.HungerInfo;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Hunger Info: food values under a food item's name. */
@Mixin(ItemStack.class)
public abstract class FoodTooltipMixin {
    @Inject(method = "getTooltip", at = @At("RETURN"))
    private void dusk$foodTooltip(PlayerEntity player, boolean advanced, CallbackInfoReturnable<List<String>> cir) {
        HungerInfo.addTooltip((ItemStack) (Object) this, cir.getReturnValue());
    }
}
