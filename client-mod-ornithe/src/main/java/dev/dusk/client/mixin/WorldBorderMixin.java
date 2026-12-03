package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.HideWorldBorder;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hide World Border: skip the striped wall; the border's collision is elsewhere and untouched. */
@Mixin(WorldRenderer.class)
public abstract class WorldBorderMixin {
    @Inject(method = "renderWorldBorder", at = @At("HEAD"), cancellable = true)
    private void dusk$hideWorldBorder(Entity camera, float tickDelta, CallbackInfo ci) {
        if (HideWorldBorder.active()) ci.cancel();
    }
}
