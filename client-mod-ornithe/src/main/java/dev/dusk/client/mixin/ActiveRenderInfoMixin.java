package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.Freelook;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.living.player.PlayerEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Freelook: the particle billboard axes come from the camera's angles, not
 * the player's, so particles keep facing the view while it orbits.
 */
@Mixin(Camera.class)
public abstract class ActiveRenderInfoMixin {
    @Redirect(method = "setup", at = @At(value = "FIELD",
            target = "Lnet/minecraft/entity/living/player/PlayerEntity;yaw:F", opcode = Opcodes.GETFIELD), require = 0)
    private static float dusk$yaw(PlayerEntity player) {
        Freelook look = Freelook.looking();
        return look != null ? look.yaw() : player.yaw;
    }

    @Redirect(method = "setup", at = @At(value = "FIELD",
            target = "Lnet/minecraft/entity/living/player/PlayerEntity;pitch:F", opcode = Opcodes.GETFIELD), require = 0)
    private static float dusk$pitch(PlayerEntity player) {
        Freelook look = Freelook.looking();
        return look != null ? look.pitch() : player.pitch;
    }
}
