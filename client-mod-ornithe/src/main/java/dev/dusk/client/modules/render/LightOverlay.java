package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.living.mob.MobEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.HitResult;
import net.minecraft.world.LightType;
import net.minecraft.world.NaturalSpawner;
import org.lwjgl.opengl.GL11;

/**
 * Light Overlay: a cross on every block near you a monster could spawn on —
 * red where it's dark enough at any time, yellow where only the night is
 * dark enough (the colours Light Overlay and the old NEI overlay use). The
 * test is vanilla's own: a floor monsters may stand on with room above it
 * (1.8.9's NaturalSpawner check), and block light 7 or less; sky light 7 or
 * less makes it red, since 1.8.9 monsters spawn under light 8 of either kind.
 *
 * Only spots you can actually see are marked, so it never shows the shape of
 * a cave through the stone around it.
 */
public class LightOverlay extends Module {
    private static final int RESCAN_TICKS = 10;
    private static final int MAX_SPOTS = 4096;
    private static final int RED = 0xC0FF3030, YELLOW = 0xC0FFD020;

    private static LightOverlay instance;

    private final IntSetting radius = add(new IntSetting("radius", "Range", 12, 4, 24, 1, " blocks"));
    private final BoolSetting nightOnly = add(new BoolSetting("nightOnly", "Mark spots only dark at night (yellow)", true));

    /** packed BlockPos of each spot; spotRed says which colour */
    private long[] spots = new long[256];
    private boolean[] spotRed = new boolean[256];
    private int count;
    private int untilScan;

    public LightOverlay() {
        super("lightoverlay", "Light Overlay", Category.RENDER,
                "Crosses on blocks mobs can spawn on: red any time, yellow at night.");
        instance = this;
    }

    @Override
    protected void onDisable() {
        count = 0;
        untilScan = 0;
    }

    @Override
    public void tick() {
        if (--untilScan > 0) return;
        untilScan = RESCAN_TICKS;
        Minecraft mc = Minecraft.getInstance();
        count = 0;
        if (mc.world == null || mc.player == null) return;
        scan(mc.world, mc.player);
    }

    private void scan(ClientWorld world, LocalClientPlayerEntity player) {
        int r = radius.get();
        int ox = (int) Math.floor(player.x), oy = (int) Math.floor(player.y), oz = (int) Math.floor(player.z);
        Vec3d eye = player.getEyePosition(1F);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                for (int dy = -r; dy <= r; dy++) {
                    int y = oy + dy;
                    if (y < 1 || y > 255) continue;
                    BlockPos pos = new BlockPos(ox + dx, y, oz + dz);
                    if (!NaturalSpawner.isValidSpawnPos(MobEntity.SpawnEnvironment.ON_GROUND, world, pos)) continue;
                    if (world.getLight(LightType.BLOCK, pos) > 7) continue;
                    boolean red = world.getLight(LightType.SKY, pos) <= 7;
                    if (!red && !nightOnly.get()) continue;
                    if (!visible(world, eye, pos)) continue;
                    add(pos.toLong(), red);
                    if (count >= MAX_SPOTS) return;
                }
            }
        }
    }

    /** Nothing solid between your eyes and the floor of {@code pos}. */
    private static boolean visible(ClientWorld world, Vec3d eye, BlockPos pos) {
        Vec3d target = new Vec3d(pos.getX() + 0.5, pos.getY() + 0.05, pos.getZ() + 0.5);
        HitResult hit = world.rayTrace(eye, target, false, true, false);
        if (hit == null || hit.type != HitResult.Type.BLOCK) return true;
        BlockPos at = hit.getPos();
        return at.equals(pos) || at.equals(pos.down());
    }

    private void add(long packed, boolean red) {
        if (count == spots.length) {
            spots = java.util.Arrays.copyOf(spots, count * 2);
            spotRed = java.util.Arrays.copyOf(spotRed, count * 2);
        }
        spots[count] = packed;
        spotRed[count] = red;
        count++;
    }

    /** Drawn at world-last, in camera-relative world space with depth, so walls hide crosses behind them. */
    public static void renderWorldLast(Minecraft mc) {
        LightOverlay m = instance;
        if (m == null || !m.enabled() || m.count == 0) return;
        EntityRenderDispatcher d = mc.getEntityRenderDispatcher();
        double cx = d.cameraX, cy = d.cameraY, cz = d.cameraZ;
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture();
        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);
        GL11.glLineWidth(2F);
        Tesselator t = Tesselator.getInstance();
        BufferBuilder w = t.getBuffer();
        w.begin(GL11.GL_LINES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < m.count; i++) {
            BlockPos p = BlockPos.fromLong(m.spots[i]);
            double x = p.getX() - cx, y = p.getY() + 0.02 - cy, z = p.getZ() - cz;
            int c = m.spotRed[i] ? RED : YELLOW;
            float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f, a = (c >>> 24) / 255f;
            // the four corners of the floor, as two diagonals
            w.vertex(x + 0.1, y, z + 0.1).color(r, g, b, a).nextVertex();
            w.vertex(x + 0.9, y, z + 0.9).color(r, g, b, a).nextVertex();
            w.vertex(x + 0.9, y, z + 0.1).color(r, g, b, a).nextVertex();
            w.vertex(x + 0.1, y, z + 0.9).color(r, g, b, a).nextVertex();
        }
        t.end();
        GL11.glLineWidth(1F);
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
    }
}
