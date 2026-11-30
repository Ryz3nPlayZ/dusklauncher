package dev.dusk.client;

import dev.dusk.client.modules.misc.Waypoints;
import dev.dusk.client.render.ColorGradeRenderer;
import dev.dusk.client.util.Guard;
import net.minecraft.client.Minecraft;

/** The render extras' world-last work: Color Saturation's grade, then the waypoint markers on top. */
public final class RenderExtrasEvents {
    private RenderExtrasEvents() {}

    public static void worldLast(final float partialTicks) {
        Guard.run("Color Saturation", null, ColorGradeRenderer::render);
        Guard.run("Waypoints", Waypoints.active(), () -> Waypoints.renderWorldLast(Minecraft.getInstance(), partialTicks));
    }
}
