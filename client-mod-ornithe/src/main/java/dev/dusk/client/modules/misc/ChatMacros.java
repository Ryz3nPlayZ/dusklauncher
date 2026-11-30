package dev.dusk.client.modules.misc;

import dev.dusk.client.compat.Input;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.KeySetting;
import dev.dusk.client.module.setting.TextSetting;
import net.minecraft.client.Minecraft;

/**
 * Chat Macros: bind a key to a chat line or a /command ("gg", "/spawn").
 * Six slots, unbound to start. At most one macro a second, so a held or
 * mashed key can't flood the server.
 */
public class ChatMacros extends Module {
    private static final int SLOTS = 6;
    private static final long COOLDOWN_MS = 1000;

    private final KeySetting[] keys = new KeySetting[SLOTS];
    private final TextSetting[] texts = new TextSetting[SLOTS];
    private long lastSent;

    public ChatMacros() {
        super("chatmacros", "Chat Macros", Category.MISC,
                "Bind keys to send a chat message or a /command.");
        for (int i = 0; i < SLOTS; i++) {
            String group = "Macro " + (i + 1);
            keys[i] = add(new KeySetting("macro_" + (i + 1), "Key", Input.UNKNOWN), group);
            texts[i] = add(new TextSetting("text" + (i + 1), "Sends", "", 256), group);
        }
        setEnabled(true);
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < SLOTS; i++) {
            while (keys[i].mapping().consumeClick()) {
                if (mc.player != null) send(mc, texts[i].get().trim());
            }
        }
    }

    @Override
    protected void onEnable() {
        // presses made while this was off are not sent now
        for (KeySetting key : keys) while (key.mapping().consumeClick()) {}
    }

    private void send(Minecraft mc, String line) {
        long now = System.currentTimeMillis();
        if (line.isEmpty() || now - lastSent < COOLDOWN_MS) return;
        lastSent = now;
        // 1.8.9 sends commands as chat, leading "/" and all
        mc.player.sendChat(line);
    }
}
