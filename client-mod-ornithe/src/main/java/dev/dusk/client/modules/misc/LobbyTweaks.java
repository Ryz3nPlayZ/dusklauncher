package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.HypixelLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.inventory.ChestScreen;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.inventory.menu.ChestMenu;
import net.minecraft.inventory.slot.InventorySlot;
import net.minecraft.item.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Hypixel lobby comforts: middle-click lobby menu items (and the Bed Wars
 * shop) so they don't pick up, mute lobby sounds, cap FPS in Limbo, and
 * let /play from Limbo work by going to a lobby first. HyLobby's
 * Middle Click GUI Items, Sound Silencer, Limbo Limiter and Limbo Play Helper
 * (GPL-3.0, TomekoYT), and HyBedWars' shop middle-click (GPL-3.0, TomekoYT).
 */
public class LobbyTweaks extends Module {
    private static final List<String> SHOP_TITLES = Arrays.asList("Quick Buy", "Blocks", "Melee", "Armor", "Tools",
            "Ranged", "Potions", "Utility", "Rotating Items", "Upgrades & Traps");
    private static final int LIMBO_SETTLE = 5, PLAY_DELAY = 20;

    private static LobbyTweaks instance;

    private final BoolSetting middleClick = add(new BoolSetting("middleClick", "Middle-click lobby items", true), "Menus");
    private final BoolSetting middleClickShop = add(new BoolSetting("middleClickShop", "Middle-click Bed Wars shop", true), "Menus");

    private final BoolSetting limboLimiter = add(new BoolSetting("limboLimiter", "Limbo FPS limit", false), "Limbo");
    private final IntSetting limboFps = add(new IntSetting("limboFps", "Limbo FPS", 15, 1, 60, 1, " FPS"), "Limbo");
    private final BoolSetting playHelper = add(new BoolSetting("playHelper", "/play from Limbo", true), "Limbo");

    private final BoolSetting silentLobby = add(new BoolSetting("silentLobby", "Silent lobby", false), "Lobby sounds");
    private final Mute[] mutes = {
            mute("muteSteps", "Footsteps", "step."),
            mute("muteSlime", "Slimes", "mob.slime"),
            mute("muteDragon", "Ender dragon", "mob.enderdragon"),
            mute("muteWither", "Wither", "mob.wither"),
            mute("mutePickup", "Item pickup", "random.pop"),
            mute("muteOrb", "Experience orbs", "random.orb"),
            mute("muteTnt", "Primed TNT", "game.tnt.primed"),
            mute("muteExplode", "Explosions", "random.explode"),
            mute("muteDelivery", "Delivery man", "mob.chicken.plop"),
            mute("muteNotes", "Note blocks", "note."),
            mute("muteFireworks", "Fireworks", "fireworks."),
            mute("muteLevelup", "Level up", "random.levelup"),
            mute("muteArrows", "Arrows", "random.bow", "random.bowhit"),
            mute("muteBats", "Bats", "mob.bat."),
            mute("muteFire", "Fire", "fire."),
            mute("muteEndermen", "Endermen", "mob.endermen."),
            mute("muteDoors", "Doors", "random.door_open", "random.door_close"),
            mute("mutePortals", "Portals", "portal."),
    };

    private int limboTicks, playTicks;
    private String queuedPlay;
    private boolean sending, middleClicking;

    private static final class Mute {
        final BoolSetting on;
        final String[] prefixes;

        Mute(BoolSetting on, String[] prefixes) {
            this.on = on;
            this.prefixes = prefixes;
        }
    }

    private Mute mute(String id, String name, String... prefixes) {
        BoolSetting s = add(new BoolSetting(id, name, false), "Lobby sounds");
        s.visibleWhen(() -> !silentLobby.get());
        return new Mute(s, prefixes);
    }

    public LobbyTweaks() {
        super("lobbytweaks", "Lobby Tweaks", Category.MISC,
                "Hypixel lobbies: middle-click menu items, mute lobby sounds, Limbo FPS cap and /play from Limbo.");
        instance = this;
        limboFps.visibleWhen(limboLimiter::get);
        setEnabled(true);
    }

    private static LobbyTweaks active() {
        return instance != null && instance.enabled() ? instance : null;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        limboTicks = HypixelLocation.inLimbo() ? limboTicks + 1 : 0;
        if (queuedPlay == null) return;
        if (mc.player == null) {
            queuedPlay = null;
        } else if (++playTicks >= PLAY_DELAY) {
            String play = queuedPlay;
            queuedPlay = null;
            mc.player.sendChat(play);
        }
    }

