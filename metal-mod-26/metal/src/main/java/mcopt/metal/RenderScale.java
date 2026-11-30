package mcopt.metal;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import java.util.Optional;
import java.util.OptionalDouble;
import mcopt.metal.mixin.scale.ScaleOutlineAccess;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Render scale: the world is drawn into a smaller target and upscaled before the GUI (mcopt.metal.mixin.scale).
 * <ul>
 * <li>{@code mcopt.scale}: world resolution as a fraction of the window, 0.33 to 1 (1 = off, the default).</li>
 * <li>{@code mcopt.scale.fx}: upscale with MetalFX's spatial scaler (default true); false, or MetalFX unavailable, stretches
 * with a bilinear blit.</li>
 * <li>{@code mcopt.scale.sharp}: the blit fallback uses nearest instead of bilinear.</li>
 * </ul>
 */
public final class RenderScale {
	public static final float FACTOR = factor();
	public static final boolean ON = FACTOR < 0.999f;
	private static final boolean FX = !"false".equals(System.getProperty("mcopt.scale.fx"));
	private static final boolean SHARP = Boolean.getBoolean("mcopt.scale.sharp");

	private static @Nullable TextureTarget world;
	private static @Nullable TextureTarget hud;
	private static boolean fxFailed;
	private static boolean logged;

	private RenderScale() {
	}

	private static float factor() {
		try {
			float f = Float.parseFloat(System.getProperty("mcopt.scale", "1"));
			return Float.isNaN(f) ? 1 : Math.max(0.33f, Math.min(1, f));
		} catch (NumberFormatException e) {
			return 1;
		}
	}

	/** Before renderLevel: the {world, 3D-HUD depth} targets to draw into instead of main's, cleared like main is; null when off. */
	public static RenderTarget @Nullable [] begin(RenderTarget main, @Nullable Vector4f clearColor, ScaleOutlineAccess levelRenderer) {
		if (!ON) return null;
		int w = Math.max(1, Math.round(main.width * FACTOR)), h = Math.max(1, Math.round(main.height * FACTOR));
		if (world == null) {
			world = new TextureTarget("mcopt world scale", w, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
			hud = new TextureTarget("mcopt world scale hud", w, h, null, GpuFormat.D32_FLOAT);
		} else if (world.width != w || world.height != h) {
			world.resize(w, h);
			hud.resize(w, h);
		}
		if (!logged) {
			logged = true;
			System.out.println("mcopt-metal: render scale " + FACTOR + ": world drawn at " + w + "x" + h + " for a " + main.width + "x" + main.height
				+ " window" + (FX ? " (MetalFX upscale)" : " (blit upscale)"));
		}
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		encoder.clearColorAndDepthTextures(world.getColorTexture(), clearColor, world.getDepthTexture(), 0.0);
		RenderTarget outline = levelRenderer.mcopt$entityOutlineTarget();
		if (outline != null && (outline.width != w || outline.height != h)) {
			outline.resize(w, h);  // LevelRenderer.resize puts it back to the window's size
		}
		return new RenderTarget[] {world, hud};
	}

	/** Before the GUI (fields already restored): upscale the world onto main's color. */
	public static void end(RenderTarget scaled, RenderTarget main) {
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		if (FX && !fxFailed && encoder instanceof FrontendCommandEncoder fe && fe.backend() instanceof MetalEncoder me) {
			me.flushClear(scaled.getColorTexture());
			me.flushClear(main.getColorTexture());
			int r = Native.fxUpscale(me.enc, MetalBridge.textureHandle(scaled.getColorTexture()), MetalBridge.textureHandle(main.getColorTexture()));
			if (r > 0) return;
			fxFailed = true;
			System.out.println("mcopt-metal: MetalFX spatial upscale unavailable (" + r + "), stretching with a blit instead");
		}
		try (RenderPass pass = encoder.createRenderPass(() -> "mcopt world scale", main.getColorTextureView(), Optional.empty(), null,
			OptionalDouble.empty())) {
			pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("InSampler", scaled.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(SHARP ? FilterMode.NEAREST : FilterMode.LINEAR));
			pass.draw(3, 1, 0, 0);
		}
	}
}
