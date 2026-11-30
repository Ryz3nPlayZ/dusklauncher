package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.GlintColor;
import net.minecraft.client.render.entity.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Glint Color on items: vanilla's purple glint tint, both passes. */
@Mixin(ItemRenderer.class)
public abstract class ItemGlintColorMixin {
    @ModifyConstant(method = "renderEnchantmentGlint", constant = @Constant(intValue = -8372020), require = 0)
    private int dusk$glintColor(int vanilla) {
        return GlintColor.argb(vanilla);
    }
}
