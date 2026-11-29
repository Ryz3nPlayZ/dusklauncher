package dev.dusk.client.render;

import dev.dusk.client.modules.render.Particles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

import java.util.Set;

/**
 * The halo behind glowing particles: after the particle pass, each glowing
 * particle gets a camera-facing soft disc in its own colour, a few times its
 * size, added onto the scene (additive blend, no depth write) so it reads as
 * light rather than paint.
 */
public final class ParticleGlow {
    private static final int TEX = 64;
    /** Enough for a busy fight; past this the rest go without a halo. */
    private static final int MAX_HALOS = 3000;

    private static Identifier texture;

    private ParticleGlow() {}

    /** Called at the end of EffectRenderer.renderParticles, lightmap on, camera set up. */
    public static void render(float partialTicks) {
        Set<Particle> particles = Particles.glowing();
        if (particles.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        float strength = Particles.glowStrength();
        float size = Particles.glowSize();
        // The camera's right and up vectors, as vanilla's particle billboards use them.
        float rx = Camera.dx(), rz = Camera.dz();
        float ux = Camera.forwards(), uy = Camera.dy(), uz = Camera.sideways();

        mc.getTextureManager().bind(texture(mc));
        mc.gameRenderer.disableLightMap();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GlStateManager.depthMask(false);
        GlStateManager.disableAlphaTest();
        GlStateManager.color4f(1f, 1f, 1f, 1f);

        Tesselator tessellator = Tesselator.getInstance();
        BufferBuilder wr = tessellator.getBuffer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int drawn = 0;
        for (Particle fx : particles) {
            if (fx.removed) continue;
            if (++drawn > MAX_HALOS) break;
            float r = fx.getRed(), g = fx.getGreen(), b = fx.getBlue();
            float max = Math.max(r, Math.max(g, b));
            if (max > 0.001f) {
                r /= max;
                g /= max;
                b /= max;
            } else {
                r = g = b = 1f;
            }
            float a = Math.min(1f, fx.getAlpha() * strength);
            if (a <= 0.003f) continue;
            float s = 0.1f * ((ParticleAge) fx).dusk$scale() * size;
            double x = fx.lastX + (fx.x - fx.lastX) * partialTicks - Particle.cameraX;
            double y = fx.lastY + (fx.y - fx.lastY) * partialTicks - Particle.cameraY;
            double z = fx.lastZ + (fx.z - fx.lastZ) * partialTicks - Particle.cameraZ;
            float sx = rx * s, sz = rz * s, tx = ux * s, ty = uy * s, tz = uz * s;
            wr.vertex(x - sx - tx, y - ty, z - sz - tz).texture(1, 1).color(r, g, b, a).nextVertex();
            wr.vertex(x - sx + tx, y + ty, z - sz + tz).texture(1, 0).color(r, g, b, a).nextVertex();
            wr.vertex(x + sx + tx, y + ty, z + sz + tz).texture(0, 0).color(r, g, b, a).nextVertex();
            wr.vertex(x + sx - tx, y - ty, z + sz - tz).texture(0, 1).color(r, g, b, a).nextVertex();
        }
        tessellator.end();

        GlStateManager.enableAlphaTest();
        GlStateManager.depthMask(true);
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.disableBlend();
        mc.gameRenderer.enableLightMap();
    }

    /** A white disc with a soft gaussian falloff, made once and filtered smoothly. */
    private static Identifier texture(Minecraft mc) {
        if (texture != null) return texture;
        DynamicTexture tex = new DynamicTexture(TEX, TEX);
        int[] data = tex.getPixels();
        float half = TEX / 2f;
        for (int py = 0; py < TEX; py++) {
            for (int px = 0; px < TEX; px++) {
                float dx = (px + 0.5f - half) / half, dy = (py + 0.5f - half) / half;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                float edge = d >= 1f ? 0f : d <= 0.75f ? 1f : 1f - smooth((d - 0.75f) / 0.25f);
                float alpha = (float) Math.exp(-d * d * 4.5) * edge;
                data[py * TEX + px] = Math.round(alpha * 255f) << 24 | 0xFFFFFF;
            }
        }
        tex.upload();
        texture = mc.getTextureManager().register("duskclient_particle_glow", tex);
        mc.getTextureManager().bind(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        return texture;
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }
}