    // ---- Limbo -------------------------------------------------------------------

    /** Outgoing chat; true cancels it. /play in Limbo goes to a lobby first, then plays. */
    public static boolean command(String message) {
        LobbyTweaks m = active();
        if (m == null || m.sending || !m.playHelper.get() || !HypixelLocation.inLimbo()) return false;
        if (!message.toLowerCase(Locale.ROOT).startsWith("/play ")) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        m.queuedPlay = message;
        m.playTicks = 0;
        m.sending = true;
        try {
            mc.player.sendChat("/l");
        } finally {
            m.sending = false;
        }
        return true;
    }

    private boolean limboCapping(int vanilla) {
        return limboLimiter.get() && limboTicks >= LIMBO_SETTLE && vanilla > limboFps.get();
    }

    /** Minecraft.getMaxFramerate's result, capped while sitting in Limbo. */
    public static int limboFps(int vanilla) {
        LobbyTweaks m = active();
        return m != null && m.limboCapping(vanilla) ? m.limboFps.get() : vanilla;
    }

    /** True while the Limbo cap is in force, so vanilla syncs to it even at "unlimited". */
    public static boolean limboCapped() {
        LobbyTweaks m = active();
        return m != null && m.limboLimiter.get() && m.limboTicks >= LIMBO_SETTLE;
    }

    // ---- sounds ------------------------------------------------------------------

    /** A sound's volume in a Hypixel lobby: zero when silenced. */
    public static float volume(String path, float vanilla) {
        LobbyTweaks m = active();
        if (m == null || vanilla <= 0 || path == null || !HypixelLocation.inLobby()) return vanilla;
        // menu clicks stay so the lobby still feels responsive
        if (m.silentLobby.get()) return path.startsWith("gui.") ? vanilla : 0;
        for (Mute mute : m.mutes) {
            if (!mute.on.get()) continue;
            for (String p : mute.prefixes) if (path.startsWith(p)) return 0;
        }
        return vanilla;
    }

    // ---- middle-click ------------------------------------------------------------

    /**
     * A left-click in a chest menu: true when it should be sent as a
     * middle-click instead (opens the item's menu without picking it up).
     */
    public static boolean middleClick(InventoryMenuScreen screen, InventorySlot slot, int button, int clickType) {
        LobbyTweaks m = active();
        if (m == null || m.middleClicking || button != 0 || clickType != 0 || slot == null) return false;
        if (!(screen instanceof ChestScreen) || !(screen.menu instanceof ChestMenu) || !HypixelLocation.onHypixel()) return false;
        ItemStack stack = slot.getItem();
        if (stack == null) return false;
        String title = plain(((ChestMenu) screen.menu).getChest().getName());
        boolean lobby = m.middleClick.get() && HypixelLocation.inLobby() && !HypixelLocation.inDuels()
                && !title.contains("Layout Editor") && !isRandomPick(stack);
        boolean shop = m.middleClickShop.get() && HypixelLocation.inBedwars() && SHOP_TITLES.contains(title);
        return (lobby || shop) && !hasClickHint(stack);
    }

    /** Runs the replacement click; the guard keeps it from being caught again. */
    public static void runMiddleClick(Runnable click) {
        LobbyTweaks m = instance;
        if (m == null) return;
        m.middleClicking = true;
        try {
            click.run();
        } finally {
            m.middleClicking = false;
        }
    }

    private static boolean isRandomPick(ItemStack stack) {
        String name = plain(stack.getHoverName());
        return name.equals("Random Map") || name.equals("Random Favorite");
    }

    /** Items that say "left-click"/"right-click" already mean something by those buttons. */
    private static boolean hasClickHint(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        List<String> lines;
        try {
            lines = stack.getTooltip(mc.player, false);
        } catch (Throwable t) {
            return true;
        }
        for (String line : lines) {
            String l = plain(line).toLowerCase(Locale.ROOT);
            if (l.contains("right-click to launch")) continue;
            if (l.contains("right-click") || l.contains("right click") || l.contains("left-click") || l.contains("left click")) return true;
        }
        return false;
    }

    private static String plain(String s) {
        return s == null ? "" : s.replaceAll("§.", "").trim();
    }
}
