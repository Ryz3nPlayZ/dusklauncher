package dev.dusk.client.modules.render;

import com.mojang.authlib.GameProfile;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.module.setting.KeySetting;
import dev.dusk.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.KeyBinding;
import net.minecraft.entity.living.attribute.EntityAttributes;
import net.minecraft.util.math.Box;
import net.minecraft.entity.living.player.HungerManager;
import net.minecraft.util.math.MathHelper;
import net.minecraft.client.entity.living.player.Input;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.input.Keyboard;

import java.util.List;

/**
 * Freecam: F4 lifts the camera off your player so you can fly it around
 * while you stand still. Movement keys steer the camera, your player gets no
 * input and can't attack or use items. The camera collides with blocks, so
 * it can't see through walls; "Fly through blocks" lifts that in
 * singleplayer only. Ends on death, world change, or F4 again.
 *
 * 1.8.9 port: the camera is a client-only player entity (never added to the
 * world) set as the render view entity, so terrain, culling, sounds and the
 * crosshair ray all follow it the way vanilla's spectator view does. The
 * HUD reads health/food/armour off the view entity, so the camera mirrors
 * the real player's. Independent implementation.
 */
public class Freecam extends Module {
    private static Freecam active;

    private final KeySetting toggleKey = add(new KeySetting("freecam", "Freecam key", Keyboard.KEY_F4), "Keybinds");
    private final IntSetting speed = add(new IntSetting("speed", "Fly speed", 10, 1, 50, 1, " b/s"), "Movement");
    private final BoolSetting followLook = add(new BoolSetting("followLook", "Fly where you look", false), "Movement");
    private final BoolSetting noclip = add(new BoolSetting("noclip", "Fly through blocks (singleplayer)", false), "Movement");

    private Camera camera;
    private World level;
    private Input savedInput;
    private int savedView;
    private double vx, vy, vz;
    private float yaw, pitch;

    public Freecam() {
        super("freecam", "Freecam", Category.RENDER,
                "Press F4 to fly the camera around while your player stays put.");
        setEnabled(true);
    }

    /** The module while it owns the camera, else null. */
    public static Freecam active() { return active; }

    /** Mouse movement, in the units {@code EntityPlayerSP.setAngles} takes. */
    public void turn(float dYaw, float dPitch) {
        yaw += dYaw * 0.15F;
        pitch = MathHelper.clamp(pitch - dPitch * 0.15F, -90F, 90F);
        if (camera != null) {
            camera.yaw = camera.lastYaw = camera.headYaw = camera.lastHeadYaw = yaw;
            camera.pitch = camera.lastPitch = pitch;
        }
    }

    /** The toggle key and the camera's movement, every client tick. */
    public void tickKeys(Minecraft mc) {
        LocalClientPlayerEntity player = mc.player;
        while (toggleKey.binding().consumeClick()) {
            // a key shared with freelook stays freelook's
            if (player == null || mc.world == null || !enabled() || Freelook.usesKey(toggleKey.binding())) continue;
            if (active == this) stop(); else start(mc, player);
            mc.gui.setOverlayMessage(active == this ? "Freecam on" : "Freecam off", false);
        }
        if (active != this) return;
        if (player == null || !enabled() || player.removed || player.getHealth() <= 0 || mc.world != level
                || mc.getCamera() != camera) {
            stop();
            return;
        }
        mirror(player);
        move(mc);
    }

    @Override
    protected void onDisable() {
        if (active == this) stop();
    }

    private void start(Minecraft mc, LocalClientPlayerEntity player) {
        level = mc.world;
        camera = new Camera(level, player.getGameProfile());
        camera.inventory = player.inventory; // hotbar and armour bar read the view entity
        double ex = player.x, ey = player.y + player.getEyeHeight(), ez = player.z;
        yaw = player.yaw;
        pitch = player.pitch;
        camera.place(ex, ey, ez, true);
        turn(0, 0);
        mirror(player);
        vx = vy = vz = 0;

        savedInput = player.input;
        Input still = new Input();
        still.sneaking = savedInput != null && savedInput.sneaking; // stay crouched on an edge
        player.input = still;
        if (mc.interactionManager != null) mc.interactionManager.stopMiningBlock();

        savedView = mc.options.perspective;
        mc.options.perspective = 0;
        active = this;
        mc.setCamera(camera);
    }

    private void stop() {
        if (active != this) return;
        active = null;
        Minecraft mc = Minecraft.getInstance();
        LocalClientPlayerEntity player = mc.player;
        if (player != null) {
            if (savedInput != null && player.input != savedInput) player.input = savedInput;
            if (mc.getCamera() == camera) mc.setCamera(player);
        }
        if (mc.options.perspective == 0) mc.options.perspective = savedView;
        savedInput = null;
        camera = null;
        level = null;
    }

