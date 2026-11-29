package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.DamageTint;
import dev.dusk.client.modules.render.Nametags;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.text.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.FloatBuffer;

/**
 * Two hooks on the living renderer: the hurt flash's four combiner constants
 * (DamageTint — 1.8 has no overlay texture, the flash is these floats), and
 * the vanilla nametag draw, which the Nametags module replaces with its own
 * screen-space pass. Plus the cosmetics "upside down" flag, which turns a
 * player over the way vanilla turns Dinnerbone.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class RendererLivingEntityMixin {
    @Inject(method = "renderNameTag(Lnet/minecraft/entity/living/LivingEntity;DDD)V", at = @At("HEAD"), cancellable = true)
    private void dusk$nametags(LivingEntity entity, double x, double y, double z, CallbackInfo ci) {
        if (Nametags.handling()) ci.cancel();
    }

    // setBrightness returns boolean in 1.8.9, so the callback is Returnable.
    @Inject(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At("HEAD"), require = 0)
    private void dusk$tintPrepare(LivingEntity entity, float partialTicks, boolean combineTextures,
                                  CallbackInfoReturnable<Boolean> cir) {
        DamageTint.prepare(entity);
    }

    // setBrightness puts its hurt-branch constants first (ordinals 0-3); the
    // else-branch values follow (4-7). require = 0 so an OptiFine reorder
    // falls back to vanilla red rather than crashing.
    @Redirect(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;"), require = 0)
    private FloatBuffer dusk$tintR(FloatBuffer buffer, float value) {
        return buffer.put(DamageTint.red(value));
    }

    @Redirect(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", ordinal = 1,
            target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;"), require = 0)
    private FloatBuffer dusk$tintG(FloatBuffer buffer, float value) {
        return buffer.put(DamageTint.green(value));
    }

    @Redirect(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", ordinal = 2,
            target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;"), require = 0)
    private FloatBuffer dusk$tintB(FloatBuffer buffer, float value) {
        return buffer.put(DamageTint.blue(value));
    }

    @Redirect(method = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z", at = @At(value = "INVOKE", ordinal = 3,
            target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;"), require = 0)
    private FloatBuffer dusk$tintMix(FloatBuffer buffer, float value) {
        return buffer.put(DamageTint.mix(value));
    }
}
