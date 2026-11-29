package dev.dusk.client.mixin.events;

import dev.dusk.client.DuskEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge's in-world mouse and key events and its disconnect event, on the client tick. */
@Mixin(Minecraft.class)
public abstract class MinecraftEventsMixin {
    /** Each in-world mouse event goes to Dusk first; one Dusk takes is skipped, as a cancelled MouseEvent was. */
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;next()Z", remap = false))
    private boolean dusk$mouseEvent() {
        while (Mouse.next()) {
            if (!DuskEvents.mouse()) return true;
        }
        return false;
    }

    /** Before each pass of the key loop, which is after each key vanilla handled. */
    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Keyboard;next()Z", remap = false))
    private void dusk$keyEvent(CallbackInfo ci) {
        DuskEvents.keyInput();
    }

    /** Leaving a world or server. */
    @Inject(method = "setWorld(Lnet/minecraft/client/world/ClientWorld;Ljava/lang/String;)V", at = @At("HEAD"))
    private void dusk$disconnect(ClientWorld world, String message, CallbackInfo ci) {
        if (world == null) DuskEvents.disconnect();
    }
}
