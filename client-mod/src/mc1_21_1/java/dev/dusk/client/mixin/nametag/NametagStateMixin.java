package dev.dusk.client.mixin.nametag;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.dusk.client.render.nametag.NametagHooks;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * PolyNametag's nametag removal, the Dusk mark and "Show health" on 1.21–1.21.1,
 * which have no render states: decided where EntityRenderer.render asks for
 * the entity's nametag, so a player's score line (drawn inside PlayerRenderer's
 * renderNameTag) goes with it, as it does on newer versions.
 */
@Mixin(EntityRenderer.class)
public abstract class NametagStateMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;renderNameTag(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V"))
    private void duskclient$filterNametag(EntityRenderer<?> self, Entity entity, Component name, PoseStack pose,
                                          MultiBufferSource buffers, int light, float partialTick, Operation<Void> original) {
        if (!NametagHooks.keepNametag(entity, entity instanceof Player)) return;
        original.call(self, entity, NametagHooks.badged(entity, NametagHooks.withHealth(entity, name)), pose, buffers, light, partialTick);
    }
}
