package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import net.minecraft.client.gui.ChatMessage;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;

/**
 * Compact Chat (MIT, Caoimhe Byrne — see NOTICE): a message that already
 * came in is taken out of the chat history and comes back at the bottom with
 * how many times it was sent, " (3)", instead of filling the chat.
 */
public class CompactChat extends Module {
    private static final List<String> COMMON_SEPARATORS = List.of("-----", "======");

    private static CompactChat instance;

    private final IntSetting maximumOccurrences = add(new IntSetting("maximumOccurrences", "Count up to", 100, 2, 1000, 1, ""));
    private final IntSetting ignoreFirstCharacters = add(new IntSetting("ignoreFirstCharactersCount", "Ignore first characters", 0, 0, 100, 1, ""));
    private final BoolSetting onlyConsecutive = add(new BoolSetting("onlyCompactConsecutiveMessages", "Only consecutive messages", false));
    private final BoolSetting ignoreSeparators = add(new BoolSetting("ignoreCommonSeparators", "Ignore separator lines", true));

    /** Chat history keeps at most this many messages, so a count for anything older has nothing left to merge into. */
    private static final int REMEMBERED = 10_000;
    private final Map<String, Integer> occurrences = new LinkedHashMap<String, Integer>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return size() > REMEMBERED;
        }
    };
    private String previousMessage;

    public CompactChat() {
        super("compactchat", "Compact Chat", Category.MISC,
                "Collapses repeated chat messages into one with a count.");
        instance = this;
        setEnabled(true);
    }

    /**
     * Called with each message before chat stores it. {@code messages} is
     * chat's history and {@code refresh} rebuilds the visible lines after one
     * is taken out.
     */
    public static Text compact(Text text, List<ChatMessage> messages, Runnable refresh) {
        CompactChat m = instance;
        if (m == null || !m.enabled()) return text;
        String message = m.strip(text);
        boolean ignore = m.shouldIgnore(text, message);
        m.previousMessage = message;
        if (ignore) {
            // a repeat that isn't consecutive starts its count over, rather than carrying on from an older run
            m.occurrences.put(message, 1);
            return text;
        }
        int count = m.occurrences.merge(message, 1, (a, b) -> Math.min(a + b, m.maximumOccurrences.get()));
        if (count <= 1) return text;

        ListIterator<ChatMessage> it = messages.listIterator();
        while (it.hasNext()) {
            if (m.strip(it.next().getText()).equals(message)) {
                it.remove();
                refresh.run();
                break;
            }
        }
        int max = m.maximumOccurrences.get();
        Text counter = new Counter(count >= max ? " (" + max + "+)" : " (" + count + ")");
        counter.getStyle().setColor(Formatting.GRAY);
        return text.copy().append(counter);
    }

    /** Chat was cleared: forget every count. */
    public static void clear() {
        CompactChat m = instance;
        if (m != null) m.occurrences.clear();
    }

    private String strip(Text text) {
        String s = text.getString();
        List<Text> siblings = text.getSiblings();
        Text last = siblings.isEmpty() ? null : siblings.get(siblings.size() - 1);
        if (last instanceof Counter) s = s.substring(0, s.length() - last.getContent().length());
        s = Formatting.strip(s);
        int skip = ignoreFirstCharacters.get();
        return skip > 0 ? s.substring(Math.min(s.length(), skip)) : s;
    }

    private boolean shouldIgnore(Text original, String message) {
        if (Formatting.strip(original.getString()).isBlank()) return true;
        if (onlyConsecutive.get()) return !message.equals(previousMessage);
        if (ignoreSeparators.get()) return COMMON_SEPARATORS.stream().anyMatch(message::contains);
        return false;
    }

    /**
     * The " (n)" this module appends (always a message's last sibling), left
     * out when comparing. Marked by type, not kept in a hash set: 1.8.9 text
     * hashes its style, which throws when the style has no colour.
     */
    private static final class Counter extends LiteralText {
        Counter(String s) {
            super(s);
        }
    }

    @Override
    protected void onDisable() {
        occurrences.clear();
        previousMessage = null;
    }
}
