package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.HideWorldBorder;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hide World Border on 1.21.1, where LevelRenderer draws the border itself. */
@Mixin(LevelRenderer.class)
public class HideWorldBorderMixin {
    @Inject(method = "renderWorldBorder", at = @At("HEAD"), cancellable = true, require = 1)
    private void duskclient$hideBorder(CallbackInfo ci) {
        if (HideWorldBorder.active()) ci.cancel();
    }
}
