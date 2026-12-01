package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.dusk.client.modules.render.Hitbox;
import dev.dusk.client.render.HitboxDraw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Combat Hitboxes' box pass on 1.21–1.21.4 (its HitBoxRenderMixin), driven
 * by the Hitboxes module. Only the client box call inside render is wrapped;
 * the local server's box (renderServerSideHitbox) stays vanilla.
 */
@Mixin(EntityRenderDispatcher.class)
public class HitboxRenderMixin {
    @WrapOperation(method = "render*", // 1.21.2+: the box call is in the private overload
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderHitbox(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/entity/Entity;FFFF)V"))
    private void duskclient$combatHitbox(PoseStack pose, VertexConsumer lines, Entity entity, float partialTick,
                                         float r, float g, float b, Operation<Void> original) {
        if (!Hitbox.active()) {
            original.call(pose, lines, entity, partialTick, r, g, b);
            return;
        }
        HitboxDraw.draw(pose, entity, partialTick, Minecraft.getInstance().renderBuffers().bufferSource());
    }
}
