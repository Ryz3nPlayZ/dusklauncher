package dev.dusk.client.modules.misc;

import com.google.common.collect.MapMaker;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;

import java.util.Map;

/**
 * The sender's face in front of their chat lines, like the Chat Heads mod
 * (reimplemented from how it behaves, no code taken). 1.8.9 text has no
 * glyphs for it, so the line gets a few spaces of room and the face is drawn
 * over them; chat history keeps the message as it came in.
 */
public class ChatHeads extends Module {
    /** The room the face is drawn in: three spaces, 12 pixels in the default font. */
    public static final String PAD = "   ";

    private static ChatHeads instance;
    /** First drawn line of a message to whose face goes where on it; lines chat drops are collected. */
    private static final Map<Text, Head> HEADS = new MapMaker().weakKeys().makeMap();

    private final BoolSetting hat = add(new BoolSetting("hat", "Show hat layer", true));

    private record Head(PlayerInfo player, int x) {}

    public ChatHeads() {
        super("chatheads", "Chat Heads", Category.MISC, "Shows the sender's head in front of chat messages.");
        instance = this;
        setEnabled(true);
    }

    /** Who sent a message about to be laid out, or null for no head. */
    public static PlayerInfo sender(Text content) {
        ChatHeads m = instance;
        if (m == null || !m.enabled()) return null;
        return ChatSender.of(content.getString());
    }

    /** The message with room for the face in front. */
    public static Text pad(Text content) {
        return new LiteralText(PAD).append(content.copy());
    }

    /** The first line a padded message was wrapped into, with how far in its padding starts. */
    public static void laidOut(Text firstLine, PlayerInfo player, int x) {
        HEADS.put(firstLine, new Head(player, x));
    }

    /** Called as chat draws a line at (x, y) in colour {@code argb}. */
    public static void draw(Text line, float x, float y, int argb) {
        ChatHeads m = instance;
        if (m == null || !m.enabled()) return;
        Head head = HEADS.get(line);
        if (head == null) return;
        Minecraft.getInstance().getTextureManager().bind(head.player().getSkinTexture());
        GlStateManager.enableBlend();
        GlStateManager.color4f(1, 1, 1, (argb >>> 24) / 255f);
        int hx = (int) x + head.x() + 1, hy = (int) y;
        GuiElement.drawTexture(hx, hy, 8, 8, 8, 8, 8, 8, 64, 64);
        if (m.hat.get()) GuiElement.drawTexture(hx, hy, 40, 8, 8, 8, 8, 8, 64, 64);
        GlStateManager.color4f(1, 1, 1, 1);
    }
}
