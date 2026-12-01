package dev.dusk.client.mixin.legacy;

import dev.dusk.client.modules.render.LegacyCombat;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Legacy Combat: no sweep or damage-heart particles; both arrived in 1.9.
 * Below 1.21.9 every particle goes through LevelRenderer.addParticleInternal,
 * which may already return null.
 */
@Mixin(LevelRenderer.class)
public class LegacyParticleMixin {
    @Inject(method = "addParticleInternal(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("HEAD"), cancellable = true)
    private void duskclient$hideModernHits(ParticleOptions options, boolean force, boolean decreased,
                                           double x, double y, double z, double xa, double ya, double za,
                                           CallbackInfoReturnable<Particle> cir) {
        ParticleType<?> type = options.getType();
        if ((type == ParticleTypes.SWEEP_ATTACK || type == ParticleTypes.DAMAGE_INDICATOR) && LegacyCombat.oldHits()) {
            cir.setReturnValue(null);
        }
    }
}
