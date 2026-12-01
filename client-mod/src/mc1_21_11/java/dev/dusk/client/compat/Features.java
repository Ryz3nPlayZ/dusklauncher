package dev.dusk.client.compat;

/**
 * Which version-bound modules this game version carries, by module id.
 * 1.21.11+ has them all; the older layers list the ones ported to them.
 */
public final class Features {
    private Features() {}

    public static boolean has(String id) {
        return true;
    }
}
