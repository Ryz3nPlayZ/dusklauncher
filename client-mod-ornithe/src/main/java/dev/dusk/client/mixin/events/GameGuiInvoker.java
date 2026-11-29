package dev.dusk.client.mixin.events;

import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameGui.class)
public interface GameGuiInvoker {
    @Invoker("hasCrosshair")
    boolean dusk$hasCrosshair();
}
