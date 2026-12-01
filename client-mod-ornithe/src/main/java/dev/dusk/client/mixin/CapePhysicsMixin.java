package dev.dusk.client.mixin;

import dev.dusk.client.render.cape.CapeMesh;
import dev.dusk.client.render.cape.CapeSim;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.entity.layer.CapeLayer;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cape Physics on 1.8.9: draws the simulated cape in place of the stiff one when there is a shape. */
@Mixin(CapeLayer.class)
public abstract class CapePhysicsMixin {
    @Shadow @Final private PlayerRenderer parent;

    @Inject(method = "render(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;FFFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void dusk$simCape(ClientPlayerEntity p, float a, float b, float tickDelta, float d, float e, float f,
                              float scale, CallbackInfo ci) {
        // vanilla's own conditions for drawing a cape
        if (!p.hasInfo() || p.isInvisible() || !p.isModelPartVisible(PlayerModelPart.CAPE)
                || p.getCapeTextureLocation() == null) return;
        float[] shape = CapeSim.shape(p, tickDelta);
        if (shape == null) return;
        ci.cancel();
        GlStateManager.color4f(1F, 1F, 1F, 1F);
        parent.bindTexture(p.getCapeTextureLocation());
        GlStateManager.pushMatrix();
        // the body as the model drew it: sneak drop, then the body part's pivot and tilt
        if (p.isSneaking()) GlStateManager.translatef(0F, 0.2F, 0F);
        parent.getModel().body.transform(0.0625F);
        GlStateManager.translatef(0F, 0F, 0.125F);
        Tesselator t = Tesselator.getInstance();
        BufferBuilder buf = t.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_NORMAL);
        CapeMesh.emit(shape, buf);
        t.end();
        GlStateManager.popMatrix();
    }
}
