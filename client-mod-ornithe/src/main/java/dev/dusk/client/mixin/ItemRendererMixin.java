package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.LowFire;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The fire overlay's vertical placement, lowered by the Low Fire module. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemRendererMixin {
    @Redirect(method = "renderOnFireEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V"), require = 0)
    private void dusk$lowFire(float x, float y, float z) {
        GlStateManager.translatef(x, y + LowFire.offsetY() * 0.5f, z);
    }
}
