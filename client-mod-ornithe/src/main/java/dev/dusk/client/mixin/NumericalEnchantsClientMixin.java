package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.NumericalEnchants;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Numerical Enchantments: the level keys the inventory's potion list translates. */
@Mixin(I18n.class)
public abstract class NumericalEnchantsClientMixin {
    @Inject(method = "translate", at = @At("HEAD"), cancellable = true)
    private static void dusk$level(String key, Object[] args, CallbackInfoReturnable<String> cir) {
        String number = NumericalEnchants.translate(key);
        if (number != null) cir.setReturnValue(number);
    }
}
