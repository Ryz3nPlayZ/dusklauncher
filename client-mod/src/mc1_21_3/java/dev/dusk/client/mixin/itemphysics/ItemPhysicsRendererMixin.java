package dev.dusk.client.mixin.itemphysics;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.dusk.client.modules.render.ItemPhysics;
import dev.dusk.client.render.ItemPhysicsRest;
import dev.dusk.client.render.ItemPhysicsState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Item Physics. Vanilla's render lifts the item off the ground and bobs it,
 * spins it, then draws the stack; for an item resting on the ground each of
 * those three calls is replaced: no lift or bob, a fixed turn, and a flat
 * item tipped onto its back. The vanilla body stays, so other mods' hooks in
 * it keep working. 1.21.2-1.21.3: no model box, so {@link ItemPhysicsRest} works
 * the height out from the ground transform.
 */
@Mixin(ItemEntityRenderer.class)
public class ItemPhysicsRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
            at = @At("TAIL"))
    private void duskclient$resting(ItemEntity entity, ItemEntityRenderState state, float partialTick, CallbackInfo ci) {
        ((ItemPhysicsState) state).duskclient$setResting(
                ItemPhysics.on() && entity.onGround() && !entity.isInWater() && !entity.isInLava());
    }

    @WrapOperation(method = "render(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private void duskclient$lift(PoseStack pose, float x, float y, float z, Operation<Void> original,
                                 @Local(argsOnly = true) ItemEntityRenderState state) {
        if (((ItemPhysicsState) state).duskclient$resting()) {
            BakedModel model = state.itemModel;
            if (model != null) y = ItemPhysicsRest.lift(model.getTransforms().getTransform(ItemDisplayContext.GROUND), model.isGui3d());
        }
        original.call(pose, x, y, z);
    }

    @WrapOperation(method = "render(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/ItemEntity;getSpin(FF)F"))
    private float duskclient$turn(float age, float bobOffset, Operation<Float> original,
                                  @Local(argsOnly = true) ItemEntityRenderState state) {
        // bobOffset is random per item, so a pile doesn't line up
        return ((ItemPhysicsState) state).duskclient$resting() ? bobOffset : original.call(age, bobOffset);
    }

    @WrapOperation(method = "render(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemEntityRenderer;renderMultipleFromCount(Lnet/minecraft/client/renderer/entity/ItemRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/resources/model/BakedModel;ZLnet/minecraft/util/RandomSource;)V"))
    private void duskclient$layFlat(ItemRenderer renderer, PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack,
                                    BakedModel model, boolean gui3d, RandomSource random, Operation<Void> original,
                                    @Local(argsOnly = true) ItemEntityRenderState state) {
        if (((ItemPhysicsState) state).duskclient$resting() && !gui3d) ItemPhysicsRest.layFlat(pose);
        original.call(renderer, pose, buffers, light, stack, model, gui3d, random);
    }
}
