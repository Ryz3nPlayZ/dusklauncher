package dev.dusk.client.mixin.legacy;

import dev.dusk.client.compat.LegacyBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Legacy Combat: your own arm in third person in the block pose (1.21.4–1.21.8 PlayerRenderer). */
@Mixin(PlayerRenderer.class)
public class LegacyArmPoseMixin {
    @Inject(method = "getArmPose(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
            at = @At("HEAD"), cancellable = true)
    private static void duskclient$blockingArm(Player player, ItemStack stack, InteractionHand hand,
                                               CallbackInfoReturnable<HumanoidModel.ArmPose> cir) {
        if (hand == InteractionHand.MAIN_HAND && !stack.isEmpty() && LegacyBlock.blocking()
                && player == Minecraft.getInstance().player) {
            cir.setReturnValue(HumanoidModel.ArmPose.BLOCK);
        }
    }
}
