package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.ItemScale;
import net.minecraft.client.render.ItemInHandRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Item Scale: the first-person item is drawn by render(entity, item, FIRST_PERSON)
 * once the hand's transforms are in place, so scaling just around that call
 * shrinks the item about where it is held. Maps and the bare hand are drawn
 * elsewhere and stay as they are.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemScaleMixin {
    private static final String RENDER = "Lnet/minecraft/client/render/ItemInHandRenderer;render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V";

    @Inject(method = "renderInFirstPerson", at = @At(value = "INVOKE", target = RENDER))
    private void dusk$scaleItem(float tickDelta, CallbackInfo ci) {
        float s = ItemScale.scale();
        GlStateManager.pushMatrix();
        GlStateManager.scalef(s, s, s);
    }

    @Inject(method = "renderInFirstPerson", at = @At(value = "INVOKE", target = RENDER, shift = At.Shift.AFTER))
    private void dusk$unscaleItem(float tickDelta, CallbackInfo ci) {
        GlStateManager.popMatrix();
    }
}
