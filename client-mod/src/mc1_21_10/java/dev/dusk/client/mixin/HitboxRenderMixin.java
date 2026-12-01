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
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.state.HitboxesRenderState;
import net.minecraft.client.renderer.feature.HitboxFeatureRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Combat Hitboxes' box pass on 1.21.9–1.21.10 (its HitBoxRenderMixin),
 * driven by the Hitboxes module. Only the client box pass (ordinal 0) is
 * replaced; the local server's pass stays vanilla. Module off: untouched.
 */
@Mixin(HitboxFeatureRenderer.class)
public class HitboxRenderMixin {
    @WrapOperation(method = "render",
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lnet/minecraft/client/renderer/feature/HitboxFeatureRenderer;renderHitboxesAndViewVector(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/entity/state/HitboxesRenderState;Lcom/mojang/blaze3d/vertex/VertexConsumer;F)V"))
    private void duskclient$combatHitbox(PoseStack pose, HitboxesRenderState hitboxes, VertexConsumer lines, float eyeHeight,
                                         Operation<Void> original, @Local SubmitNodeStorage.HitboxSubmit submit,
                                         @Local(argsOnly = true) MultiBufferSource.BufferSource buffers) {
        Entity entity = Hitbox.active() ? ((HitboxEntity) submit.entityRenderState()).duskclient$hitboxEntity() : null;
        if (entity == null) {
            original.call(pose, hitboxes, lines, eyeHeight);
            return;
        }
        HitboxDraw.draw(pose, entity, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false), buffers);
    }
}
