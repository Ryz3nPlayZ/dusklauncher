package dev.dusk.client.mixin;

import dev.dusk.client.render.HitboxEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes before 1.21.11: remembers whose hitboxes a render state holds (runs only while hitboxes show). */
@Mixin(EntityRenderer.class)
public class HitboxExtractMixin {
    @Inject(method = "extractHitboxes(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
            at = @At("HEAD"))
    private void duskclient$rememberEntity(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        ((HitboxEntity) state).duskclient$setHitboxEntity(entity);
    }
}
