package dev.dusk.client.mixin.chat;

import dev.dusk.client.modules.misc.HypixelChat;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Adds /play modes and names seen in chat to the server's tab-completion
 * answer (setMessageHistory is 1.8.9's completion callback in these
 * mappings). From HyChatter's autocomplete (GPL-3.0, TomekoYT).
 */
@Mixin(ChatScreen.class)
public abstract class HypixelTabCompleteMixin {
    @Shadow protected TextFieldWidget chatField;

    @ModifyVariable(method = "setMessageHistory", at = @At("HEAD"), argsOnly = true)
    private String[] dusk$hypixelCompletions(String[] fromServer) {
        if (fromServer == null || chatField == null) return fromServer;
        String text = chatField.getText();
        int cursor = Math.min(chatField.getCursor(), text.length());
        return HypixelChat.complete(text.substring(0, cursor), fromServer);
    }
}
