package dev.dusk.client.compat;

import net.minecraft.client.Minecraft;

import java.nio.file.Path;

/**
 * 1.21.1–1.21.5 have no cube-map texture to load a capture into, so the lobby
 * shows the vanilla panorama there instead of the last world.
 */
public final class LobbyCompat {
    public static volatile boolean capturing;
    public static volatile boolean showing;

    private LobbyCompat() {}

    public static boolean backdropSupported() {
        return false;
    }

    public static void capture(Minecraft mc, Path dir) {}

    public static long stamp(Path dir) {
        return 0;
    }

    public static boolean refresh(Minecraft mc, Path dir) {
        return false;
    }

    public static boolean ready() {
        return false;
    }
}
