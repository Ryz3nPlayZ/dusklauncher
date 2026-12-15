package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;

/**
 * Skips drawing the world border's striped wall (WorldBorderMixin). The
 * border itself still stops you; only the picture goes.
 */
public class HideWorldBorder extends Module {
    private static HideWorldBorder instance;

    public HideWorldBorder() {
        super("hideworldborder", "Hide World Border", Category.RENDER,
                "Stops the world border's striped wall from drawing.");
        instance = this;
    }

    public static boolean active() {
        HideWorldBorder m = instance;
        return m != null && m.enabled();
    }
}
