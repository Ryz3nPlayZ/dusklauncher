package dev.dusk.client;

import dev.dusk.client.modules.misc.ChatCopy;
import dev.dusk.client.modules.misc.ChatFilter;
import dev.dusk.client.modules.misc.ChatHeads;
import dev.dusk.client.modules.misc.ChatMentions;
import dev.dusk.client.modules.misc.ChatSearch;
import dev.dusk.client.modules.misc.ChatTimestamps;
import dev.dusk.client.modules.misc.CompactChat;
import dev.dusk.client.modules.misc.HypixelChat;
import dev.dusk.client.modules.misc.HypixelTweaks;
import dev.dusk.client.modules.misc.Tipper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatMessage;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.text.Formatting;
import net.minecraft.text.Text;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * The chat modules' hooks, called from the mixins in dev.dusk.client.mixin.chat.
 * Chat keeps each message as it arrived (after Chat Mentions and Compact
 * Chat); search, heads and timestamps only change how it is laid out into
 * drawn lines, so they come and go with a relayout.
 */
public final class ChatEvents {
    private static final Logger LOG = LogManager.getLogger("Dusk Client");

    private ChatEvents() {}

    /** A chat packet's line, before it reaches chat; false drops it. */
    public static boolean allowIncoming(Text message) {
        String plain = Formatting.strip(message.getString());
        return dev.dusk.client.util.HypixelLocation.allows(plain) && ChatFilter.allows(plain) && HypixelChat.allows(plain) && HypixelTweaks.allows(plain) && Tipper.allows(plain);
    }

    /** A message about to be stored in chat's history. */
    public static Text incoming(Text text, List<ChatMessage> messages, Runnable refresh) {
        try {
            Text out = CompactChat.compact(ChatMentions.mention(HypixelChat.decorate(text)), messages, refresh);
            // never let a chat module turn a message with words into an empty line
            if (blank(out) && !blank(text)) return text;
            return out;
        } catch (RuntimeException e) {
            LOG.warn("Chat modules failed on a message; showing it as it came", e);
            return text;
        }
    }

    private static boolean blank(Text text) {
        return Formatting.strip(text.getString()).isBlank();
    }

    /** A stored message being wrapped into drawn lines; {@code time} is the GUI tick it arrived on. */
    public static List<Text> layout(Text content, int time, TextRenderer tr, Function<Text, List<Text>> wrap) {
        try {
            return decorated(content, time, tr, wrap);
        } catch (RuntimeException e) {
            LOG.warn("Chat layout failed on a message; drawing it plain", e);
            return wrap.apply(content);
        }
    }

    private static List<Text> decorated(Text content, int time, TextRenderer tr, Function<Text, List<Text>> wrap) {
        if (ChatSearch.hides(content)) return Collections.emptyList();
        PlayerInfo head = ChatHeads.sender(content);
        Text headed = head == null ? content : ChatHeads.pad(content);
        Text shown = ChatTimestamps.decorate(headed, Minecraft.getInstance().gui.getTicks() - time);
        List<Text> lines = wrap.apply(shown);
        ChatCopy.laidOut(lines, content);
        if (head != null && !lines.isEmpty()) {
            // the face goes where the padding starts, after a timestamp if there is one
            int x = tr.getWidth(shown.getFormattedString()) - tr.getWidth(headed.getFormattedString());
            ChatHeads.laidOut(lines.get(0), head, x);
        }
        return lines;
    }
}
