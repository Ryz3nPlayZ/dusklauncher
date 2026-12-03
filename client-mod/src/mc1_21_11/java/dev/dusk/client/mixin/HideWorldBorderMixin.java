package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.HideWorldBorder;
import net.minecraft.client.renderer.WorldBorderRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hide World Border: skips the border's draw (26.3 splits it into prepare/render/renderOit). */
@Mixin(WorldBorderRenderer.class)
public class HideWorldBorderMixin {
    @Inject(method = {"render", "prepare", "renderOit"}, at = @At("HEAD"), cancellable = true, require = 1)
    private void duskclient$hideBorder(CallbackInfo ci) {
        if (HideWorldBorder.active()) ci.cancel();
    }
}
