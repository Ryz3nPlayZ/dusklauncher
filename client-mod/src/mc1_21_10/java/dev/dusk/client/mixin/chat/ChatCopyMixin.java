package dev.dusk.client.mixin.chat;

import dev.dusk.client.modules.misc.ChatCopy;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** {@link ChatCopy} on 1.21.9-1.21.10: a Ctrl/Cmd left click on a chat line copies that line's message. */
@Mixin(ChatScreen.class)
public abstract class ChatCopyMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void duskclient$copyLine(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (!ChatCopy.active() || event.button() != 0 || !event.hasControlDown()) return;
        if (ChatCopy.copy(lineAt(Minecraft.getInstance().gui.getChat(), event.x(), event.y()))) cir.setReturnValue(true);
    }

    /** The wrapped line at a screen point, through vanilla's own click hit-test; null off the chat. */
    private static FormattedCharSequence lineAt(ChatComponent chat, double x, double y) {
        ChatLinesInvoker c = (ChatLinesInvoker) chat;
        List<GuiMessage.Line> lines = c.duskclient$trimmedMessages();
        int i = c.duskclient$lineIndexAt(c.duskclient$screenToChatX(x), c.duskclient$screenToChatY(y));
        return i >= 0 && i < lines.size() ? lines.get(i).content() : null;
    }
}
