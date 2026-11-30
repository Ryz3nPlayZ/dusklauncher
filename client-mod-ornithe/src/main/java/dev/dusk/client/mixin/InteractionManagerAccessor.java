package dev.dusk.client.mixin;

import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The block being broken and how far along, for Looking At's progress bar. */
@Mixin(ClientPlayerInteractionManager.class)
public interface InteractionManagerAccessor {
    @Accessor("target")
    BlockPos dusk$miningTarget();

    @Accessor("miningProgress")
    float dusk$miningProgress();
}
