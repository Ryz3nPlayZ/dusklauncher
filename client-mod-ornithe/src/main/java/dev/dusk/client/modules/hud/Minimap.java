package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.HudElement;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.modules.misc.Waypoints;
import dev.dusk.client.render.MinimapTiles;
import dev.dusk.client.waypoints.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.mob.MobEntity;
import net.minecraft.entity.living.mob.monster.Monster;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * A small north-up map of the loaded chunks around you, the 1.8.9 take on the
 * modern Minimap (same settings): vanilla map colours and shading baked into
 * {@link MinimapTiles}, with players, mobs, waypoints and your arrow on top.
 * Underground and in the Nether it shows a slice cut at your head height.
 */
public class Minimap extends HudElement {
    private final IntSetting size = add(new IntSetting("size", "Size", 96, 48, 160, 8, "px"));
    private final IntSetting range = add(new IntSetting("range", "Blocks across", 64, 32, 160, 16, ""));
    private final BoolSetting showWaypoints = add(new BoolSetting("waypoints", "Show waypoints", true));
    private final BoolSetting showPlayers = add(new BoolSetting("players", "Show players", false));
    private final BoolSetting showMobs = add(new BoolSetting("mobs", "Show mobs", false));
    private final BoolSetting showCoords = add(new BoolSetting("coords", "Show coordinates", true));

    private MinimapTiles tiles;
    private List<WaypointStore.Waypoint> waypoints = new ArrayList<WaypointStore.Waypoint>();

    public Minimap() {
        super("minimap", "Minimap", "A small map of the area around you.");
        setPosition(4, 40);
    }

    @Override
    protected void onDisable() {
        closeTiles();
    }

    private void closeTiles() {
        if (tiles != null) tiles.close();
        tiles = null;
    }

    @Override
    public int width(HudContext ctx) {
        return size.get();
    }

    @Override
    public int height(HudContext ctx) {
        return size.get() + (showCoords.get() ? ctx.lineHeight() + 2 : 0);
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.world == null) {
            closeTiles();
            return;
        }
        if (tiles == null) tiles = new MinimapTiles();
        tiles.tick(mc.world, mc.player, range.get());
        waypoints = WaypointStore.current();
    }

    @Override
    public void render(Canvas c, HudContext ctx) {
        int s = size.get();
        c.fill(0, 0, s, s, 0xFF0E0E12);
        LocalClientPlayerEntity player = ctx.player();
        if (player == null || tiles == null || tiles.texture() == -1) {
            c.outline(0, 0, s, s, 0xFF3A3A44);
            if (ctx.editing()) c.centeredText("Minimap", s / 2, s / 2 - 4, 0xFF8A8A96, false);
            return;
        }
        float t = ctx.partialTick();
        double px = player.prevX + (player.x - player.prevX) * t;
        double pz = player.prevZ + (player.z - player.prevZ) * t;
        float yaw = player.lastYaw + (player.yaw - player.lastYaw) * t;
        int r = range.get();
        float scale = (float) s / r;
        float half = s / 2f;

        drawTerrain(px - r / 2.0, pz - r / 2.0, r, s);
        c.outline(0, 0, s, s, 0xFF3A3A44);

        if (showPlayers.get() || showMobs.get()) {
            int shown = 0;
            for (Entity e : ctx.level().entities) {
                if (e == player || shown >= 128) continue;
                boolean isPlayer = e instanceof PlayerEntity;
                if (isPlayer ? !showPlayers.get() : !showMobs.get() || !(e instanceof MobEntity) || !e.isAlive()) continue;
                float sx = half + (float) (e.prevX + (e.x - e.prevX) * t - px) * scale;
                float sy = half + (float) (e.prevZ + (e.z - e.prevZ) * t - pz) * scale;
                if (sx < 2 || sy < 2 || sx > s - 2 || sy > s - 2) continue;
                int color = isPlayer ? 0xFFFFFFFF : e instanceof Monster ? 0xFFE04848 : 0xFFE8D25A;
                int x = (int) sx, y = (int) sy, d = isPlayer ? 2 : 1;
                c.fill(x - d - 1, y - d - 1, x + d + 1, y + d + 1, 0xFF000000);
                c.fill(x - d, y - d, x + d, y + d, color);
                shown++;
            }
        }

        Waypoints wp = Waypoints.active();
        if (wp != null && showWaypoints.get()) {
            String dim = Waypoints.dimension();
            for (WaypointStore.Waypoint w : waypoints) {
                if (!w.visible) continue;
                double[] at = wp.positionIn(w, dim);
                if (at == null) continue;
                float sx = (float) (at[0] + 0.5 - px) * scale;
                float sy = (float) (at[2] + 0.5 - pz) * scale;
                // off the map: pinned to the edge, pointing the way
                float edge = half - 4, far = Math.max(Math.abs(sx), Math.abs(sy));
                if (far > edge) {
                    sx *= edge / far;
                    sy *= edge / far;
                }
                int x = Math.round(half + sx), y = Math.round(half + sy);
                c.fill(x - 2, y - 2, x + 3, y + 3, 0xFF000000);
                c.fill(x - 1, y - 1, x + 2, y + 2, 0xFF000000 | w.color);
            }
        }

        c.push();
        c.translate(half, half);
        GlStateManager.rotatef(yaw + 180, 0, 0, 1);
        arrow(c, 1, 0xFF000000);
        arrow(c, 0, 0xFFFFFFFF);
        c.pop();
        c.fill(s / 2 - 4, 0, s / 2 + 4, 9, 0xC0000000);
        c.centeredText("N", s / 2, 1, 0xFFE8D25A, false);

        if (showCoords.get()) {
            String xyz = MathHelper.floor(player.x) + ", " + MathHelper.floor(player.y) + ", " + MathHelper.floor(player.z);
            c.centeredText(xyz, s / 2, s + 2, 0xFFFFFFFF, true);
        }
    }

    /** One quad over the wrapping terrain texture, starting at world block (x0, z0) and {@code blocks} across. */
    private void drawTerrain(double x0, double z0, int blocks, int s) {
        float n = MinimapTiles.SIZE;
        // wrapped into one texture width first so far-out coordinates don't lose float precision
        double u0 = (Math.floorMod((long) Math.floor(x0), (long) n) + (x0 - Math.floor(x0))) / n;
        double v0 = (Math.floorMod((long) Math.floor(z0), (long) n) + (z0 - Math.floor(z0))) / n;
        double u1 = u0 + blocks / n, v1 = v0 + blocks / n;
        GlStateManager.enableTexture();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color4f(1, 1, 1, 1);
        GlStateManager.bindTexture(tiles.texture());
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(0, s, 0).texture(u0, v1).nextVertex();
        b.vertex(s, s, 0).texture(u1, v1).nextVertex();
        b.vertex(s, 0, 0).texture(u1, v0).nextVertex();
        b.vertex(0, 0, 0).texture(u0, v0).nextVertex();
        tess.end();
    }

    private static void arrow(Canvas c, int grow, int argb) {
        c.fill(-1 - grow, -4 - grow, 1 + grow, -2, argb);
        c.fill(-2 - grow, -2, 2 + grow, 0, argb);
        c.fill(-3 - grow, 0, 3 + grow, 2 + grow, argb);
    }
}
