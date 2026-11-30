package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.TextSetting;
import net.minecraft.client.Minecraft;

/**
 * For streaming: your username is drawn as another name everywhere on your
 * screen (chat, tab list, scoreboard, name tag). Only the drawing changes;
 * nothing you send is touched.
 */
public class NameHider extends Module {
    private static NameHider instance;

    private final TextSetting alias = add(new TextSetting("alias", "Show my name as", "You", 16));

    private String name;

    public NameHider() {
        super("namehider", "Name Hider", Category.MISC,
                "Shows your username as another name on your screen, for streaming.");
        instance = this;
    }

    /** The text with your name swapped for the alias; the same string when there's nothing to do. */
    public static String apply(String text) {
        NameHider m = instance;
        if (m == null || text == null || text.isEmpty() || !m.enabled()) return text;
        String own = m.ownName();
        if (own == null || own.isEmpty() || !text.contains(own)) return text;
        String alias = m.alias.get();
        return own.equals(alias) ? text : text.replace(own, alias);
    }

    private String ownName() {
        if (name == null) name = Minecraft.getInstance().getSession().getUsername();
        return name;
    }
}
