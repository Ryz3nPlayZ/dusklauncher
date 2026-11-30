package mcopt.metal.mixin.scale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import mcopt.metal.RenderScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Render scale (-Dmcopt.scale=0.5..0.99): from just before the level until just before the GUI, GameRenderer's main and 3D-HUD
 * targets are smaller ones, so everything the world pass draws (vanilla, the own terrain, the LOD, post effects) draws fewer
 * pixels; then the result is upscaled onto the real main target (MetalFX spatial on Metal) and the GUI is drawn at full size.
 */
@Mixin(GameRenderer.class)
public abstract class ScaleGameRendererMixin {
	@Shadow @Mutable @Final private RenderTarget mainRenderTarget;
	@Shadow @Mutable @Final private RenderTarget hud3DTarget;
	@Shadow @Final private GameRenderState gameRenderState;
	@Shadow @Final private Minecraft minecraft;

	@Unique private RenderTarget mcopt$realMain;
	@Unique private RenderTarget mcopt$realHud;

	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"))
	private void mcopt$scaleBegin(CallbackInfo ci) {
		RenderTarget[] scaled = RenderScale.begin(this.mainRenderTarget, this.gameRenderState.guiRenderState.clearColorOverride,
			(ScaleOutlineAccess) this.minecraft.levelRenderer);
		if (scaled == null) return;
		this.mcopt$realMain = this.mainRenderTarget;
		this.mcopt$realHud = this.hud3DTarget;
		this.mainRenderTarget = scaled[0];
		this.hud3DTarget = scaled[1];
	}

	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
	private void mcopt$scaleEnd(CallbackInfo ci) {
		if (this.mcopt$realMain == null) return;
		RenderTarget scaled = this.mainRenderTarget;
		this.mainRenderTarget = this.mcopt$realMain;
		this.hud3DTarget = this.mcopt$realHud;
		this.mcopt$realMain = null;
		this.mcopt$realHud = null;
		RenderScale.end(scaled, this.mainRenderTarget);
	}
}
