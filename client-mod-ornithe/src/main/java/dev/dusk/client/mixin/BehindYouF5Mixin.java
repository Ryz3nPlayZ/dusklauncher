package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.BehindYou;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

/** Behind You's "Animate the F5 key": the F5 press goes through its eased perspective cycle. */
@Mixin(Minecraft.class)
public abstract class BehindYouF5Mixin {
    @Redirect(method = "tick", slice = @Slice(from = @At(value = "FIELD",
            target = "Lnet/minecraft/client/options/GameOptions;togglePerspectiveKey:Lnet/minecraft/client/options/KeyBinding;")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/options/KeyBinding;consumeClick()Z", ordinal = 0), require = 0)
    private boolean dusk$behindYouF5(KeyBinding key) {
        boolean pressed = key.consumeClick();
        BehindYou m = BehindYou.active();
        if (pressed && m != null && m.capturesF5()) {
            m.cyclePerspective();
            return false;
        }
        return pressed;
    }
}
