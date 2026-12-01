package dev.dusk.client.mixin.legacy;

import dev.dusk.client.compat.LegacyBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Legacy Combat: your own arm in third person in the block pose (1.21.2–1.21.3 render state). */
@Mixin(PlayerRenderer.class)
public class LegacyArmPoseMixin {
    @Inject(method = "getArmPose(Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;Lnet/minecraft/client/renderer/entity/state/PlayerRenderState$HandState;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
            at = @At("HEAD"), cancellable = true)
    private static void duskclient$blockingArm(PlayerRenderState state, PlayerRenderState.HandState handState,
                                               InteractionHand hand, CallbackInfoReturnable<HumanoidModel.ArmPose> cir) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (hand == InteractionHand.MAIN_HAND && !handState.isEmpty && LegacyBlock.blocking()
                && self != null && state.id == self.getId()) {
            cir.setReturnValue(HumanoidModel.ArmPose.BLOCK);
        }
    }
}
