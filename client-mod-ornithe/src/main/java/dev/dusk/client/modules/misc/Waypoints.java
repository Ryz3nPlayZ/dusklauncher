package dev.dusk.client.modules.misc;

import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.InputConstants;
import dev.dusk.client.gui.WaypointsScreen;
import dev.dusk.client.hud.Canvas;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.module.setting.KeySetting;
import dev.dusk.client.util.Keys;
import dev.dusk.client.waypoints.WaypointStore;
import dev.dusk.client.waypoints.WaypointStore.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Waypoints: a key drops one where you stand, another opens the list, and
 * each shows on screen with its name and distance. A marker is also left
 * where you last died. Overworld and Nether waypoints show in each other at
 * the ×8 scale. A beam of the waypoint's colour rises from it and fades out
 * as you arrive. 1.8.9 port: drawn at the end of the world pass from the
 * world matrices (as Nametags does); /waypoint goes through
 * {@link dev.dusk.client.waypoints.WaypointCommands}.
 */
public class Waypoints extends Module {
    public static final int[] PALETTE = {
            0xFF55C8FF, 0xFFFFD24A, 0xFF7CE06A, 0xFFFF7ACB, 0xFFB08CFF, 0xFFFF9A4A, 0xFF5AE0C8, 0xFFF4F4F4};
    private static final int DEATH_COLOR = 0xFFFF5555;
    private static final String ALWAYS = "Always", NEAR = "Near crosshair", NEVER = "Never";
    private static final String OVERWORLD = "overworld", NETHER = "the_nether", END = "the_end";
    // how close to the crosshair (GUI pixels) a marker has to be for its name in "Near crosshair" mode
    private static final int NAME_RADIUS = 40;

    private static Waypoints instance;

    private final KeySetting addKey = add(new KeySetting("waypoint_add", "Add waypoint", InputConstants.KEY_B), "Keybinds");
    private final KeySetting listKey = add(new KeySetting("waypoint_list", "Open waypoints", InputConstants.KEY_U), "Keybinds");

    private final ChoiceSetting names = add(new ChoiceSetting("names", "Show names", NEAR, ALWAYS, NEAR, NEVER), "Markers");
    private final BoolSetting distance = add(new BoolSetting("distance", "Show distance", true), "Markers");
    private final IntSetting scale = add(new IntSetting("scale", "Marker size", 10, 5, 20, 1, "x").decimals(1), "Markers");
    private final IntSetting maxDistance = add(new IntSetting("maxDistance", "Hide beyond (0 = never)", 0, 0, 10000, 250, " blocks"), "Markers");
    private final IntSetting nameDistance = add(new IntSetting("nameDistance", "Hide names beyond (0 = never)", 0, 0, 10000, 250, " blocks"), "Markers");
    private final BoolSetting beam = add(new BoolSetting("beam", "Light beam", true), "Markers");
    private final BoolSetting crossDimension = add(new BoolSetting("crossDimension", "Overworld/Nether in each other (x8)", true), "Markers");

    private final BoolSetting deathPoint = add(new BoolSetting("death", "Mark where you died", true), "Death");
    private final BoolSetting clearDeath = add(new BoolSetting("clearDeath", "Remove it once you get back", true), "Death");

    private boolean wasDead;

    public Waypoints() {
        super("waypoints", "Waypoints", Category.MISC,
                "Save places with a key (B by default) and see them on screen; U opens the list. Also marks where you died.");
        instance = this;
        setEnabled(true);
    }

    public static Waypoints active() {
        Waypoints m = instance;
        return m != null && m.enabled() ? m : null;
    }

    /* ── keys and death marker (every client tick) ── */

