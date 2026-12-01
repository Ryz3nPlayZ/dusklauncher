package dev.dusk.client.mixin.nametag;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.dusk.client.render.nametag.NametagHooks;
import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** PolyNametag's scale slider, applied where EntityRenderer.renderNameTag (1.21–1.21.8) builds its pose. */
@Mixin(EntityRenderer.class)
public abstract class NametagScaleMixin {
    @WrapOperation(method = "renderNameTag", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
    private void duskclient$scale(PoseStack pose, float x, float y, float z, Operation<Void> original) {
        float scale = NametagHooks.scale();
        original.call(pose, x * scale, y * scale, z * scale);
    }
}
