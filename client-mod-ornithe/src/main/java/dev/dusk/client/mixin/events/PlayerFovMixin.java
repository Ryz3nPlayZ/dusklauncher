package dev.dusk.client.mixin.events;

import dev.dusk.client.DuskEvents;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forge's FOVUpdateEvent: the speed and bow FOV modifier. */
@Mixin(ClientPlayerEntity.class)
public abstract class PlayerFovMixin {
    @Inject(method = "getFovModifier", at = @At("RETURN"), cancellable = true)
    private void dusk$fovModifier(CallbackInfoReturnable<Float> cir) {
        float fov = cir.getReturnValueF();
        float out = DuskEvents.fovModifier(fov);
        if (out != fov) cir.setReturnValue(out);
    }
}
