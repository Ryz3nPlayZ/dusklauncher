package dev.dusk.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.dusk.client.modules.render.Hitbox;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Shows entity hitboxes while the Hitboxes module is on, without F3+B (1.21.5–1.21.8 ask this while extracting). */
@Mixin(EntityRenderDispatcher.class)
public class HitboxMixin {
    @ModifyReturnValue(method = "shouldRenderHitBoxes", at = @At("RETURN"))
    private boolean duskclient$forceHitboxes(boolean original) {
        return original || Hitbox.active();
    }
}
