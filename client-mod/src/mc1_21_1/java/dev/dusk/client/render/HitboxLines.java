package dev.dusk.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.AABB;

/** Version seam for HitboxDraw: 1.21–1.21.1 keep the line box on LevelRenderer. */
public final class HitboxLines {
    private HitboxLines() {}

    public static void box(PoseStack pose, VertexConsumer lines, AABB box, int argb) {
        LevelRenderer.renderLineBox(pose, lines, box,
                (argb >> 16 & 0xFF) / 255f, (argb >> 8 & 0xFF) / 255f, (argb & 0xFF) / 255f, (argb >>> 24) / 255f);
    }
}
