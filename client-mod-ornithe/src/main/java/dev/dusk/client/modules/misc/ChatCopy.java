package dev.dusk.client.modules.misc;

import com.google.common.collect.MapMaker;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.resource.Identifier;
import net.minecraft.text.Formatting;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Map;

/**
 * Chat copy, as Lunar and Chat Patches have it (written from how they behave,
 * not their code): Ctrl-click (Cmd-click on macOS) a chat line to copy the
 * whole message it belongs to, as it arrived, without timestamps or heads.
 */
public class ChatCopy extends Module {
    private static final Identifier CLICK = new Identifier("gui.button.press");

    private static ChatCopy instance;
    /** Each drawn chat line to the message it was wrapped from; lines chat drops are collected. */
    private static final Map<Text, Text> SOURCES = new MapMaker().weakKeys().makeMap();
    /** The line chat last looked up under the mouse, set by ChatGuiMixin. */
    public static Text hovered;

    public ChatCopy() {
        super("chatcopy", "Chat Copy", Category.MISC,
                "Ctrl-click (Cmd-click on macOS) a chat message to copy it.");
        instance = this;
        setEnabled(true);
    }

    public static boolean active() {
        ChatCopy m = instance;
        return m != null && m.enabled();
    }

    /** The lines chat just wrapped {@code source} into. */
    public static void laidOut(List<Text> lines, Text source) {
        for (Text line : lines) SOURCES.put(line, source);
    }

    /** Copies the message {@code line} belongs to; false when there's no line to copy. */
    public static boolean copy(Text line) {
        if (line == null) return false;
        Text source = SOURCES.get(line);
        String text = Formatting.strip((source != null ? source : line).getString());
        if (text.isBlank()) return false;
        Screen.setClipboard(text);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.of(CLICK, 1.0f));
        return true;
    }
}
