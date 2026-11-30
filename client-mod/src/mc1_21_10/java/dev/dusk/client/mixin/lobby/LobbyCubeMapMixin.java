package dev.dusk.client.mixin.lobby;

import dev.dusk.client.compat.LobbyCompat;
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** While the lobby shows the last world, the title panorama draws its capture instead. */
@Mixin(CubeMap.class)
public abstract class LobbyCubeMapMixin {
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureManager;getTexture(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/texture/AbstractTexture;"),
            require = 0)
    private ResourceLocation duskclient$lobbyWorld(ResourceLocation id) {
        return LobbyCompat.showing && LobbyCompat.ready() ? LobbyCompat.ID : id;
    }
}
