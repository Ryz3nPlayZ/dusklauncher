package dev.dusk.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.dusk.client.render.HitboxDraw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hitboxes' line width before 1.21.11 (Combat Hitboxes' LineSizeMixin): the
 * lines render type resets the width on setup, so it is overridden where the
 * shader reads it, only while HitboxDraw flushes its own lines.
 */
@Mixin(RenderSystem.class)
public class HitboxLineWidthMixin {
    @Inject(method = "getShaderLineWidth", at = @At("HEAD"), cancellable = true, remap = false)
    private static void duskclient$hitboxWidth(CallbackInfoReturnable<Float> cir) {
        if (HitboxDraw.lineWidth > 0f) cir.setReturnValue(HitboxDraw.lineWidth);
    }
}
