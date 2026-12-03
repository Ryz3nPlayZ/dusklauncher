package dev.dusk.client.modules.render;

import dev.dusk.client.util.HypixelLocation;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.lwjgl.opengl.GL11;

/**
 * Darkens the exposed faces of the top placeable layer (wool in Bed Wars,
 * clay in The Bridge), so you can see from below which blocks sit at the
 * build limit. HyBedWars' and HyBridge's height overlay (GPL-3.0, TomekoYT);
 * the layer is rescanned around you every half second instead of per chunk.
 */
final class HeightOverlay {
    private static final int RADIUS = 48, RESCAN_TICKS = 10;
    private static final int TOP = 1, NORTH = 2, SOUTH = 4, WEST = 8, EAST = 16;

    private static int[] faces = new int[0];
    private static int count, layerY = Integer.MIN_VALUE, ticks;
    private static World scannedWorld;

    private HeightOverlay() {}

    /** The layer to darken and the block it applies to; null when none. */
    private static Block block(int bedwarsLimit) {
        if (HypixelLocation.inBridge()) return Blocks.STAINED_HARDENED_CLAY;
        return HypixelLocation.inBedwars() && bedwarsLimit > 0 ? Blocks.WOOL : null;
    }

    private static int layer(int bedwarsLimit) {
        if (HypixelLocation.inBridge()) return "Scully".equalsIgnoreCase(HypixelLocation.map()) ? 101 : 99;
        return bedwarsLimit - 1;
    }

    static void tick(Minecraft mc, int bedwarsLimit) {
        // a negative limit means the overlay is off
        Block block = bedwarsLimit < 0 ? null : block(bedwarsLimit);
        if (block == null || mc.world == null || mc.player == null) {
            count = 0;
            return;
        }
        int y = layer(bedwarsLimit);
        if (mc.world == scannedWorld && y == layerY && ++ticks < RESCAN_TICKS) return;
        ticks = 0;
        scannedWorld = mc.world;
        layerY = y;
        scan(mc.world, block, y, (int) Math.floor(mc.player.x), (int) Math.floor(mc.player.z));
    }

    private static void scan(World w, Block block, int y, int cx, int cz) {
        int n = 0;
        int[] out = faces;
        for (int x = cx - RADIUS; x <= cx + RADIUS; x++) {
            for (int z = cz - RADIUS; z <= cz + RADIUS; z++) {
                if (at(w, x, y, z) != block) continue;
                int mask = (air(w, x, y + 1, z) ? TOP : 0) | (air(w, x, y, z - 1) ? NORTH : 0)
                        | (air(w, x, y, z + 1) ? SOUTH : 0) | (air(w, x - 1, y, z) ? WEST : 0) | (air(w, x + 1, y, z) ? EAST : 0);
                if (mask == 0) continue;
                if (n + 3 > out.length) out = java.util.Arrays.copyOf(out, Math.max(192, out.length * 2));
                out[n++] = x;
                out[n++] = z;
                out[n++] = mask;
            }
        }
        faces = out;
        count = n;
    }

    private static Block at(World w, int x, int y, int z) {
        if (y < 0 || y > 255) return Blocks.AIR;
        WorldChunk c = w.getChunkAt(x >> 4, z >> 4);
        return c == null || c.isEmpty() ? null : c.getBlock(x, y, z);
    }

    private static boolean air(World w, int x, int y, int z) {
        return at(w, x, y, z) == Blocks.AIR;
    }

    static void render(Minecraft mc, int opacity) {
        if (count == 0 || mc.world != scannedWorld) return;
        EntityRenderDispatcher cam = mc.getEntityRenderDispatcher();
        double y0 = layerY - cam.cameraY, y1 = y0 + 1;
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture();
        GlStateManager.disableCull();
        GlStateManager.enablePolygonOffset();
        // pulled toward the camera so it doesn't z-fight the block faces
        GlStateManager.polygonOffset(-1f, -1f);
        GlStateManager.color4f(0, 0, 0, opacity / 100f);
        Tesselator t = Tesselator.getInstance();
        BufferBuilder buf = t.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION);
        for (int i = 0; i < count; i += 3) {
            double x0 = faces[i] - cam.cameraX, z0 = faces[i + 1] - cam.cameraZ, x1 = x0 + 1, z1 = z0 + 1;
            int m = faces[i + 2];
            if ((m & TOP) != 0) quad(buf, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
            if ((m & NORTH) != 0) quad(buf, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
            if ((m & SOUTH) != 0) quad(buf, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            if ((m & WEST) != 0) quad(buf, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
            if ((m & EAST) != 0) quad(buf, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        }
        t.end();
        GlStateManager.polygonOffset(0f, 0f);
        GlStateManager.disablePolygonOffset();
        GlStateManager.color4f(1, 1, 1, 1);
        GlStateManager.enableCull();
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
    }

    private static void quad(BufferBuilder b, double ax, double ay, double az, double bx, double by, double bz,
                             double cx, double cy, double cz, double dx, double dy, double dz) {
        b.vertex(ax, ay, az).nextVertex();
        b.vertex(bx, by, bz).nextVertex();
        b.vertex(cx, cy, cz).nextVertex();
        b.vertex(dx, dy, dz).nextVertex();
    }
}
