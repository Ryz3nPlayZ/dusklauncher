package dev.dusk.client.modules.render;

import dev.dusk.client.module.Module;

/** OneClient's "Hide World Border": stops the striped world border wall from drawing. */
public class HideWorldBorder extends Module {
    private static HideWorldBorder instance;

    public HideWorldBorder() {
        super("hideworldborder", "Hide World Border", Category.RENDER,
                "Stops the striped world border wall from drawing.");
        instance = this;
    }

    public static boolean active() {
        return instance != null && instance.enabled();
    }
}
