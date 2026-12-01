package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.dusk.client.modules.render.Hitbox;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Shows entity hitboxes while the Hitboxes module is on, without F3+B (1.21–1.21.4 read the flag while rendering). */
@Mixin(EntityRenderDispatcher.class)
public class HitboxMixin {
    @ModifyExpressionValue(method = "render*", // 1.21.2+: the field is read in the private overload, not the first one
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderHitBoxes:Z"))
    private boolean duskclient$forceHitboxes(boolean original) {
        return original || Hitbox.active();
    }
}
