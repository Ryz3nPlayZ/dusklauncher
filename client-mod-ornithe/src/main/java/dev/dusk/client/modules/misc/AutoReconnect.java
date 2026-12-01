package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.DisconnectedScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.options.ServerListEntry;

import java.util.List;

/**
 * The reconnect button utility clients put on the disconnect screen (the idea
 * of Meteor's AutoReconnect and Wurst's Reconnect; both GPL, so written from
 * how they behave, not their code): after losing a server, a Reconnect button
 * sits under vanilla's, and with Automatically on it counts down and rejoins
 * by itself. Leaving for the server list or title screen forgets the server.
 */
public class AutoReconnect extends Module {
    private static final int RECONNECT = 9001, CANCEL = 9002;
    private static AutoReconnect instance;

    private final BoolSetting automatic = add(new BoolSetting("automatic", "Automatically", false));
    private final IntSetting delay = add(new IntSetting("delay", "Delay", 5, 1, 60, 1, "s"));

    /** The server you were last playing on, kept while you're on it and on its disconnect screen. */
    private ServerListEntry server;
    private ButtonWidget reconnect;
    /** Ticks left on the countdown, or -1 when not counting. */
    private int ticks = -1;

    public AutoReconnect() {
        super("autoreconnect", "Auto Reconnect", Category.MISC,
                "Adds a Reconnect button to the disconnect screen, and can rejoin by itself after a countdown.");
        instance = this;
        setEnabled(true);
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.world != null) {
            ServerListEntry entry = mc.getCurrentServerEntry();
            server = entry != null && !mc.isIntegratedServerRunning() ? entry : null;
        } else if (mc.screen != null && !(mc.screen instanceof DisconnectedScreen) && !(mc.screen instanceof ConnectScreen)) {
            server = null;
        }
        if (ticks < 0 || !(mc.screen instanceof DisconnectedScreen)) return;
        if (--ticks <= 0) {
            ticks = -1;
            reconnect(mc);
        } else if (ticks % 20 == 19) {
            reconnect.message = label(ticks);
        }
    }

    /** Called after the disconnect screen lays out its buttons. */
    public static void decorate(int screenWidth, int screenHeight, List<ButtonWidget> buttons) {
        AutoReconnect m = instance;
        if (m == null) return;
        m.ticks = -1;
        if (!m.enabled() || m.server == null) return;
        int x = screenWidth / 2 - 100, bottom = screenHeight / 2;
        for (ButtonWidget b : buttons) {
            if (b.y + 20 >= bottom) {
                bottom = b.y + 20;
                x = b.x;
            }
        }
        int y = Math.min(bottom + 4, screenHeight - 24);
        boolean counting = m.automatic.get();
        int half = (200 - 4) / 2;
        m.reconnect = new ButtonWidget(RECONNECT, x, y, counting ? half : 200, 20, "Reconnect");
        buttons.add(m.reconnect);
        if (!counting) return;
        buttons.add(new ButtonWidget(CANCEL, x + 200 - half, y, half, 20, "Cancel"));
        m.ticks = m.delay.get() * 20;
        m.reconnect.message = label(m.ticks);
    }

    /** True when the click was one of ours. */
    public static boolean clicked(ButtonWidget button) {
        AutoReconnect m = instance;
        if (m == null) return false;
        if (button.id == RECONNECT) {
            m.ticks = -1;
            m.reconnect(Minecraft.getInstance());
            return true;
        }
        if (button.id == CANCEL) {
            m.ticks = -1;
            button.visible = false;
            m.reconnect.setWidth(200);
            m.reconnect.message = "Reconnect";
            return true;
        }
        return false;
    }

    private static String label(int ticks) {
        return "Reconnect (" + (ticks + 19) / 20 + ")";
    }

    private void reconnect(Minecraft mc) {
        if (server == null) return;
        // a failed attempt lands on a new disconnect screen, which counts down again
        mc.openScreen(new ConnectScreen(new MultiplayerScreen(new TitleScreen()), mc, server));
    }
}
