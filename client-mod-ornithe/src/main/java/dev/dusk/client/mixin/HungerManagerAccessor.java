package dev.dusk.client.mixin;

import net.minecraft.entity.living.player.HungerManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Hunger Info: exhaustion has no getter or setter on 1.8.9. */
@Mixin(HungerManager.class)
public interface HungerManagerAccessor {
    @Accessor("exhaustion")
    float dusk$getExhaustion();

    @Accessor("exhaustion")
    void dusk$setExhaustion(float exhaustion);
}
