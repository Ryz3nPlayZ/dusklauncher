package dev.dusk.client.mixin.legacy;

import dev.dusk.client.compat.LegacyBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Legacy Combat: your own arm in third person in the block pose (1.21–1.21.1). */
@Mixin(PlayerRenderer.class)
public class LegacyArmPoseMixin {
    @Inject(method = "getArmPose(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
            at = @At("HEAD"), cancellable = true)
    private static void duskclient$blockingArm(AbstractClientPlayer player, InteractionHand hand,
                                               CallbackInfoReturnable<HumanoidModel.ArmPose> cir) {
        if (hand == InteractionHand.MAIN_HAND && !player.getItemInHand(hand).isEmpty() && LegacyBlock.blocking()
                && player == Minecraft.getInstance().player) {
            cir.setReturnValue(HumanoidModel.ArmPose.BLOCK);
        }
    }
}
