package dev.dusk.client.mixin;

import dev.dusk.client.util.HiDpi;
import net.minecraft.client.render.Window;
import net.minecraft.client.options.GameOptions;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Retina: the GUI scale option times the pixel factor, so menus keep their size and gain detail. */
@Mixin(Window.class)
public abstract class ScaledResolutionMixin {
    @Redirect(method = "<init>", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/options/GameOptions;guiScale:I", opcode = Opcodes.GETFIELD))
    private int dusk$guiScale(GameOptions settings) {
        return HiDpi.guiScale(settings.guiScale);
    }
}
