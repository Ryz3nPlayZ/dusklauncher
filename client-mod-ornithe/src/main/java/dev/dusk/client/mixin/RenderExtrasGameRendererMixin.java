package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.BehindYou;
import dev.dusk.client.modules.render.HurtCam;
import dev.dusk.client.modules.render.NoNightVision;
import dev.dusk.client.modules.render.WeatherChanger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hurt Cam's shake strength, No Night Vision, Behind You's eased camera
 * distance and FOV, and Weather Changer's rain/snow choice in the weather
 * renderer.
 */
@Mixin(GameRenderer.class)
public abstract class RenderExtrasGameRendererMixin {
    @Shadow private Minecraft minecraft;
    @Shadow private float newCamPos;
    @Shadow private float oldCamPos;

    @ModifyConstant(method = "applyHurtCam", constant = @Constant(floatValue = 14.0F), require = 0)
    private float dusk$hurtCam(float strength) {
        return strength * HurtCam.scale();
    }

    @Inject(method = "getNightVisionScale", at = @At("HEAD"), cancellable = true)
    private void dusk$noNightVision(LivingEntity entity, float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (NoNightVision.active()) cir.setReturnValue(0.0F);
    }

    /* ── Behind You ── */

    @Redirect(method = "transformCamera", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/render/GameRenderer;newCamPos:F"), require = 0)
    private float dusk$behindYouNew(GameRenderer self) {
        return dusk$level(newCamPos);
    }

    @Redirect(method = "transformCamera", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/render/GameRenderer;oldCamPos:F"), require = 0)
    private float dusk$behindYouOld(GameRenderer self) {
        return dusk$level(oldCamPos);
    }

    private static float dusk$level(float distance) {
        BehindYou m = BehindYou.active();
        return m != null ? m.level(distance) : distance;
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void dusk$behindYouFov(float partialTicks, boolean useSetting, CallbackInfoReturnable<Float> cir) {
        BehindYou m = BehindYou.active();
        if (m == null || !useSetting) return;
        float base = minecraft.options.fov;
        float fov = m.fov(base);
        if (fov != base && base != 0) cir.setReturnValue(cir.getReturnValueF() * fov / base);
    }

    /* ── Weather Changer ── */

    @Redirect(method = {"tickRain", "renderSnowAndRain"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/biome/Biome;isRainy()Z"), require = 0)
    private boolean dusk$weatherRainy(Biome biome) {
        return WeatherChanger.active() && WeatherChanger.isRainy() || biome.isRainy();
    }

    @Redirect(method = {"tickRain", "renderSnowAndRain"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/biome/Biome;getTemperature(Lnet/minecraft/util/math/BlockPos;)F"), require = 0)
    private float dusk$weatherTemperature(Biome biome, BlockPos pos) {
        if (WeatherChanger.active() && WeatherChanger.isRainy()) return WeatherChanger.isSnowy() ? 0.0F : 1.0F;
        return biome.getTemperature(pos);
    }

    @Redirect(method = "tickRain", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/world/ClientWorld;playSound(DDDLjava/lang/String;FFZ)V"), require = 0)
    private void dusk$weatherSound(ClientWorld world, double x, double y, double z, String sound, float volume, float pitch, boolean delayed) {
        if (WeatherChanger.active() && !WeatherChanger.sounds()) return;
        world.playSound(x, y, z, sound, volume, pitch, delayed);
    }
}
