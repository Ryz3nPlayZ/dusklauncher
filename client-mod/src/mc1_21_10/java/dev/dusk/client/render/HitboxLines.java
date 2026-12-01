package dev.dusk.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;

/** Version seam for HitboxDraw: the line-box helper moved twice before 1.21.11. */
public final class HitboxLines {
    private HitboxLines() {}

    public static void box(PoseStack pose, VertexConsumer lines, AABB box, int argb) {
        ShapeRenderer.renderLineBox(pose.last(), lines, box,
                ARGB.redFloat(argb), ARGB.greenFloat(argb), ARGB.blueFloat(argb), ARGB.alphaFloat(argb));
    }
}
