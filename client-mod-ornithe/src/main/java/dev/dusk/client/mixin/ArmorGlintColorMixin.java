package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.GlintColor;
import net.minecraft.client.render.entity.layer.AbstractArmorLayer;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Glint Color on armour: the glint passes' tint, which vanilla dims to 76%. */
@Mixin(AbstractArmorLayer.class)
public abstract class ArmorGlintColorMixin {
    @Redirect(method = "renderEnchantmentGlint", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/platform/GlStateManager;color4f(FFFF)V", ordinal = 1), require = 0)
    private void dusk$glintColor(float r, float g, float b, float a) {
        float[] rgb = GlintColor.rgb();
        if (rgb != null) GlStateManager.color4f(rgb[0] * 0.76F, rgb[1] * 0.76F, rgb[2] * 0.76F, a);
        else GlStateManager.color4f(r, g, b, a);
    }
}
