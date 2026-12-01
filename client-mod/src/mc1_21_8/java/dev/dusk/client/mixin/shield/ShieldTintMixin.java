package dev.dusk.client.mixin.shield;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.dusk.client.render.shield.ShieldTint;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.special.ShieldSpecialRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shield Statuses: tints the handle and the unpatterned plate. Before 1.21.9
 * the shield draws its parts with the colourless render call, so a tinted
 * shield takes the coloured overload instead.
 */
@Mixin(ShieldSpecialRenderer.class)
public abstract class ShieldTintMixin {
    @WrapOperation(method = "render(Lnet/minecraft/core/component/DataComponentMap;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IIZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private void dusk$tint(ModelPart part, PoseStack pose, VertexConsumer buffer, int light, int overlay, Operation<Void> original) {
        if (ShieldTint.current == ShieldTint.NONE) original.call(part, pose, buffer, light, overlay);
        else part.render(pose, buffer, light, overlay, ShieldTint.current);
    }
}
