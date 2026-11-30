package dev.dusk.client.mixin.chat;

import dev.dusk.client.modules.misc.ChatCopy;
import dev.dusk.client.modules.misc.ChatSearch;
import dev.dusk.client.util.HiDpi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chat Search's box in the corner of the chat screen, and Chat Copy's Ctrl-click. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin extends Screen {
    @Shadow protected TextFieldWidget chatField;

    @Unique private TextFieldWidget dusk$search;

    @Inject(method = "init", at = @At("TAIL"))
    private void dusk$init(CallbackInfo ci) {
        if (!ChatSearch.active()) {
            dusk$search = null;
            return;
        }
        dusk$search = new TextFieldWidget(0, textRenderer, width - ChatSearch.BOX_WIDTH - 4, 4, ChatSearch.BOX_WIDTH, 14);
        dusk$search.setMaxLength(64);
        dusk$search.setText(ChatSearch.typed()); // the window was resized: keep the search
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void dusk$removed(CallbackInfo ci) {
        ChatSearch.search("");
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void dusk$tick(CallbackInfo ci) {
        if (dusk$search != null) dusk$search.tick();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void dusk$render(int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (dusk$search == null) return;
        dusk$search.render();
        if (!dusk$search.isFocused() && dusk$search.getText().isEmpty()) {
            textRenderer.drawWithShadow("Search chat...", dusk$search.x + 4, dusk$search.y + 3, 0x808080);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void dusk$type(char c, int key, CallbackInfo ci) {
        if (dusk$search == null || !dusk$search.isFocused() || key == Keyboard.KEY_ESCAPE) return;
        dusk$search.keyPressed(c, key);
        ChatSearch.search(dusk$search.getText());
        ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void dusk$click(int mouseX, int mouseY, int button, CallbackInfo ci) {
        if (button == 0 && isControlDown() && ChatCopy.active()) {
            ChatCopy.hovered = null;
            Minecraft.getInstance().gui.getChat().getMessageAt(HiDpi.mouse(Mouse.getX()), HiDpi.mouse(Mouse.getY()));
            if (ChatCopy.copy(ChatCopy.hovered)) {
                ci.cancel();
                return;
            }
        }
        if (dusk$search != null) {
            dusk$search.mouseClicked(mouseX, mouseY, button);
            chatField.setFocused(!dusk$search.isFocused());
        }
    }
}
