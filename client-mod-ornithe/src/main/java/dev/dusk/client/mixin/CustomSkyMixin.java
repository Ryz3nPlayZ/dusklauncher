package dev.dusk.client.mixin;

import dev.dusk.client.render.sky.CustomSkyRenderer;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Custom Skies: OptiFine's sky layer spots in renderSky / renderEndSky, and a re-read on resource reload. */
@Mixin(WorldRenderer.class)
public abstract class CustomSkyMixin {
    @Shadow private ClientWorld world;

    /** Right after the -90° Y turn and before the sun's own rotation: where OptiFine calls CustomSky.renderSky. */
    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/world/ClientWorld;getTimeOfDay(F)F", ordinal = 1))
    private void dusk$customSky(float tickDelta, int anaglyphFilter, CallbackInfo ci) {
        CustomSkyRenderer.drawOverworld(world, tickDelta);
    }

    @Inject(method = "renderEndSky", at = @At("TAIL"))
    private void dusk$customEndSky(CallbackInfo ci) {
        CustomSkyRenderer.drawEnd(world, 0);
    }

    @Inject(method = "reload(Lnet/minecraft/client/resource/manager/ResourceManager;)V", at = @At("TAIL"))
    private void dusk$reloadSkies(ResourceManager resources, CallbackInfo ci) {
        CustomSkyRenderer.markDirty();
    }
}
