package dev.dusk.client.mixin.particles;

import dev.dusk.client.modules.render.Particles;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * OverflowParticles: Mixin_CancelDiggingParticles. Before 1.21.9 the digging
 * particles come from ParticleEngine.crack rather than ClientLevel's
 * addBreakingBlockEffect, which ClientLevelParticlesMixin covers on newer versions.
 */
@Mixin(ParticleEngine.class)
public class ParticleCrackMixin {
    @Inject(method = "crack", at = @At("HEAD"), cancellable = true)
    private void duskclient$cancelDigging(CallbackInfo ci) {
        if (!Particles.active()) return;
        Particles.Entry blocks = Particles.blocks();
        if (!blocks.enabled.get() || blocks.hideDigging.get()) ci.cancel();
    }
}
