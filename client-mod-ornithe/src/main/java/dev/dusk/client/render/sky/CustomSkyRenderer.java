package dev.dusk.client.render.sky;

import dev.dusk.client.modules.render.CustomSkies;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Draws resource packs' OptiFine custom skies on 1.8.9 with fixed-function
 * GL, where OptiFine 1.8.9 draws them: over the sky colour and sunrise glow,
 * before the sun, moon and stars (and over the End's sky box). The cube and
 * blend modes are OptiFine's CustomSkyLayer/Blender as Dusk's modern
 * CustomSkyEngine reproduces them.
 */
public final class CustomSkyRenderer {
    private static final int ALPHA = 0, ADD = 1, SUBTRACT = 2, MULTIPLY = 3, DODGE = 4, BURN = 5, SCREEN = 6, OVERLAY = 7, REPLACE = 8;

    private static volatile boolean dirty = true;
    private static boolean broken;
    private static List<List<SkyLayer>> skies = Collections.emptyList();
    private static ClientWorld layersWorld;
    // what the last frame drew, for the fog to take its colour from
    private static final List<SkyFog.Drawn> drawn = new ArrayList<>();
    private static ClientWorld drawnWorld;

    private CustomSkyRenderer() {}

    /** Resources reloaded: read the packs again before the next frame. */
    public static void markDirty() {
        dirty = true;
    }

    /** Overworld layers, with the matrix just turned -90° around Y and the sun's colour set. */
    public static void drawOverworld(ClientWorld world, float tickDelta) {
        if (!draw(world, tickDelta, 0)) return;
        // put back what renderSky had set for the sun
        GlStateManager.enableTexture();
        GlStateManager.disableAlphaTest();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.color4f(1, 1, 1, 1 - world.getRain(tickDelta));
    }

    /** End layers, drawn after the End's sky box. */
    public static void drawEnd(ClientWorld world, float tickDelta) {
        GlStateManager.depthMask(false);
        GlStateManager.disableAlphaTest();
        if (draw(world, tickDelta, 1)) {
            GlStateManager.enableBlend();
            GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
            GlStateManager.color4f(1, 1, 1, 1);
            GlStateManager.enableTexture();
        }
        GlStateManager.depthMask(true);
        GlStateManager.enableAlphaTest();
    }

    /** True when something was drawn (GL state then needs putting back). */
    private static boolean draw(ClientWorld world, float tickDelta, int index) {
        if (broken || world == null || !CustomSkies.on()) return false;
        try {
            if (dirty) {
                dirty = false;
                skies = CustomSkyLoader.load(Minecraft.getInstance().getResourceManager());
                layersWorld = null;
                drawn.clear();
            }
            if (skies.size() <= index || skies.get(index).isEmpty()) return false;
            if (layersWorld != world) {
                layersWorld = world;
                for (List<SkyLayer> layers : skies) for (SkyLayer l : layers) l.resetPosition();
            }
            drawLayers(world, tickDelta, skies.get(index));
            return true;
        } catch (Throwable t) {
            broken = true;
            System.err.println("[DuskClient] custom skies turned off after an error: " + t);
            t.printStackTrace();
            return true;
        }
    }

    private static void drawLayers(ClientWorld world, float tickDelta, List<SkyLayer> layers) {
        Entity camera = Minecraft.getInstance().getCamera();
        BlockPos pos = camera == null ? null : new BlockPos(camera);
        long dayTime = world.getTimeOfDay();
        int timeOfDay = SkyLayer.normalizeTime((int) (dayTime % SkyLayer.DAY));
        float celestial = world.getTimeOfDay(tickDelta);
        float rain = world.getRain(tickDelta);
        float thunder = world.getThunder(tickDelta);
        // 1.8.9's thunder level already has the rain level multiplied in
        if (rain > 0) thunder /= rain;
        drawn.clear();
        drawnWorld = world;
        boolean end = world.dimension.getId() == 1;
        for (SkyLayer layer : layers) {
            if (!layer.showing(dayTime, timeOfDay)) continue;
            float alpha = layer.alpha(world, pos, timeOfDay, rain, thunder);
            if (alpha < 0.0001f) continue;
            GlStateManager.pushMatrix();
            try {
                if (layer.rotate) {
                    GlStateManager.rotatef(layer.rotation(dayTime, celestial), layer.axisX, layer.axisY, layer.axisZ);
                }
                blend(layer.blend, alpha);
                Minecraft.getInstance().getTextureManager().bind(layer.texture);
                cube();
                if (layer.sheet != null) {
                    float angle = layer.rotate ? layer.rotation(dayTime, celestial) : 0;
                    drawn.add(new SkyFog.Drawn(layer.sheet, layer.blend, alpha, v -> {
                        // the overworld's sky is turned -90° about Y as a whole; undo that, then the layer's turn
                        float[] d = end ? v : SkyFog.rotate(v, 0, 1, 0, 90);
                        return SkyFog.rotate(d, layer.axisX, layer.axisY, layer.axisZ, -angle);
                    }));
                }
            } finally {
                GlStateManager.popMatrix();
            }
        }
    }

    /** Vanilla's fog colour (RGB) with the sky drawn around the horizon where the camera looks blended over it. */
    public static int fogColor(ClientWorld world, float yaw, int vanilla) {
        if (broken || !CustomSkies.matchFog() || drawnWorld != world) return vanilla;
        return SkyFog.color(drawn, vanilla, yaw);
    }

    /** OptiFine's Blender.setupBlend: each mode's GL blend and the colour that fades it. */
    private static void blend(int blend, float a) {
        GlStateManager.enableTexture();
        GlStateManager.disableAlphaTest();
        GlStateManager.enableBlend();
        switch (blend) {
            case ALPHA -> GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            case SUBTRACT -> GlStateManager.blendFunc(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ZERO);
            case MULTIPLY -> GlStateManager.blendFunc(GL11.GL_DST_COLOR, GL11.GL_ONE_MINUS_SRC_ALPHA);
            case DODGE -> GlStateManager.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
            case BURN -> GlStateManager.blendFunc(GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_COLOR);
            case SCREEN -> GlStateManager.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_COLOR);
            case OVERLAY -> GlStateManager.blendFunc(GL11.GL_DST_COLOR, GL11.GL_SRC_COLOR);
            case REPLACE -> {
                GlStateManager.enableAlphaTest();
                GlStateManager.disableBlend();
            }
            default -> GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        }
        switch (blend) {
            case ALPHA, ADD, REPLACE -> GlStateManager.color4f(1, 1, 1, a);
            case MULTIPLY -> GlStateManager.color4f(a, a, a, a);
            default -> GlStateManager.color4f(a, a, a, 1);
        }
    }

    /** The sky cube OptiFine maps a 3×2 sky sheet onto: bottom, top and four sides, 100 blocks out. */
    private static void cube() {
        GlStateManager.rotatef(90, 1, 0, 0);
        GlStateManager.rotatef(-90, 0, 0, 1);
        side(4);
        GlStateManager.pushMatrix();
        GlStateManager.rotatef(90, 1, 0, 0);
        side(1);
        GlStateManager.popMatrix();
        GlStateManager.pushMatrix();
        GlStateManager.rotatef(-90, 1, 0, 0);
        side(0);
        GlStateManager.popMatrix();
        GlStateManager.rotatef(90, 0, 0, 1);
        side(5);
        GlStateManager.rotatef(90, 0, 0, 1);
        side(2);
        GlStateManager.rotatef(90, 0, 0, 1);
        side(3);
    }

    private static void side(int side) {
        double u = (side % 3) / 3.0, v = (side / 3) / 2.0;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(-100, -100, -100).texture(u, v).nextVertex();
        b.vertex(-100, -100, 100).texture(u, v + 0.5).nextVertex();
        b.vertex(100, -100, 100).texture(u + 1 / 3.0, v + 0.5).nextVertex();
        b.vertex(100, -100, -100).texture(u + 1 / 3.0, v).nextVertex();
        tess.end();
    }
}