    @Override
    protected void onEnable() {
        // presses made while off don't all fire at once now
        while (addKey.mapping().consumeClick()) { }
        while (listKey.mapping().consumeClick()) { }
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        while (addKey.mapping().consumeClick()) {
            if (mc.player != null) quickAdd(mc);
        }
        while (listKey.mapping().consumeClick()) {
            if (mc.player != null && Compat.currentScreen(mc) == null) Compat.setScreen(mc, new WaypointsScreen(null));
        }
        LocalClientPlayerEntity player = mc.player;
        if (player == null) {
            wasDead = false;
            return;
        }
        boolean dead = !player.isAlive() || player.getHealth() <= 0;
        if (dead && !wasDead && deathPoint.get()) markDeath(player);
        wasDead = dead;
        if (!dead && clearDeath.get()) clearReachedDeath(player);
    }

    private void quickAdd(Minecraft mc) {
        Waypoint w = add(mc.player, null);
        mc.gui.setOverlayMessage("Waypoint \"" + w.name + "\" added · " + Keys.display(listKey.get()) + " to edit", false);
    }

    /** A new waypoint where {@code player} stands; {@code name} null picks the next "Waypoint N". */
    public static Waypoint add(LocalClientPlayerEntity player, String name) {
        List<Waypoint> list = WaypointStore.current();
        int n = 0;
        for (Waypoint w : list) if (!w.death) n++;
        if (name == null) {
            // past any number already taken, so deleting "Waypoint 1" doesn't make the next one a second "Waypoint 2"
            int k = n + 1;
            while (named(list, "Waypoint " + k)) k++;
            name = "Waypoint " + k;
        }
        Waypoint w = new Waypoint(name, MathHelper.floor(player.x), MathHelper.floor(player.y), MathHelper.floor(player.z),
                dimension(), PALETTE[n % PALETTE.length]);
        list.add(w);
        WaypointStore.save();
        return w;
    }

    private static boolean named(List<Waypoint> list, String name) {
        for (Waypoint w : list) if (w.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    private void markDeath(LocalClientPlayerEntity player) {
        List<Waypoint> list = WaypointStore.current();
        for (Iterator<Waypoint> it = list.iterator(); it.hasNext(); ) if (it.next().death) it.remove();
        Waypoint w = new Waypoint("Death", MathHelper.floor(player.x), MathHelper.floor(player.y), MathHelper.floor(player.z),
                dimension(), DEATH_COLOR);
        w.death = true;
        list.add(w);
        WaypointStore.save();
    }

    private static void clearReachedDeath(LocalClientPlayerEntity player) {
        List<Waypoint> list = WaypointStore.current();
        String dim = dimension();
        boolean changed = false;
        for (Iterator<Waypoint> it = list.iterator(); it.hasNext(); ) {
            Waypoint w = it.next();
            if (w.death && w.dim.equals(dim) && player.squaredDistanceTo(w.x + 0.5, w.y, w.z + 0.5) < 4 * 4) {
                it.remove();
                changed = true;
            }
        }
        if (changed) WaypointStore.save();
    }

    /** The modern dimension path for the current world: overworld, the_nether or the_end. */
    public static String dimension() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.world == null) return OVERWORLD;
        int id = mc.world.dimension.getId();
        return id == -1 ? NETHER : id == 1 ? END : OVERWORLD;
    }

    /** Block position of {@code w} as seen from dimension {@code dim}, or null when it doesn't show there. */
    public double[] positionIn(Waypoint w, String dim) {
        if (w.dim.equals(dim)) return new double[] {w.x, w.y, w.z};
        if (!crossDimension.get()) return null;
        if (w.dim.equals(OVERWORLD) && dim.equals(NETHER)) return new double[] {w.x / 8.0, w.y, w.z / 8.0};
        if (w.dim.equals(NETHER) && dim.equals(OVERWORLD)) return new double[] {w.x * 8.0, w.y, w.z * 8.0};
        return null;
    }

    /* ── markers (drawn at the end of the world pass, under the hand and HUD) ── */

    private static final class Marker {
        final Waypoint w;
        final float x, y;
        final double dist;

        Marker(Waypoint w, float x, float y, double dist) {
            this.w = w;
            this.x = x;
            this.y = y;
            this.dist = dist;
        }
    }

