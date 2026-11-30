package dev.dusk.metal.mixin;

import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.SamplerCache;
import dev.dusk.metal.DuskMetal;
import net.minecraft.client.renderer.DynamicUniforms;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderSystem.class)
public abstract class RenderSystemMixin {
	@Shadow private static GpuDevice DEVICE;
	@Shadow private static String apiDescription;
	@Shadow private static DynamicUniforms dynamicUniforms;
	@Shadow private static SamplerCache samplerCache;

	/** Same steps as vanilla's initRenderer, with the Metal device in place of GlDevice. */
	@Inject(method = "initRenderer", at = @At("HEAD"), cancellable = true)
	private static void duskmetal$initRenderer(long window, int debugVerbosity, boolean syncDebug, ShaderSource shaderSource, boolean labels,
			CallbackInfo ci) {
		if (!DuskMetal.enabled()) {
			return;
		}
		DEVICE = DuskMetal.createDevice(shaderSource, labels);
		apiDescription = DEVICE.getImplementationInformation();
		dynamicUniforms = new DynamicUniforms();
		samplerCache.initialize();
		ci.cancel();
	}

	@Redirect(method = "flipFrame", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapBuffers(J)V", remap = false))
	private static void duskmetal$present(long window) {
		dev.dusk.metal.Bench.frame();
		if (DuskMetal.enabled()) {
			DuskMetal.endFrame();
		} else {
			GLFW.glfwSwapBuffers(window);
		}
	}
}
