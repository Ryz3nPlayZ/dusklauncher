package dev.dusk.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.dusk.client.modules.render.Hitbox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Hitboxes module's box pass before 1.21.11's gizmos, as Combat Hitboxes
 * (sootysplash/combat-hitboxes, Apache-2.0) does on these versions: vanilla's
 * client box is replaced by lines drawn here, and the lines batch is flushed
 * straight away so {@link #lineWidth} can size just these lines (see
 * HitboxLineWidthMixin). The pose is the entity's render position, so every
 * box is relative to the entity. No point marker and no arrow head: the look
 * direction is always a line here.
 */
public final class HitboxDraw {
    /** Width the line shader uses while a hitbox flush runs; 0 leaves vanilla's. */
    public static float lineWidth;

    private HitboxDraw() {}

    public static void draw(PoseStack pose, Entity entity, float partialTick, MultiBufferSource.BufferSource buffers) {
        Hitbox m = Hitbox.instance();
        if (m.hideFireworks.get() && entity instanceof FireworkRocketEntity) return;
        if (m.hideItems.get() && entity instanceof ItemEntity) return;

        Minecraft mc = Minecraft.getInstance();
        float width = m.lineWidth(mc.player != null ? mc.player.distanceTo(entity) : 0);
        AABB box = entity.getBoundingBox().move(-entity.getX(), -entity.getY(), -entity.getZ());
        int color = entity instanceof LivingEntity le && le.hurtTime != 0 && m.hurtColor.get()
                ? m.hurtBoxColor.argb()
                : m.changeTargetColor.get() && mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity() == entity
                        ? m.targetColor.argb()
                        : m.boxColor.argb();

        if (m.outline.get()) {
            HitboxLines.box(pose, buffers.getBuffer(RenderType.lines()), box, m.outlineColor.argb());
            flush(buffers, width * m.outlineScale.get() / 100f);
        }

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        HitboxLines.box(pose, lines, box, color);

        Entity vehicle = entity.getVehicle();
        if (vehicle != null) {
            float half = Math.min(vehicle.getBbWidth(), entity.getBbWidth()) / 2.0F;
            Vec3 seat = vehicle.getPassengerRidingPosition(entity).subtract(entity.position());
            HitboxLines.box(pose, lines, new AABB(seat.x - half, seat.y, seat.z - half,
                    seat.x + half, seat.y + 0.0625F, seat.z + half), 0xFFFFFF00);
        }

        float eye = entity.getEyeHeight();
        if (entity instanceof LivingEntity && m.eyeHeight.get()) {
            HitboxLines.box(pose, lines, new AABB(box.minX, box.minY + eye - 0.01F, box.minZ,
                    box.maxX, box.minY + eye + 0.01F, box.maxZ), m.eyeColor.argb());
        }

        if (entity instanceof EnderDragon dragon) {
            Vec3 origin = entity.getPosition(partialTick);
            for (var part : dragon.getSubEntities()) {
                Vec3 offset = part.getPosition(partialTick).subtract(part.position()).subtract(origin);
                HitboxLines.box(pose, lines, part.getBoundingBox().move(offset), 0xFF40FF00);
            }
        }

        if (m.lookDir.get()) {
            PoseStack.Pose last = pose.last();
            Vec3 view = entity.getViewVector(partialTick);
            int look = m.lookColor.argb();
            float nx = (float) view.x, ny = (float) view.y, nz = (float) view.z;
            lines.addVertex(last, 0f, eye, 0f).setColor(look).setNormal(last, nx, ny, nz);
            lines.addVertex(last, nx * 2f, eye + ny * 2f, nz * 2f).setColor(look).setNormal(last, nx, ny, nz);
        }

        flush(buffers, width);
    }

    private static void flush(MultiBufferSource.BufferSource buffers, float width) {
        lineWidth = width;
        try {
            buffers.endBatch(RenderType.lines());
        } finally {
            lineWidth = 0f;
        }
    }
}
