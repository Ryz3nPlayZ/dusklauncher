package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.HideArmor;
import net.minecraft.client.render.entity.layer.AbstractArmorLayer;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hide Leather Armor: skips the piece before it's drawn. HyBedWars' armor mixin (GPL-3.0, TomekoYT). */
@Mixin(AbstractArmorLayer.class)
public abstract class HideArmorMixin {
    @Inject(method = "renderArmor(Lnet/minecraft/entity/living/LivingEntity;FFFFFFFI)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void dusk$hideArmor(LivingEntity entity, float a, float b, float c, float d, float e, float f, float g, int slot, CallbackInfo ci) {
        if (HideArmor.hides(entity, ((AbstractArmorLayer<?>) (Object) this).getArmor(entity, slot))) ci.cancel();
    }
}
