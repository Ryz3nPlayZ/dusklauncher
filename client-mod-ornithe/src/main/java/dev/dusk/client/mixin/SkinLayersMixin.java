package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.SkinLayers3D;
import dev.dusk.client.render.skin.SkinVoxelCache;
import dev.dusk.client.render.skin.SkinVoxels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.Texture;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.IntBuffer;

import static dev.dusk.client.modules.render.SkinLayers3D.*;

/**
 * 3D Skin Layers on 1.8.9: before the player model renders, hide the flat
 * outer parts {@link SkinLayers3D#parts} picks; after, draw them as voxels on
 * the base parts' transforms and show the flat parts again.
 */
@Mixin(PlayerModel.class)
public abstract class SkinLayersMixin extends HumanoidModel {
    @Unique private int dusk$parts;

    private SkinLayersMixin() {
        super(0F);
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V", at = @At("HEAD"))
    private void dusk$hideFlat(Entity entity, float a, float b, float c, float d, float e, float scale, CallbackInfo ci) {
        dusk$parts = 0;
        if (isBaby || !(entity instanceof ClientPlayerEntity p)) return;
        PlayerModel self = (PlayerModel) (Object) this;
        int shown = (hat.visible ? HAT : 0) | (self.jacket.visible ? JACKET : 0)
                | (self.rightSleeve.visible ? RIGHT_SLEEVE : 0) | (self.leftSleeve.visible ? LEFT_SLEEVE : 0)
                | (self.rightPants.visible ? RIGHT_PANTS : 0) | (self.leftPants.visible ? LEFT_PANTS : 0);
        Entity camera = Minecraft.getInstance().getCamera();
        double distSq = camera == null ? 0 : camera.squaredDistanceTo(p);
        ItemStack[] armor = p.inventory.armor;
        int parts = SkinLayers3D.parts(distSq, p.isInvisible() || p.isSpectator(), shown,
                armor[3] != null, armor[2] != null, armor[1] != null, armor[0] != null);
        if (parts == 0 || dusk$mesh(p) == null) return;
        dusk$parts = parts;
        dusk$setFlat(self, parts, false);
    }

    @Inject(method = "render(Lnet/minecraft/entity/Entity;FFFFFF)V", at = @At("RETURN"))
    private void dusk$drawVoxels(Entity entity, float a, float b, float c, float d, float e, float scale, CallbackInfo ci) {
        int parts = dusk$parts;
        if (parts == 0) return;
        dusk$parts = 0;
        PlayerModel self = (PlayerModel) (Object) this;
        dusk$setFlat(self, parts, true);
        SkinVoxels mesh = dusk$mesh((ClientPlayerEntity) entity);
        if (mesh == null) return;
        Minecraft.getInstance().getTextureManager().bind(((ClientPlayerEntity) entity).getSkinTextureLocation());
        GlStateManager.pushMatrix();
        if (entity.isSneaking()) GlStateManager.translatef(0F, 0.2F, 0F);
        dusk$draw(mesh, parts, head, SkinVoxels.HEAD, HAT, scale);
        dusk$draw(mesh, parts, body, SkinVoxels.BODY, JACKET, scale);
        dusk$draw(mesh, parts, rightArm, SkinVoxels.RIGHT_ARM, RIGHT_SLEEVE, scale);
        dusk$draw(mesh, parts, leftArm, SkinVoxels.LEFT_ARM, LEFT_SLEEVE, scale);
        dusk$draw(mesh, parts, rightLeg, SkinVoxels.RIGHT_LEG, RIGHT_PANTS, scale);
        dusk$draw(mesh, parts, leftLeg, SkinVoxels.LEFT_LEG, LEFT_PANTS, scale);
        GlStateManager.popMatrix();
    }

    @Unique
    private void dusk$setFlat(PlayerModel m, int parts, boolean visible) {
        if ((parts & HAT) != 0) m.hat.visible = visible;
        if ((parts & JACKET) != 0) m.jacket.visible = visible;
        if ((parts & RIGHT_SLEEVE) != 0) m.rightSleeve.visible = visible;
        if ((parts & LEFT_SLEEVE) != 0) m.leftSleeve.visible = visible;
        if ((parts & RIGHT_PANTS) != 0) m.rightPants.visible = visible;
        if ((parts & LEFT_PANTS) != 0) m.leftPants.visible = visible;
    }

    @Unique
    private static void dusk$draw(SkinVoxels mesh, int parts, ModelPart part, int id, int bit, float scale) {
        if ((parts & bit) == 0 || !part.visible || part.invisible || mesh.isEmpty(id)) return;
        GlStateManager.pushMatrix();
        part.transform(scale);
        Tesselator t = Tesselator.getInstance();
        BufferBuilder buf = t.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_NORMAL);
        mesh.emit(id, buf);
        t.end();
        GlStateManager.popMatrix();
    }

    @Unique
    private static SkinVoxels dusk$mesh(ClientPlayerEntity p) {
        return SkinVoxelCache.get(p.getSkinTextureLocation(), "slim".equals(p.getModelType()), SkinLayersMixin::dusk$alpha);
    }

    /** Reads the skin's alpha back from the GPU; the 1.8.9 upload keeps no CPU copy. */
    @Unique
    private static int[] dusk$alpha(Object id) {
        Texture tex = Minecraft.getInstance().getTextureManager().get((Identifier) id);
        if (tex == null) return null; // not registered yet
        GlStateManager.bindTexture(tex.getGlId());
        int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (w != 64 || h != 64) return SkinVoxelCache.UNREADABLE;
        IntBuffer px = BufferUtils.createIntBuffer(64 * 64);
        // BGRA + 8_8_8_8_REV packs each pixel as ARGB, alpha in the top byte
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, px);
        return SkinVoxelCache.alphaOf(64, 64, (x, y) -> px.get(y * 64 + x));
    }
}
