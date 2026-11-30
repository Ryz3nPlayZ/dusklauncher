package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.text.Formatting;
import net.minecraft.text.Text;

import java.util.Locale;

/**
 * Chat Search: a box in the corner of the chat screen, and while it has text
 * chat shows only the messages containing it (any case). The rest are still
 * there; they come back as the box is cleared or chat is closed. With Chat
 * History's longer scrollback this finds a coordinate or a name from an hour
 * ago. The box itself lives in ChatScreenMixin.
 */
public class ChatSearch extends Module {
    public static final int BOX_WIDTH = 140;

    private static ChatSearch instance;
    /** what's in the box, as typed */
    private static String typed = "";
    /** what to match: trimmed, lower case; empty shows everything */
    private static String query = "";

    public ChatSearch() {
        super("chatsearch", "Chat Search", Category.MISC,
                "A search box on the chat screen: chat shows only the messages containing what you type.");
        instance = this;
        setEnabled(true);
    }

    public static boolean active() {
        ChatSearch m = instance;
        return m != null && m.enabled();
    }

    /** The box's text, kept so a window resize doesn't lose the search. */
    public static String typed() { return typed; }

    /** Whether a message is left out of the chat being shown right now. */
    public static boolean hides(Text content) {
        return !query.isEmpty() && !Formatting.strip(content.getString()).toLowerCase(Locale.ROOT).contains(query);
    }

    public static void search(String text) {
        typed = text;
        String q = text.strip().toLowerCase(Locale.ROOT);
        if (q.equals(query)) return;
        query = q;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) mc.gui.getChat().reset();
    }

    @Override
    protected void onDisable() {
        search("");
    }
}