    public static void renderWorldLast(Minecraft mc, float partialTicks) {
        Waypoints m = active();
        if (m == null || mc.world == null || mc.player == null || mc.options.hideGui) return;
        List<Waypoint> list = dev.dusk.client.waypoints.ChatWaypoints.with(WaypointStore.current());
        if (list.isEmpty()) return;
        float[] mvp = captureMatrix();
        Window window = new Window(mc);
        int w = window.getWidth(), h = window.getHeight();

        GlStateManager.pushMatrix();
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0, w, h, 0, -100, 100);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.loadIdentity();
        GlStateManager.disableDepthTest();
        GlStateManager.depthMask(false);
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.enableBlend();
        GlStateManager.enableTexture();
        try {
            m.draw(mc, list, mvp, w, h);
        } finally {
            GlStateManager.depthMask(true);
            GlStateManager.enableDepthTest();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            GlStateManager.color4f(1f, 1f, 1f, 1f);
        }
    }

    private void draw(Minecraft mc, List<Waypoint> list, float[] mvp, int width, int height) {
        String dim = dimension();
        double px = mc.getEntityRenderDispatcher().cameraX, py = mc.getEntityRenderDispatcher().cameraY,
                pz = mc.getEntityRenderDispatcher().cameraZ;
        int limit = maxDistance.get();
        List<Marker> markers = new ArrayList<Marker>();
        for (Waypoint w : list) {
            if (!w.visible) continue;
            double[] pos = positionIn(w, dim);
            if (pos == null) continue;
            double x = pos[0] + 0.5, y = pos[1] + 1.0, z = pos[2] + 0.5;
            double dist = Math.sqrt((x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz));
            if (dist < 2 || (limit > 0 && dist > limit)) continue;
            float[] s = project(mvp, x - px, y - py, z - pz, width, height);
            if (s == null || s[0] < -50 || s[0] > width + 50 || s[1] < -50 || s[1] > height + 50) continue;
            markers.add(new Marker(w, s[0], s[1], dist));
        }
        if (beam.get()) {
            for (Waypoint w : list) {
                if (!w.visible) continue;
                double[] pos = positionIn(w, dim);
                if (pos != null) drawBeam(mvp, width, height, w, pos, px, py, pz, limit);
            }
        }
        // far first, so nearer markers draw over them
        Collections.sort(markers, new Comparator<Marker>() {
            @Override
            public int compare(Marker a, Marker b) { return Double.compare(b.dist, a.dist); }
        });
        Canvas c = new Canvas(mc);
        float s = scale.get() / 10F;
        float cx = width / 2F, cy = height / 2F;
        int nameLimit = nameDistance.get();
        for (Marker mk : markers) {
            boolean near = Math.abs(mk.x - cx) < NAME_RADIUS && Math.abs(mk.y - cy) < NAME_RADIUS;
            boolean showName = (names.is(ALWAYS) || (names.is(NEAR) && near)) && (nameLimit <= 0 || mk.dist <= nameLimit);
            drawMarker(mc, c, mk, s, showName);
        }
    }

    private static final int BEAM_HEIGHT = 256, BEAM_SEGMENTS = 16;

    /**
     * A thin column of the waypoint's colour from its block up into the sky,
     * projected in pieces so it bends correctly at the screen edges. It fades
     * in from 8 blocks away, so it doesn't stand in your face on arrival.
     */
    private void drawBeam(float[] mvp, int width, int height, Waypoint w, double[] pos, double px, double py, double pz, int limit) {
        double x = pos[0] + 0.5 - px, z = pos[2] + 0.5 - pz;
        double flat = Math.sqrt(x * x + z * z);
        if (limit > 0 && flat > limit) return;
        float fade = (float) Math.max(0, Math.min(1, (flat - 8) / 24.0));
        if (fade <= 0) return;
        int color = ((int) (fade * 0x90) << 24) | (w.color & 0xFFFFFF);
        double y0 = pos[1] - py, step = (double) BEAM_HEIGHT / BEAM_SEGMENTS;
        float[] a = project(mvp, x, y0, z, width, height);
        for (int i = 1; i <= BEAM_SEGMENTS; i++) {
            float[] b = project(mvp, x, y0 + i * step, z, width, height);
            if (a != null && b != null) line(a[0], a[1], b[0], b[1], 2, color);
            a = b;
        }
    }

    private void drawMarker(Minecraft mc, Canvas c, Marker mk, float s, boolean showName) {
        c.push();
        c.translate(mk.x, mk.y);
        c.scale(s, s);
        c.push();
        GlStateManager.rotatef(45, 0, 0, 1);
        c.fill(-4, -4, 4, 4, 0xC0000000);
        c.fill(-3, -3, 3, 3, mk.w.color | 0xFF000000);
        c.pop();

        String label = showName ? mk.w.name : "";
        String dist = distance.get() ? formatDistance(mk.dist) : "";
        if (!label.isEmpty() || !dist.isEmpty()) {
            String gap = !label.isEmpty() && !dist.isEmpty() ? " " : "";
            int lh = mc.textRenderer.fontHeight;
            int lw = mc.textRenderer.getWidth(label), total = lw + mc.textRenderer.getWidth(gap + dist);
            int x0 = -total / 2, y0 = -8 - lh - 2;
            c.fill(x0 - 2, y0 - 2, x0 + total + 2, y0 + lh, 0x80000000);
            if (!label.isEmpty()) c.text(label, x0, y0, 0xFFFFFFFF, false);
            if (!dist.isEmpty()) c.text(gap + dist, x0 + lw, y0, 0xFFB8B8B8, false);
        }
        c.pop();
    }

    public static String formatDistance(double d) {
        return d >= 10000 ? Math.round(d / 100) / 10.0 + "km" : Math.round(d) + "m";
    }

    /** A {@code w}-wide quad from (x1, y1) to (x2, y2). */
    private static void line(float x1, float y1, float x2, float y2, float w, int argb) {
        float dx = x2 - x1, dy = y2 - y1, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01f) return;
        float nx = -dy / len * w / 2, ny = dx / len * w / 2;
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
        GlStateManager.enableBlend();
        GlStateManager.disableTexture();
        GlStateManager.disableAlphaTest();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        Tesselator t = Tesselator.getInstance();
        BufferBuilder buf = t.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(x1 + nx, y1 + ny, 0).color(r, g, b, a).nextVertex();
        buf.vertex(x2 + nx, y2 + ny, 0).color(r, g, b, a).nextVertex();
        buf.vertex(x2 - nx, y2 - ny, 0).color(r, g, b, a).nextVertex();
        buf.vertex(x1 - nx, y1 - ny, 0).color(r, g, b, a).nextVertex();
        t.end();
        GlStateManager.enableAlphaTest();
        GlStateManager.enableTexture();
        GlStateManager.color4f(1, 1, 1, 1);
    }

    // LWJGL 2 only accepts direct buffers for GL reads; used on the render thread only.
    private static final FloatBuffer PROJ = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer MODEL = BufferUtils.createFloatBuffer(16);

    /** Projection * modelview as the world pass left it. */
    private static float[] captureMatrix() {
        PROJ.clear();
        MODEL.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJ);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODEL);
        float[] mvp = new float[16];
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += PROJ.get(k * 4 + row) * MODEL.get(col * 4 + k);
                mvp[col * 4 + row] = sum;
            }
        }
        return mvp;
    }

    /** A camera-relative point to screen coordinates, or null when behind the camera. */
    private static float[] project(float[] mvp, double x, double y, double z, int w, int h) {
        double cw = mvp[3] * x + mvp[7] * y + mvp[11] * z + mvp[15];
        if (cw <= 0.0001) return null;
        double cx = mvp[0] * x + mvp[4] * y + mvp[8] * z + mvp[12];
        double cy = mvp[1] * x + mvp[5] * y + mvp[9] * z + mvp[13];
        return new float[] {(float) ((cx / cw * 0.5 + 0.5) * w), (float) ((0.5 - cy / cw * 0.5) * h)};
    }
}
