package dev.dusk.client.mixin.chat;

import dev.dusk.client.modules.misc.NameHider;
import net.minecraft.client.render.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Name Hider: every drawn string (drawWithShadow and the int draw both end in
 * this draw) and its measured width see the alias, so layouts stay lined up.
 */
@Mixin(TextRenderer.class)
public abstract class NameHiderMixin {
    @ModifyVariable(method = {"draw(Ljava/lang/String;FFIZ)I", "getWidth(Ljava/lang/String;)I"}, at = @At("HEAD"), argsOnly = true)
    private String dusk$alias(String text) {
        return NameHider.apply(text);
    }
}
