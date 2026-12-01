package dev.dusk.client.mixin;

import dev.dusk.client.modules.misc.SlotLock;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Q (and Ctrl+Q) does nothing on a locked hotbar slot. */
@Mixin(LocalClientPlayerEntity.class)
public abstract class SlotLockDropMixin {
    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void dusk$lockedDrop(boolean whole, CallbackInfoReturnable<ItemEntity> cir) {
        if (SlotLock.blocksDrop((LocalClientPlayerEntity) (Object) this)) cir.setReturnValue(null);
    }
}
