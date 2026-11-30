package dev.dusk.metal;

import com.mojang.blaze3d.shaders.ShaderSource;
import org.lwjgl.glfw.GLFWNativeCocoa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/**
 * Decides once, before the game window exists, whether the game renders through Metal. A window made for Metal has no
 * OpenGL context, so there is no falling back after that point; every check that can fail runs first.
 * Turn it off with -Dduskmetal.disable=true.
 */
public final class DuskMetal {
	public static final Logger LOGGER = LoggerFactory.getLogger("DuskMetal");

	private static boolean decided;
	private static boolean enabled;
	private static long ctx;
	private static String deviceName = "Apple GPU";
	private static int metalVersion = 3;
	private static boolean validation;
	private static long layer;
	private static boolean vsync = true;
	private static int width;
	private static int height;
	private static MetalDevice device;

	private DuskMetal() {
	}

	/** Called right before the window is created. */
	public static synchronized boolean enabled() {
		if (!decided) {
			decided = true;
			enabled = tryInit();
		}
		return enabled;
	}

	private static boolean tryInit() {
		if (Boolean.getBoolean("duskmetal.disable") || "1".equals(System.getenv("DUSKMETAL_DISABLE"))) {
			LOGGER.info("Metal is turned off (-Dduskmetal.disable); using OpenGL");
			return false;
		}
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String arch = System.getProperty("os.arch", "");
		if (!os.contains("mac") || !arch.equals("aarch64")) {
			LOGGER.info("Metal needs macOS on Apple silicon; using OpenGL");
			return false;
		}
		try {
			MetalNative.load();
			validation = Boolean.getBoolean("duskmetal.validation");
			long dev = MetalNative.deviceCreate(validation);
			if (dev == 0L) {
				LOGGER.warn("No Metal device; using OpenGL");
				return false;
			}
			try {
				deviceName = MetalNative.deviceName(dev);
				if (!MetalNative.deviceSupportsMetal3(dev)) {
					LOGGER.warn("{} does not support Metal 3; using OpenGL", deviceName);
					return false;
				}
				boolean metal4 = MetalNative.deviceSupportsMetal4(dev) && !Boolean.getBoolean("duskmetal.noMetal4");
				try {
					ctx = MetalNative.contextCreate(dev, validation, metal4);
				} catch (MetalInitException e) {
					if (!metal4) {
						throw e;
					}
					LOGGER.warn("Metal 4 context failed ({}); retrying with Metal 3", e.getMessage());
					metal4 = false;
					ctx = MetalNative.contextCreate(dev, validation, false);
				}
				metalVersion = metal4 ? 4 : 3;
			} finally {
				MetalNative.release(dev);
			}
			LOGGER.info("Rendering with Metal {} on {}", metalVersion, deviceName);
			return true;
		} catch (MetalInitException | RuntimeException | LinkageError e) {
			LOGGER.error("Metal could not start; using OpenGL", e);
			ctx = 0L;
			return false;
		}
	}

	/** The window exists; give it a Metal layer. */
	public static void attachWindow(long window, int framebufferWidth, int framebufferHeight) {
		long nsWindow = GLFWNativeCocoa.glfwGetCocoaWindow(window);
		layer = MetalNative.glfwAttachLayer(nsWindow);
		if (layer == 0L) {
			throw new IllegalStateException("Could not attach a Metal layer to the game window");
		}
		resize(framebufferWidth, framebufferHeight);
	}

	public static void resize(int framebufferWidth, int framebufferHeight) {
		if (framebufferWidth <= 0 || framebufferHeight <= 0 || layer == 0L) {
			return;
		}
		width = framebufferWidth;
		height = framebufferHeight;
		MetalNative.layerConfigure(ctx, layer, width, height, vsync);
	}

	public static void setVsync(boolean on) {
		vsync = on;
		if (layer != 0L && width > 0) {
			MetalNative.layerConfigure(ctx, layer, width, height, vsync);
		}
	}

	public static MetalDevice createDevice(ShaderSource shaderSource, boolean labels) {
		device = new MetalDevice(ctx, deviceName, validation, labels, metalVersion, shaderSource);
		return device;
	}

	public static void endFrame() {
		device.endFrame();
	}
}
