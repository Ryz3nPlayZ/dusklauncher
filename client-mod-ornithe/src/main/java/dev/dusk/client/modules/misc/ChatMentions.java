package dev.dusk.client.modules.misc;

import dev.dusk.client.compat.ChatFormatting;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ColorSetting;
import dev.dusk.client.module.setting.TextSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.resource.Identifier;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A chat message that says your name (or one of your words) gets the word
 * coloured and a ping, so it doesn't scroll past. Your own messages don't
 * count. Links and hover text in the message keep working. 1.8.9 has only the
 * sixteen chat colours, so the highlight is the one nearest the setting.
 */
public class ChatMentions extends Module {
    private static final Identifier PING = new Identifier("random.orb");

    private static ChatMentions instance;

    private final BoolSetting ownName = add(new BoolSetting("ownName", "My username", true));
    private final TextSetting words = add(new TextSetting("words", "Other words (commas between)", "", 128));
    private final BoolSetting sound = add(new BoolSetting("sound", "Ping sound", true));
    private final ColorSetting color = add(new ColorSetting("color", "Highlight colour", 0xFFFFFF55));

    private Pattern pattern;
    private String patternFor = "";
    private long lastPing;

    public ChatMentions() {
        super("chatmentions", "Chat Mentions", Category.MISC,
                "Highlights and pings chat messages that mention you.");
        instance = this;
        setEnabled(true);
    }

    /** Called with each message before chat stores it. */
    public static Text mention(Text text) {
        ChatMentions m = instance;
        if (m == null || !m.enabled()) return text;
        Pattern p = m.pattern();
        if (p == null) return text;
        String raw = text.getString();
        if (!p.matcher(raw).find()) return text;
        String own = Minecraft.getInstance().getSession().getUsername();
        PlayerInfo sender = ChatSender.of(raw);
        if (sender != null && sender.getProfile().getName().equalsIgnoreCase(own)) return text;

        long now = System.currentTimeMillis();
        if (m.sound.get() && now - m.lastPing > 500) {
            m.lastPing = now;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.of(PING, 1.0f));
        }
        return m.highlight(text, p);
    }

    /**
     * The message rebuilt piece by piece with each match recoloured. Every
     * piece keeps its own style (links, hover text) and the § codes written
     * into the text before it, and a message with nothing to colour comes
     * back as it was.
     */
    private Text highlight(Text text, Pattern p) {
        Formatting tint = nearest(color.get() & 0xFFFFFF);
        Text out = new LiteralText("");
        boolean any = false;
        // iterating a 1.8.9 text gives each piece with its inherited style filled in
        for (Text part : text) {
            String s = part.getContent();
            Style style = part.getStyle();
            Matcher mt = p.matcher(s);
            int last = 0;
            while (mt.find()) {
                any = true;
                if (mt.start() > last) out.append(piece(codesBefore(s, last) + s.substring(last, mt.start()), style));
                Text hit = piece(mt.group(), style);
                hit.getStyle().setColor(tint);
                out.append(hit);
                last = mt.end();
            }
            if (last < s.length()) out.append(piece(codesBefore(s, last) + s.substring(last), style));
        }
        return any ? out : text;
    }

    private static Text piece(String s, Style style) {
        Text t = new LiteralText(s);
        t.setStyle(style.deepCopy());
        return t;
    }

    /** The § codes still in force at {@code index}, so a split piece keeps them. */
    private static String codesBefore(String s, int index) {
        return index == 0 ? "" : TextRenderer.isolateFormatting(s.substring(0, index));
    }

    private static Formatting nearest(int rgb) {
        ChatFormatting best = ChatFormatting.WHITE;
        long bestDist = Long.MAX_VALUE;
        for (ChatFormatting f : ChatFormatting.values()) {
            if (!f.isColor()) continue;
            int c = f.getColor();
            long dr = ((c >> 16) & 0xFF) - ((rgb >> 16) & 0xFF);
            long dg = ((c >> 8) & 0xFF) - ((rgb >> 8) & 0xFF);
            long db = (c & 0xFF) - (rgb & 0xFF);
            long d = dr * dr + dg * dg + db * db;
            if (d < bestDist) {
                bestDist = d;
                best = f;
            }
        }
        return Formatting.valueOf(best.name());
    }

    /** Whole words, any case: your name and the extra words; null when there's nothing to look for. */
    private Pattern pattern() {
        // the name is part of the key: an account switch mid-session looks for the new one
        String own = ownName.get() ? Minecraft.getInstance().getSession().getUsername() : "";
        String key = own + "|" + words.get();
        if (!key.equals(patternFor)) {
            patternFor = key;
            List<String> alts = new ArrayList<>();
            if (!own.isEmpty()) alts.add(Pattern.quote(own));
            for (String w : words.get().split(",")) {
                if (!w.isBlank()) alts.add(Pattern.quote(w.trim()));
            }
            // a letter right after § is a colour code, not part of a word
            pattern = alts.isEmpty() ? null
                    : Pattern.compile("(?<!(?<!§)[A-Za-z0-9_])(?:" + String.join("|", alts) + ")(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
        }
        return pattern;
    }
}
