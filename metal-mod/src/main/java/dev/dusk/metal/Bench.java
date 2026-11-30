package dev.dusk.metal;

import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * Dev benchmark, off unless DUSKMETAL_BENCH=seconds is set. Once the player is in a world with no screen open, it
 * fixes the camera, waits out chunk loading, records every frame time for the given seconds, writes a summary and
 * quits. Runs the same way on Metal and on OpenGL so the two can be compared.
 */
public final class Bench {
	private static final int SECONDS = parse(System.getenv("DUSKMETAL_BENCH"));
	private static final long WARMUP_NANOS = 20_000_000_000L;

	private static long inWorldSince;
	private static long last;
	private static long[] frames = new long[1 << 16];
	private static int count;
	private static boolean done;
	private static double gpuStart;
	private static long[] encoderCounts = new long[3];

	private Bench() {
	}

	private static int parse(String value) {
		try {
			return value == null ? 0 : Integer.parseInt(value.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** Called once per presented frame, on the render thread. */
	public static void frame() {
		if (SECONDS <= 0 || done) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		long now = System.nanoTime();
		if (mc.level == null || mc.player == null || mc.screen != null) {
			inWorldSince = 0L;
			count = 0;
			last = 0L;
			return;
		}
		if (inWorldSince == 0L) {
			inWorldSince = now;
			mc.player.setYRot(45.0F);
			mc.player.setXRot(10.0F);
			fixWorld(mc);
			return;
		}
		if (now - inWorldSince < WARMUP_NANOS) {
			return;
		}
		if (count == 0 && last == 0L) {
			fixWorld(mc);
			shot(mc);
			MetalRenderPass.SKIPS.clear();
			gpuStart = gpuSeconds();
			if (com.mojang.blaze3d.systems.RenderSystem.getDevice() instanceof MetalDevice device) {
				MetalNative.contextTakeLabelTimes(device.ctx);
				encoderCounts = MetalNative.contextEncoderCounts(device.ctx);
			}
		}
		if (count == 1) {
			MetalCommandEncoder.trace = new StringBuilder();
		} else if (count == 2 && MetalCommandEncoder.trace != null) {
			DuskMetal.LOGGER.info("BENCH frame trace:\n{}", MetalCommandEncoder.trace);
			MetalCommandEncoder.trace = null;
		}
		if (last != 0L) {
			if (count == frames.length) {
				frames = Arrays.copyOf(frames, count * 2);
			}
			frames[count++] = now - last;
		}
		last = now;
		if (now - inWorldSince >= WARMUP_NANOS + SECONDS * 1_000_000_000L) {
			done = true;
			report(mc);
			mc.stop();
		}
	}

	private static void report(Minecraft mc) {
		long[] sorted = Arrays.copyOf(frames, count);
		Arrays.sort(sorted);
		long total = 0L;
		for (long f : sorted) {
			total += f;
		}
		double avgFps = count / (total / 1e9);
		// 1% / 0.1% lows: average FPS over the slowest 1% / 0.1% of frames
		String backend = DuskMetal.enabled() ? "Metal" : "OpenGL";
		String line = String.format(Locale.ROOT,
				"backend=%s frames=%d avg_fps=%.1f median_ms=%.3f p99_ms=%.3f p999_ms=%.3f low1_fps=%.1f low01_fps=%.1f max_ms=%.3f renderDistance=%d window=%dx%d",
				backend, count, avgFps, ms(sorted, 0.5), ms(sorted, 0.99), ms(sorted, 0.999), lowFps(sorted, 0.01), lowFps(sorted, 0.001),
				sorted.length == 0 ? 0.0 : sorted[sorted.length - 1] / 1e6, mc.options.getEffectiveRenderDistance(), mc.getWindow().getWidth(),
				mc.getWindow().getHeight());
		DuskMetal.LOGGER.info("BENCH {}", line);
		if (DuskMetal.enabled()) {
			long total2 = MetalRenderPass.SKIPS.values().stream().mapToLong(java.util.concurrent.atomic.LongAdder::sum).sum();
			DuskMetal.LOGGER.info("BENCH skipped draws during the run: {}", total2);
			DuskMetal.LOGGER.info("BENCH gpu_ms_per_frame={} cpu_ms_per_frame={}", String.format(Locale.ROOT, "%.3f", (gpuSeconds() - gpuStart) * 1000.0 / count),
					String.format(Locale.ROOT, "%.3f", total / 1e6 / count));
			if (com.mojang.blaze3d.systems.RenderSystem.getDevice() instanceof MetalDevice device) {
				long[] now = MetalNative.contextEncoderCounts(device.ctx);
				DuskMetal.LOGGER.info("BENCH per frame: render encoders {} blit encoders {} merged passes {}", (now[0] - encoderCounts[0]) / (double) count,
						(now[1] - encoderCounts[1]) / (double) count, (now[2] - encoderCounts[2]) / (double) count);
				for (String entry : MetalNative.contextTakeLabelTimes(device.ctx).split("\n")) {
					int eq = entry.lastIndexOf('=');
					if (eq > 0) {
						DuskMetal.LOGGER.info("BENCH stage {} gpu_ms_per_frame={}", entry.substring(0, eq),
								String.format(Locale.ROOT, "%.3f", Double.parseDouble(entry.substring(eq + 1)) * 1000.0 / count));
					}
				}
			}
			MetalRenderPass.SKIPS.forEach((k, v) -> DuskMetal.LOGGER.info("BENCH skip {} x{}", k, v.sum()));
		}
		String out = System.getenv("DUSKMETAL_BENCH_OUT");
		if (out != null) {
			try {
				Files.writeString(Path.of(out), line + System.lineSeparator(), java.nio.file.StandardOpenOption.CREATE,
						java.nio.file.StandardOpenOption.APPEND);
			} catch (IOException e) {
				DuskMetal.LOGGER.warn("Could not write bench result: {}", e.getMessage());
			}
		}
	}

	/** Same sun, sky and weather on every run, so the two backends draw the same scene. */
	private static void fixWorld(Minecraft mc) {
		var server = mc.getSingleplayerServer();
		if (server != null) {
			server.execute(() -> {
				server.overworld().setDayTime(6000L);
				server.overworld().setWeatherParameters(1_000_000, 0, false, false);
			});
		}
	}

	private static double gpuSeconds() {
		return com.mojang.blaze3d.systems.RenderSystem.getDevice() instanceof MetalDevice device ? MetalNative.contextGpuSeconds(device.ctx) : 0.0;
	}

	private static void shot(Minecraft mc) {
		String name = "bench-" + (DuskMetal.enabled() ? "metal" : "gl") + ".png";
		net.minecraft.client.Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), 1,
				message -> DuskMetal.LOGGER.info("BENCH screenshot: {}", message.getString()));
	}

	private static double ms(long[] sorted, double q) {
		if (sorted.length == 0) {
			return 0.0;
		}
		return sorted[Math.min(sorted.length - 1, (int) (q * sorted.length))] / 1e6;
	}

	private static double lowFps(long[] sorted, double fraction) {
		int n = Math.max(1, (int) (sorted.length * fraction));
		if (sorted.length == 0) {
			return 0.0;
		}
		long sum = 0L;
		for (int i = sorted.length - n; i < sorted.length; i++) {
			sum += sorted[i];
		}
		return n / (sum / 1e9);
	}
}
