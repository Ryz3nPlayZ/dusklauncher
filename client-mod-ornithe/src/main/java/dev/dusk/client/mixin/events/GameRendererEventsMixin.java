package dev.dusk.client.mixin.events;

import dev.dusk.client.DuskEvents;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forge's hand, FOV and render-last events. */
@Mixin(GameRenderer.class)
public abstract class GameRendererEventsMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void dusk$hand(float partialTicks, int pass, CallbackInfo ci) {
        if (DuskEvents.hideHand()) ci.cancel();
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void dusk$fov(float partialTicks, boolean useSetting, CallbackInfoReturnable<Float> cir) {
        float fov = cir.getReturnValueF();
        float out = DuskEvents.viewFov(fov);
        if (out != fov) cir.setReturnValue(out);
    }

    /** Where Forge fired RenderWorldLastEvent: the world is drawn, the hand is next. */
    @Inject(method = "render(IFJ)V", at = @At(value = "INVOKE_STRING",
            target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=hand"))
    private void dusk$worldLast(int pass, float partialTicks, long finishTime, CallbackInfo ci) {
        DuskEvents.worldLast(partialTicks);
    }
}
