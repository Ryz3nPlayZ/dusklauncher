package dev.dusk.client.mixin.thirdperson;

import dev.dusk.client.render.thirdperson.FancyCamera;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fancy Third Person: the movement keys walk relative to the camera, not the player.
 * 1.21-1.21.4 keep the impulse in leftImpulse/forwardImpulse (no move vector);
 * tick() is tick(boolean, float) up to 1.21.3, so the handler takes no target args.
 */
@Mixin(KeyboardInput.class)
public class FancyInputMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void dusk$fancyMove(CallbackInfo ci) {
        KeyboardInput self = (KeyboardInput) (Object) this;
        Vec2 v = FancyCamera.remapInput(self.leftImpulse, self.forwardImpulse);
        self.leftImpulse = v.x;
        self.forwardImpulse = v.y;
    }
}
