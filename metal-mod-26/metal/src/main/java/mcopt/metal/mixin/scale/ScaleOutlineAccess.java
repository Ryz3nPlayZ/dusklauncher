package mcopt.metal.mixin.scale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The entity outline target (glowing), which must match the world target's size while render scale is on. */
@Mixin(LevelRenderer.class)
public interface ScaleOutlineAccess {
	@Accessor("entityOutlineTarget")
	RenderTarget mcopt$entityOutlineTarget();
}
