package org.polyfrost.polyplus.mixin.compat.argentum;

//? if = 1.8.9 {
/*import net.minecraft.client.render.model.Model;
import net.minecraft.entity.Entity;
import net.minecraft.resources.Identifier;
import org.polyfrost.polyplus.client.cosmetics.access.PlayerCosmeticsAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Argentum batches player bodies and draws them later, so our cosmetics (drawn right away) aren't hidden by
// the body; players wearing cosmetics render the vanilla way, body first, like in the wardrobe preview
@Pseudo
@Mixin(targets = "dev.rdh.argentum.impl.render.entity.instancing.EntityInstancing", remap = false)
public class MixinArgentumEntityInstancing {
    @Inject(method = "beginEntity", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 0)
    private void polyplus$skipCosmeticWearers(Entity entity, Model model, Identifier texture, boolean player, boolean fixedFunction,
                                              int light, float effectTime, float r, float g, float b, float a,
                                              CallbackInfoReturnable<Object> cir) {
        if (entity instanceof PlayerCosmeticsAccess access && !access.polyplus$cosmeticEquipment().equipped().isEmpty()) {
            cir.setReturnValue(null);
        }
    }
}
*///?}
