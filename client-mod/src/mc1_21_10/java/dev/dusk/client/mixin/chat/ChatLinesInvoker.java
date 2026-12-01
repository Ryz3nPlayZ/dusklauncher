package dev.dusk.client.mixin.chat;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Chat Copy before 1.21.11: vanilla's own click hit-test, to find the line under the cursor. */
@Mixin(ChatComponent.class)
public interface ChatLinesInvoker {
    @Accessor("trimmedMessages")
    List<GuiMessage.Line> duskclient$trimmedMessages();

    @Invoker("screenToChatX")
    double duskclient$screenToChatX(double x);

    @Invoker("screenToChatY")
    double duskclient$screenToChatY(double y);

    @Invoker("getMessageLineIndexAt")
    int duskclient$lineIndexAt(double chatX, double chatY);
}
