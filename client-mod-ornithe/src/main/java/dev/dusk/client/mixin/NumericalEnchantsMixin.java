package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.NumericalEnchants;
import net.minecraft.locale.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Numerical Enchantments: the level keys item tooltips and Enchantment.getName translate. */
@Mixin(I18n.class)
public abstract class NumericalEnchantsMixin {
    @Inject(method = "translate(Ljava/lang/String;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private static void dusk$level(String key, CallbackInfoReturnable<String> cir) {
        String number = NumericalEnchants.translate(key);
        if (number != null) cir.setReturnValue(number);
    }

    @Inject(method = "translate(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private static void dusk$levelArgs(String key, Object[] args, CallbackInfoReturnable<String> cir) {
        String number = NumericalEnchants.translate(key);
        if (number != null) cir.setReturnValue(number);
    }
}
