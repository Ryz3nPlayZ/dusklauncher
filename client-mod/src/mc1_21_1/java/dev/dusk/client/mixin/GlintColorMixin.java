package dev.dusk.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import dev.dusk.client.modules.render.GlintColor;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link GlintColor}: hands glint draws the module's colour as their colour
 * modulator, which {@link GlintShaderMixin}'s patched shader reads.
 * 1.21.1-1.21.4 feed ColorModulator from RenderSystem's shader colour, so it
 * is swapped in for the glint draws and put back after.
 */
@Mixin(RenderType.class)
public class GlintColorMixin {
    @Unique private static float[] duskclient$saved;

    @Inject(method = "draw", at = @At("HEAD"))
    private void duskclient$glintColor(MeshData mesh, CallbackInfo ci) {
        if (!duskclient$isGlint((RenderType) (Object) this)) return;
        float[] c = GlintColor.modulator();
        if (c == null) return;
        duskclient$saved = RenderSystem.getShaderColor().clone();
        RenderSystem.setShaderColor(c[0], c[1], c[2], c[3]);
    }

    @Inject(method = "draw", at = @At("RETURN"))
    private void duskclient$restoreColor(MeshData mesh, CallbackInfo ci) {
        float[] s = duskclient$saved;
        if (s == null) return;
        duskclient$saved = null;
        RenderSystem.setShaderColor(s[0], s[1], s[2], s[3]);
    }

    @Unique
    private static boolean duskclient$isGlint(RenderType type) {
        return type == RenderType.glint() || type == RenderType.glintTranslucent()
                || type == RenderType.entityGlint() || type == RenderType.entityGlintDirect()
                || type == RenderType.armorEntityGlint();
    }
}
