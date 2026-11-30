package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;

/**
 * Dropped items lie flat on the ground instead of bobbing and spinning.
 * 1.8.9 port: ItemPhysicsMixin reworks ItemEntityRenderer's bob and spin
 * for items at rest on the ground.
 */
public class ItemPhysics extends Module {
    private static ItemPhysics instance;

    public ItemPhysics() {
        super("itemphysics", "Item Physics", Category.RENDER,
                "Dropped items lie flat on the ground instead of floating and spinning.");
        instance = this;
    }

    public static boolean on() {
        return instance != null && instance.enabled();
    }
}
