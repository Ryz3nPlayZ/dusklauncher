package dev.dusk.client.mixin.legacy;

import dev.dusk.client.modules.render.LegacyCombat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Legacy Combat: the upright 1.8 crouch instead of the deep modern one
 * (1.21–1.21.1, before render states). The hat is copied from the head at
 * the end of setupAnim here, so it is copied again. From old-animations
 * (MIT, see NOTICE).
 */
@Mixin(HumanoidModel.class)
public class LegacyCrouchMixin {
    @Shadow public boolean crouching;
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void duskclient$oldCrouch(LivingEntity entity, float limbSwing, float limbSwingAmount, float age,
                                      float yaw, float pitch, CallbackInfo ci) {
        if (!crouching || !LegacyCombat.oldSneak()) return;
        head.y -= 3.2f;
        body.y -= 3.2f;
        rightArm.y -= 3.2f;
        leftArm.y -= 3.2f;
        rightLeg.y -= 3f;
        leftLeg.y -= 3f;
        hat.copyFrom(head);
    }
}
