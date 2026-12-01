package dev.dusk.client.mixin.thirdperson;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.dusk.client.render.thirdperson.FancyCamera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fancy Third Person: the entity you hit is the one under the crosshair, not the one the player faces.
 * Before 1.21.11 the pick lives in GameRenderer.pick(Entity, double, double, float).
 */
@Mixin(GameRenderer.class)
public class FancyPickMixin {
    @WrapOperation(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewVector(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 dusk$fancyPick(Entity entity, float pt, Operation<Vec3> original) {
        Vec3 d = FancyCamera.pickDirection(entity, pt);
        return d != null ? d : original.call(entity, pt);
    }
}
