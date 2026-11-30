package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.ItemPhysics;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.model.block.BakedModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.resource.model.ModelTransformations;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Item Physics: a dropped item resting on the ground stops bobbing and
 * spinning and lies there, flat items face up, at a fixed random angle.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemPhysicsMixin {
    private static boolean dusk$resting(ItemEntity item) {
        return ItemPhysics.on() && item.onGround && !item.isInWater() && !item.isInLava();
    }

    /** The bob: a resting item sits on the ground instead. */
    @Redirect(method = "applyItemBobbing", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V", ordinal = 0), require = 0)
    private void dusk$rest(float x, float y, float z, ItemEntity item, double dx, double dy, double dz, float partialTicks, BakedModel model) {
        if (dusk$resting(item)) {
            float scaleY = model.getTransformations().get(ModelTransformations.Type.GROUND).scale.y;
            y = (float) dy + (model.isGui3d() ? 0.25F * scaleY : scaleY / 64.0F + 0.002F);
        }
        GlStateManager.translatef(x, y, z);
    }

    /** The spin: a resting item keeps one angle, and a flat one lies down. */
    @Redirect(method = "applyItemBobbing", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/platform/GlStateManager;rotatef(FFFF)V", ordinal = 0), require = 0)
    private void dusk$lie(float angle, float x, float y, float z, ItemEntity item, double dx, double dy, double dz, float partialTicks, BakedModel model) {
        if (!dusk$resting(item)) {
            GlStateManager.rotatef(angle, x, y, z);
            return;
        }
        GlStateManager.rotatef(item.bobOffset * 57.29578F, 0.0F, 1.0F, 0.0F);
        if (!model.isGui3d()) GlStateManager.rotatef(-90.0F, 1.0F, 0.0F, 0.0F);
    }

    /** A flat stack's centring along its depth: lying down, the stack starts at the ground. */
    @Redirect(method = "applyItemBobbing", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V", ordinal = 1), require = 0)
    private void dusk$stack(float x, float y, float z, ItemEntity item, double dx, double dy, double dz, float partialTicks, BakedModel model) {
        GlStateManager.translatef(x, y, dusk$resting(item) ? 0.0F : z);
    }
}
