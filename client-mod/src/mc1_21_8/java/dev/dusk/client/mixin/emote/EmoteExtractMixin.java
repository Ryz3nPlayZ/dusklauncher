package dev.dusk.client.mixin.emote;

import dev.dusk.client.emote.EmoteState;
import dev.dusk.client.modules.misc.Emotes;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Emotes: once a frame, put this frame of your emote on your render state (null for everyone else).
 * 1.21.2-1.21.8 extract players in PlayerRenderer (no AvatarRenderer yet).
 */
@Mixin(PlayerRenderer.class)
public class EmoteExtractMixin {
    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;F)V",
            at = @At("TAIL"))
    private void duskclient$emote(AbstractClientPlayer player, PlayerRenderState state, float partialTick, CallbackInfo ci) {
        ((EmoteState) state).duskclient$setEmote(Emotes.poseFor(player));
    }
}
