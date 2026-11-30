package dev.dusk.client.mixin.chat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.dusk.client.ChatEvents;
import dev.dusk.client.modules.misc.ChatCopy;
import dev.dusk.client.modules.misc.ChatHeads;
import dev.dusk.client.modules.misc.ChatHistory;
import dev.dusk.client.modules.misc.CompactChat;
import net.minecraft.client.gui.ChatMessage;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * The chat modules in chat itself: what is stored (mentions, compacting,
 * how much history), how a message is laid out into lines (search, heads,
 * timestamps, copy) and the faces drawn on those lines.
 */
@Mixin(ChatGui.class)
public abstract class ChatGuiMixin {
    @Shadow @Final private List<ChatMessage> messages;

    @Shadow public abstract void reset();

    /** addMessage(Text, int) is where every new message comes in; reset() re-lays stored ones past it. */
    @ModifyVariable(method = "addMessage(Lnet/minecraft/text/Text;I)V", at = @At("HEAD"), argsOnly = true)
    private Text dusk$incoming(Text text) {
        return ChatEvents.incoming(text, messages, this::reset);
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void dusk$clear(CallbackInfo ci) {
        CompactChat.clear();
    }

    /** Both of the private addMessage's 100s: the drawn-line cap and the history cap. */
    @ModifyConstant(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", constant = @Constant(intValue = 100))
    private int dusk$historyLength(int vanilla) {
        return ChatHistory.length(vanilla);
    }

    @WrapOperation(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/TextRenderUtils;wrapText(Lnet/minecraft/text/Text;ILnet/minecraft/client/render/TextRenderer;ZZ)Ljava/util/List;"))
    private List<Text> dusk$layout(Text text, int width, TextRenderer tr, boolean trimSpace, boolean forceColor,
                                   Operation<List<Text>> wrap, @Local(argsOnly = true, ordinal = 1) int time) {
        return ChatEvents.layout(text, time, tr, t -> wrap.call(t, width, tr, trimSpace, forceColor));
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/TextRenderer;drawWithShadow(Ljava/lang/String;FFI)I"))
    private int dusk$heads(TextRenderer tr, String s, float x, float y, int color, Operation<Integer> draw,
                           @Local ChatMessage line) {
        ChatHeads.draw(line.getText(), x, y, color);
        return draw.call(tr, s, x, y, color);
    }

    /** The line under the mouse, for Chat Copy: set even when the click is past the line's text. */
    @ModifyExpressionValue(method = "getMessageAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/ChatMessage;getText()Lnet/minecraft/text/Text;"))
    private Text dusk$hovered(Text line) {
        ChatCopy.hovered = line;
        return line;
    }
}
