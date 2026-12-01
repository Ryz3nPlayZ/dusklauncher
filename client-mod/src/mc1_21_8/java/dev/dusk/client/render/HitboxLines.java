package dev.dusk.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.world.phys.AABB;

/** Version seam for HitboxDraw: 1.21.2–1.21.8 take the whole PoseStack. */
public final class HitboxLines {
    private HitboxLines() {}

    public static void box(PoseStack pose, VertexConsumer lines, AABB box, int argb) {
        ShapeRenderer.renderLineBox(pose, lines, box,
                (argb >> 16 & 0xFF) / 255f, (argb >> 8 & 0xFF) / 255f, (argb & 0xFF) / 255f, (argb >>> 24) / 255f);
    }
}
