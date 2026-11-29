package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.Fmt;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.world.HitResult;
import net.minecraft.util.math.Vec3d;

/** How far away the last entity you hit was, back to 0 five seconds later. */
public class Reach extends TextHud {
    private final IntSetting digits = add(new IntSetting("digits", "Decimals", 2, 0, 4));

    private static double reach;
    private static long lastHitMs = -1;

    public Reach() {
        super("reach", "Reach", "Distance to the last entity you attacked.");
        setPosition(150, 93);
    }

    /**
     * Every attack the game sends (from Forge's AttackEntityEvent), measured
     * where it hit: the crosshair's spot on the target, or else where the look
     * line enters its box, or its nearest point.
     */
    public static void onAttack(PlayerEntity player, Entity target) {
        if (!(target instanceof LivingEntity)) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3d eye = player.getEyePosition(1);
        Box box = target.getShape().grown(target.getPickRadius(),
                target.getPickRadius(), target.getPickRadius());
        Vec3d at = null;
        HitResult hit = mc.crosshairTarget;
        if (hit != null && hit.type == HitResult.Type.ENTITY && hit.entity == target) {
            at = hit.facePos;
        } else if (!box.contains(eye)) {
            Vec3d look = player.getRotationVector(1);
            HitResult clip = box.clip(eye, eye.add(look.x * 8, look.y * 8, look.z * 8));
            if (clip != null) at = clip.facePos;
        }
        if (at == null) {
            at = new Vec3d(clamp(eye.x, box.minX, box.maxX), clamp(eye.y, box.minY, box.maxY),
                    clamp(eye.z, box.minZ, box.maxZ));
        }
        reach = at.distanceTo(eye);
        lastHitMs = System.currentTimeMillis();
    }

    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; }

    @Override
    protected String text(HudContext ctx) {
        if (ctx.player() == null) return null;
        double shown = lastHitMs == -1 || System.currentTimeMillis() - lastHitMs > 5000 ? 0 : reach;
        return Fmt.fixed(shown, digits.get()) + " blocks";
    }

    @Override
    protected String sample() { return Fmt.fixed(0.0, digits.get()) + " blocks"; }
}
