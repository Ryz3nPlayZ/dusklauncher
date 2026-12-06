package dev.dusk.client.util;

import dev.dusk.client.config.DuskConfig;
import org.lwjgl.opengl.Display;

/**
 * Sharp rendering on Retina Macs.
 *
 * <p>LWJGL 2 makes a 1x window on macOS unless asked for a high-DPI one, and
 * macOS then stretches every frame 2x, so text and menus come out soft and
 * blotchy (every 1.8.9 client has this unless it turns it on). With
 * {@code org.lwjgl.opengl.Display.enableHighDPI} set before the window is
 * made, the GL surface is in real pixels, but LWJGL still reports the window
 * size and the mouse in points. Minecraft's size is kept in pixels (the
 * window size times this scale) and the GUI mouse reads are scaled to match.
 *
 * <p>The GUI scale setting is multiplied by the same factor, so menus keep
 * their physical size and just get twice the detail. "Auto" already picks
 * from the pixel size.
 *
 * <p>Under Pylon (the SDL window the launcher adds) LWJGL's flag means
 * nothing: Pylon is asked for its high-density window instead, and then
 * already reports the size and the mouse in pixels, so only the GUI scale is
 * multiplied.
 */
public final class HiDpi {
    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase().startsWith("mac");
    private static boolean enabled;
    private static final Object PYLON = pylon();
    private static java.lang.reflect.Method pylonDensity;

    private HiDpi() {}

    /** Before Display.create: asks LWJGL for a pixel-sized surface if the setting allows. */
    public static void beforeCreate() {
        if (!MAC) return;
        try {
            enabled = DuskConfig.get().retinaFull;
        } catch (Throwable t) {
            enabled = false;
        }
        if (!enabled) return;
        System.setProperty("org.lwjgl.opengl.Display.enableHighDPI", "true");
        if (PYLON != null) {
            try {
                PYLON.getClass().getMethod("setHighPixelDensity", boolean.class).invoke(PYLON, true);
            } catch (ReflectiveOperationException | RuntimeException e) {
                enabled = false;
            }
        }
    }

    private static Object pylon() {
        try {
            return Class.forName("pl.tomgirl.pylon.window.DisplaySdl").getMethod("instance").invoke(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** What LWJGL's window size and mouse are multiplied by to get pixels: 2 on a Retina screen, 1 elsewhere, when off, or under Pylon. */
    public static int scale() {
        if (!enabled || PYLON != null) return 1;
        try {
            float f = Display.getPixelScaleFactor();
            return f >= 1f ? Math.round(f) : 1;
        } catch (Throwable t) {
            return 1;
        }
    }

    public static int width() {
        return Display.getWidth() * scale();
    }

    public static int height() {
        return Display.getHeight() * scale();
    }

    /** A mouse coordinate from LWJGL (points) in pixels, like Minecraft's display size. */
    public static int mouse(int points) {
        return points * scale();
    }

    /** Game pixels per screen point: 2 on a Retina screen with this on, else 1. */
    public static int density() {
        if (!enabled || PYLON == null) return scale();
        try {
            if (pylonDensity == null) pylonDensity = PYLON.getClass().getMethod("getPixelDensity");
            float f = (Float) pylonDensity.invoke(PYLON);
            return f >= 1f ? Math.round(f) : 1;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 1;
        }
    }

    /** The GUI scale option with the pixel factor folded in; 0 (auto) stays auto. */
    public static int guiScale(int option) {
        return option == 0 ? 0 : option * density();
    }
}
