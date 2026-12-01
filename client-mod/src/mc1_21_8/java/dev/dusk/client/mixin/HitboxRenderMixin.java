package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.dusk.client.modules.render.Hitbox;
import dev.dusk.client.render.HitboxDraw;
import dev.dusk.client.render.HitboxEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HitboxesRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Combat Hitboxes' box pass on 1.21.5–1.21.8 (its HitBoxRenderMixin),
 * driven by the Hitboxes module. Only the client box pass (ordinal 0) is
 * replaced. Module off: untouched.
 */
@Mixin(EntityRenderDispatcher.class)
public class HitboxRenderMixin {
    @WrapOperation(method = "renderHitboxes",
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderHitboxesAndViewVector(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/entity/state/HitboxesRenderState;Lcom/mojang/blaze3d/vertex/VertexConsumer;F)V"))
    private void duskclient$combatHitbox(PoseStack pose, HitboxesRenderState hitboxes, VertexConsumer lines, float eyeHeight,
                                         Operation<Void> original, @Local(argsOnly = true) EntityRenderState state) {
        Entity entity = Hitbox.active() ? ((HitboxEntity) state).duskclient$hitboxEntity() : null;
        if (entity == null) {
            original.call(pose, hitboxes, lines, eyeHeight);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        HitboxDraw.draw(pose, entity, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false), mc.renderBuffers().bufferSource());
    }
}
