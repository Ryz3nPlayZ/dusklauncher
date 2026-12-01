package dev.dusk.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * Item Physics on 1.21.1-1.21.4, which have no item model bounding box: the
 * ground transform stands in for it. A block model is a unit cube about the
 * origin; a flat item is 1/16 thick and gets tipped onto its back, so its
 * depth becomes its height. Close for vanilla-shaped models; an odd custom
 * model may sit a little high or low.
 */
public final class ItemPhysicsRest {
    /** Just above the ground, so a flat item doesn't flicker into it. */
    private static final float CLEARANCE = 0.002f;

    private ItemPhysicsRest() {}

    /** Height to lift the model by so its underside touches the ground. */
    public static float lift(ItemTransform ground, boolean gui3d) {
        float bottom = gui3d
                ? ground.translation.y() - 0.5f * ground.scale.y()
                : ground.translation.z() - ground.scale.z() / 32f;
        return -bottom + CLEARANCE;
    }

    /** Face up: the model's depth axis now points at the sky, so extra copies stack into a pile. */
    public static void layFlat(PoseStack pose) {
        Quaternionf faceUp = new Quaternionf().rotationX(-Mth.HALF_PI);
        PoseStack.Pose last = pose.last();
        last.pose().rotate(faceUp);
        last.normal().rotate(faceUp);
    }
}
