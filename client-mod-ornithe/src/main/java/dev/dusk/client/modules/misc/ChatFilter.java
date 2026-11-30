package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.TextSetting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Chat Filter: chat lines containing any of your words or phrases (any case)
 * are never shown. Works on any server.
 */
public class ChatFilter extends Module {
    private static ChatFilter instance;

    private final TextSetting words = add(new TextSetting("words", "Hide lines containing (commas between)", "", 256));

    private List<String> parsed = new ArrayList<>();
    private String parsedFor = "";

    public ChatFilter() {
        super("chatfilter", "Chat Filter", Category.MISC,
                "Hides chat lines containing any of the words or phrases you list.");
        instance = this;
    }

    /** False when a line, as plain text, should be hidden. */
    public static boolean allows(String plain) {
        ChatFilter m = instance;
        if (m == null || !m.enabled()) return true;
        String lower = plain.toLowerCase(Locale.ROOT);
        for (String w : m.words()) if (lower.contains(w)) return false;
        return true;
    }

    private List<String> words() {
        if (!words.get().equals(parsedFor)) {
            parsedFor = words.get();
            List<String> out = new ArrayList<>();
            for (String w : parsedFor.split(",")) {
                if (!w.isBlank()) out.add(w.trim().toLowerCase(Locale.ROOT));
            }
            parsed = out;
        }
        return parsed;
    }
}
