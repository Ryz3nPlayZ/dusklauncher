package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.SoundChanger;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sound Changer's volumes, applied where the engine works out a sound's
 * volume: when it starts (a zero skips it), each tick for looping sounds, and
 * when a category slider moves.
 */
@Mixin(SoundEngine.class)
public abstract class SoundChangerMixin {
    @Inject(method = "getVolume(Lnet/minecraft/client/sound/instance/SoundInstance;Lnet/minecraft/client/sound/Sound;Lnet/minecraft/client/sound/SoundCategory;)F",
            at = @At("RETURN"), cancellable = true)
    private void dusk$soundChanger(SoundInstance sound, Sound entry, SoundCategory category, CallbackInfoReturnable<Float> cir) {
        float vanilla = cir.getReturnValueF();
        String path = sound.getLocation().getPath();
        float changed = dev.dusk.client.modules.misc.LobbyTweaks.volume(path, SoundChanger.volume(path, vanilla));
        if (changed != vanilla) cir.setReturnValue(changed);
    }
}
