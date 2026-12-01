package dev.dusk.client.mixin.particles;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.dusk.client.modules.render.Particles;
import dev.dusk.client.render.particles.ParticleHooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * OverflowParticles: Mixin_TrackRenderState, Mixin_ParticleFading,
 * Mixin_ApplyCustomParticleColors and Mixin_ParticleScaling, for the
 * 1.21.1-1.21.8 vertex path. Particles draw straight into a VertexConsumer
 * here: the colour fields live on Particle and are read in renderVertex, and
 * the size in the six-argument renderRotatedQuad (full descriptor, as on
 * 1.21.11, so Loom remaps the right overload).
 */
@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleMixin extends Particle {
    private SingleQuadParticleMixin(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At("HEAD"), cancellable = true)
    private void duskclient$trackAndFade(CallbackInfo ci) {
        Particles.Entry entry = ParticleHooks.of(this);
        if (entry == null) return;
        if (!entry.enabled.get() && !entry.isBlocks()) {
            ci.cancel();
            return;
        }
        this.alpha = ParticleHooks.fadedAlpha(entry, this.age, this.getLifetime(), this.alpha);
    }

    @ModifyExpressionValue(method = "renderVertex",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/particle/SingleQuadParticle;rCol:F"))
    private float duskclient$red(float original) {
        return duskclient$adjust(original, 16);
    }

    @ModifyExpressionValue(method = "renderVertex",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/particle/SingleQuadParticle;gCol:F"))
    private float duskclient$green(float original) {
        return duskclient$adjust(original, 8);
    }

    @ModifyExpressionValue(method = "renderVertex",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/particle/SingleQuadParticle;bCol:F"))
    private float duskclient$blue(float original) {
        return duskclient$adjust(original, 0);
    }

    @ModifyExpressionValue(method = "renderVertex",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/particle/SingleQuadParticle;alpha:F"))
    private float duskclient$alpha(float original) {
        return duskclient$adjust(original, 24);
    }

    @ModifyExpressionValue(method = "renderRotatedQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Quaternionf;FFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/SingleQuadParticle;getQuadSize(F)F"))
    private float duskclient$scale(float original) {
        Particles.Entry entry = ParticleHooks.of(this);
        return entry == null ? original : original * entry.sizeScale();
    }

    @Unique
    private float duskclient$adjust(float original, int shift) {
        Particles.Entry entry = ParticleHooks.of(this);
        if (entry == null) return original;
        return entry.color((entry.argb() >>> shift) & 0xFF, original);
    }
}
