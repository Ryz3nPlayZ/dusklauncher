package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.module.setting.TextSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.text.LiteralText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Chat Filter: chat lines containing any of your words or phrases (any case)
 * are never shown. Works on any server. ChatBlock's (GPL-3.0, TomekoYT)
 * regex receive block and fuzzy send block are added on top.
 */
public class ChatFilter extends Module {
    private static ChatFilter instance;

    private final TextSetting words = add(new TextSetting("words", "Hide lines containing (commas between)", "", 256));
    // ChatBlock's receive and send blocks (GPL-3.0, TomekoYT)
    private final TextSetting regex = add(new TextSetting("regex", "Hide lines matching regex (| for several)", "", 512));
    private final BoolSetting caseSensitive = add(new BoolSetting("caseSensitive", "Regex is case-sensitive", false));
    private final TextSetting sendWords = add(new TextSetting("sendWords", "Never send these words (spaces between)", "", 256));
    private final IntSetting similarity = add(new IntSetting("similarity", "Send block similarity", 100, 1, 100, 1, "%"));
    private final BoolSetting notify = add(new BoolSetting("notify", "Say when something was blocked", false));

    private List<String> parsed = new ArrayList<>();
    private String parsedFor = "";
    private Pattern compiled;
    private String compiledFor = "";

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
        Pattern p = m.pattern();
        if (p != null && p.matcher(plain).matches()) {
            if (m.notify.get()) info("§cBlocked receiving message: " + plain + ", regex: " + p.pattern());
            return false;
        }
        return true;
    }

    /** True when a chat line or command you send has a blocked word in it (or one close enough). */
    public static boolean blocksSending(String message) {
        ChatFilter m = instance;
        if (m == null || !m.enabled() || m.sendWords.get().isBlank()) return false;
        for (String said : message.toLowerCase(Locale.ROOT).split("\\s+")) {
            for (String blocked : m.sendWords.get().toLowerCase(Locale.ROOT).split("\\s+")) {
                if (said.isEmpty() || blocked.isEmpty()) continue;
                int percent = similarity(said, blocked);
                if (percent < m.similarity.get()) continue;
                if (m.notify.get()) info("§cBlocked sending message: " + message + ", matched: " + said + " with " + blocked
                        + " (" + percent + "% similarity)");
                return true;
            }
        }
        return false;
    }

    /** 0-100: how alike two words are, by Levenshtein distance over the longer length. */
    static int similarity(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        int max = Math.max(a.length(), b.length());
        return max == 0 ? 100 : (int) Math.floor(100.0 * (max - prev[b.length()]) / max);
    }

    private static void info(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) mc.gui.getChat().addMessage(new LiteralText(msg));
    }

    private Pattern pattern() {
        String key = regex.get() + caseSensitive.get();
        if (!key.equals(compiledFor)) {
            compiledFor = key;
            int flags = Pattern.DOTALL | (caseSensitive.get() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            try {
                compiled = regex.get().isBlank() ? null : Pattern.compile(regex.get(), flags);
            } catch (PatternSyntaxException e) {
                // a half-typed regex hides nothing rather than everything
                compiled = null;
            }
        }
        return compiled;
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