    /** What the HUD reads off the view entity: health, absorption, air, food (via {@link Camera}). */
    private void mirror(LocalClientPlayerEntity player) {
        camera.getAttribute(EntityAttributes.MAX_HEALTH).setBase(player.getMaxHealth());
        camera.setHealth(player.getHealth());
        camera.setAbsorption(player.getAbsorption());
        camera.setBreath(player.getBreath());
    }

    private static boolean held(KeyBinding k) {
        return Keys.isDown(k.getKeyCode());
    }

    private void move(Minecraft mc) {
        GameOptions o = mc.options;
        // physical keys: vanilla's key state can be latched by Toggle Sprint/Sneak
        boolean free = mc.screen == null;
        float forward = !free ? 0 : (held(o.forwardKey) ? 1 : 0) - (held(o.backKey) ? 1 : 0);
        float left = !free ? 0 : (held(o.leftKey) ? 1 : 0) - (held(o.rightKey) ? 1 : 0);
        float up = !free ? 0 : (held(o.jumpKey) ? 1 : 0) - (held(o.sneakKey) ? 1 : 0);

        float yawRad = yaw * (float) Math.PI / 180F;
        float sin = MathHelper.sin(yawRad), cos = MathHelper.cos(yawRad);
        double ax, ay, az;
        if (followLook.get()) {
            Vec3d look = camera.getLookVector();
            ax = look.x; ay = look.y; az = look.z;
        } else {
            ax = -sin; ay = 0; az = cos;
        }
        double wx = ax * forward + cos * left, wy = ay * forward + up, wz = az * forward + sin * left;
        double perTick = speed.get() / 20.0 * (free && held(o.sprintKey) ? 2.5 : 1);
        double len = Math.sqrt(wx * wx + wy * wy + wz * wz);
        double tx = 0, ty = 0, tz = 0;
        if (len > 1e-3) {
            tx = wx / len * perTick; ty = wy / len * perTick; tz = wz / len * perTick;
        }
        vx += (tx - vx) * 0.45; vy += (ty - vy) * 0.45; vz += (tz - vz) * 0.45;
        if (vx * vx + vy * vy + vz * vz < 1e-6) vx = vy = vz = 0;

        double dx = vx, dy = vy, dz = vz;
        boolean through = noclip.get() && mc.isSingleplayer();
        if (!through && (dx != 0 || dy != 0 || dz != 0)) {
            Box box = camera.box();
            List<Box> hits = level.getCollisions(camera, box.expanded(dx, dy, dz));
            for (Box bb : hits) dy = bb.intersectY(box, dy);
            box = box.moved(0, dy, 0);
            for (Box bb : hits) dx = bb.intersectX(box, dx);
            box = box.moved(dx, 0, 0);
            for (Box bb : hits) dz = bb.intersectZ(box, dz);
            if (dx != vx) vx = 0;
            if (dy != vy) vy = 0;
            if (dz != vz) vz = 0;
        }
        camera.place(camera.x + dx, camera.y + Camera.EYE + dy, camera.z + dz, false);
    }

    /**
     * The flying camera: a 0.3-block box with its eye at the centre, never
     * added to the world (so it doesn't tick, collide, render or make sound).
     */
    static final class Camera extends RemoteClientPlayerEntity {
        static final float EYE = 0.15F;

        Camera(World world, GameProfile profile) {
            super(world, profile);
            setSize(0.3F, 0.3F);
            noClip = true;
            stepHeight = 0;
        }

        /** Moves the eye to (x, y, z); {@code snap} also resets the frame interpolation. */
        void place(double x, double y, double z, boolean snap) {
            double feetY = y - EYE;
            if (snap) {
                lastX = prevX = x;
                lastY = prevY = feetY;
                lastZ = prevZ = z;
            } else {
                lastX = prevX = x;
                lastY = prevY = y;
                lastZ = prevZ = z;
            }
            setPosition(x, feetY, z);
            chunkX = MathHelper.floor(x) >> 4;
            chunkY = MathHelper.floor(feetY) >> 4;
            chunkZ = MathHelper.floor(z) >> 4;
        }

        Box box() {
            return getShape();
        }

        @Override
        public float getEyeHeight() {
            return EYE;
        }

        @Override
        protected boolean makesSteps() {
            return false;
        }

        @Override
        public HungerManager getHungerManager() {
            LocalClientPlayerEntity p = Minecraft.getInstance().player;
            return p != null ? p.getHungerManager() : super.getHungerManager();
        }

        @Override
        public boolean isSpectator() {
            return false;
        }
    }
}
