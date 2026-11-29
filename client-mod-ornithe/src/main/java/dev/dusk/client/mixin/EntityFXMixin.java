package dev.dusk.client.mixin;

import dev.dusk.client.render.ParticleAge;
import net.minecraft.client.entity.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The particle's life counters and scale, for the Particles module's fade and glow. */
@Mixin(Particle.class)
public abstract class EntityFXMixin implements ParticleAge {
    @Shadow
    protected int age;

    @Shadow
    protected int lifetime;

    @Shadow
    protected float size;

    @Override
    public float dusk$scale() {
        return size;
    }

    @Override
    public int dusk$age() {
        return age;
    }

    @Override
    public int dusk$maxAge() {
        return lifetime;
    }
}
