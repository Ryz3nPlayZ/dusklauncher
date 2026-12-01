package dev.dusk.client.mixin;

import net.minecraft.item.FoodItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Hunger Info: the eat rules and effect a food carries, private on 1.8.9. */
@Mixin(FoodItem.class)
public interface FoodItemAccessor {
    @Accessor("alwaysEdible")
    boolean dusk$alwaysEdible();

    @Accessor("effect")
    int dusk$effect();

    @Accessor("duration")
    int dusk$duration();

    @Accessor("multiplier")
    int dusk$multiplier();
}
