package dev.dusk.client.mixin.shield;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.dusk.client.render.shield.ShieldTint;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shield Statuses: a patterned shield's plate is drawn by the banner pattern
 * code; its first call is the base, which takes the tint like the plain
 * plate does. The pattern layers keep their dye colours, as in the original.
 * Banners themselves draw with no tint published, so they are unchanged.
 */
@Mixin(BannerRenderer.class)
public abstract class ShieldPatternTintMixin {
    @WrapOperation(method = "renderPatterns(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/resources/model/Material;ZLnet/minecraft/world/item/DyeColor;Lnet/minecraft/world/level/block/entity/BannerPatternLayers;ZZ)V",
            at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private static void dusk$tintBase(ModelPart part, PoseStack pose, VertexConsumer buffer, int light, int overlay, Operation<Void> original) {
        if (ShieldTint.current == ShieldTint.NONE) original.call(part, pose, buffer, light, overlay);
        else part.render(pose, buffer, light, overlay, ShieldTint.current);
    }
}
