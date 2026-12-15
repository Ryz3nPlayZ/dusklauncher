package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import net.minecraft.text.Formatting;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Plague's Chat Timestamps (MIT, PlagueTR — see NOTICE): a gray "[HH:mm:ss]"
 * in front of each chat line, or in its hover text instead. Only the drawn
 * line changes; chat history keeps the message as it came in.
 */
public class ChatTimestamps extends Module {
    private static ChatTimestamps instance;

    private final ChoiceSetting format = add(new ChoiceSetting("timestampFormat", "Format",
            "[HH:mm:ss]", "[HH:mm:ss]", "[HH:mm]", "[hh:mm:ss a]", "[hh:mm a]"));
    private final BoolSetting hover = add(new BoolSetting("enableHover", "Show on hover instead", false));

    private String formatPattern;
    private SimpleDateFormat sdf;

    public ChatTimestamps() {
        super("chattimestamps", "Chat Timestamps", Category.MISC, "Shows when each chat message arrived.");
        instance = this;
    }

    /**
     * Called as a message is laid out into chat lines. {@code ageTicks} is
     * how many GUI ticks ago it arrived, so a relayout keeps the original time.
     */
    public static Text decorate(Text content, int ageTicks) {
        ChatTimestamps m = instance;
        if (m == null || !m.enabled()) return content;
        // servers space their chat with blank and struck-through lines; a lone time there reads as a lost message
        if (Formatting.strip(content.getString()).isBlank()) return content;
        long arrived = System.currentTimeMillis() - Math.max(0, ageTicks) * 50L;
        Text ts = new LiteralText(m.formatter().format(new Date(arrived)));
        ts.getStyle().setColor(Formatting.GRAY);
        if (!m.hover.get()) {
            return new LiteralText("").append(ts).append(new LiteralText(" ")).append(content.copy());
        }
        Text out = content.copy();
        Style style = out.getStyle();
        HoverEvent existing = style.getHoverEvent();
        if (existing == null) {
            style.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, ts));
        } else if (existing.getAction() == HoverEvent.Action.SHOW_TEXT) {
            style.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, ts.append("\n").append(existing.getValue().copy())));
        } else {
            return content; // an item or entity tooltip: leave it be
        }
        return out;
    }

    private SimpleDateFormat formatter() {
        if (sdf == null || !format.get().equals(formatPattern)) {
            formatPattern = format.get();
            sdf = new SimpleDateFormat(formatPattern);
        }
        return sdf;
    }
}
