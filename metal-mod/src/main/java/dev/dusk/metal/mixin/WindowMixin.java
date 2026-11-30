package dev.dusk.metal.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.dusk.metal.DuskMetal;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public abstract class WindowMixin {
	@Shadow @Final private long handle;

	@Shadow public abstract int getWidth();

	@Shadow public abstract int getHeight();

	/** A Metal window has no OpenGL context: GLFW_CLIENT_API = GLFW_NO_API, and the GL context hints are skipped. */
	@Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwWindowHint(II)V", remap = false))
	private void duskmetal$hint(int hint, int value) {
		if (DuskMetal.enabled()) {
			if (hint == GLFW.GLFW_CLIENT_API) {
				GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_NO_API);
			}
			return;
		}
		GLFW.glfwWindowHint(hint, value);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void duskmetal$attach(CallbackInfo ci) {
		if (DuskMetal.enabled()) {
			DuskMetal.attachWindow(this.handle, this.getWidth(), this.getHeight());
		}
	}

	@Inject(method = "onFramebufferResize", at = @At("TAIL"))
	private void duskmetal$resize(long window, int width, int height, CallbackInfo ci) {
		if (DuskMetal.enabled() && window == this.handle) {
			DuskMetal.resize(this.getWidth(), this.getHeight());
		}
	}

	@Redirect(method = "updateVsync", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapInterval(I)V", remap = false))
	private void duskmetal$vsync(int interval) {
		if (DuskMetal.enabled()) {
			DuskMetal.setVsync(interval != 0);
		} else {
			GLFW.glfwSwapInterval(interval);
		}
	}
}
