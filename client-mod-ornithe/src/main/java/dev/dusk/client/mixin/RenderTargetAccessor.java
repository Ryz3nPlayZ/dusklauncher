package dev.dusk.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets Render Scale swap the main render target for the world pass. */
@Mixin(Minecraft.class)
public interface RenderTargetAccessor {
    @Accessor("renderTarget")
    void dusk$setRenderTarget(RenderTarget target);
}
