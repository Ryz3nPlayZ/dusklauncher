package dev.dusk.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.dusk.client.compat.ChatCompat;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.Features;
import dev.dusk.client.compat.Input;
import dev.dusk.client.config.DuskConfig;
import dev.dusk.client.cosmetics.CosmeticsManager;
import dev.dusk.client.cosmetics.LoadoutWatcher;
import dev.dusk.client.gui.MenuScreen;
import dev.dusk.client.hud.HudHooks;
import dev.dusk.client.hud.Raycast;
import dev.dusk.client.hud.TpsTracker;
import dev.dusk.client.media.MediaBackend;
import dev.dusk.client.module.ModuleManager;
import dev.dusk.client.modules.hud.ArmorStatus;
import dev.dusk.client.modules.hud.Biome;
import dev.dusk.client.modules.hud.Clock;
import dev.dusk.client.modules.hud.Cooldowns;
import dev.dusk.client.modules.hud.ResourcePacks;
import dev.dusk.client.modules.hud.Stopwatch;
import dev.dusk.client.modules.hud.ComboDisplay;
import dev.dusk.client.modules.hud.Compass;
import dev.dusk.client.modules.hud.Coordinates;
import dev.dusk.client.modules.hud.CpsCounter;
import dev.dusk.client.modules.hud.DayCounter;
import dev.dusk.client.modules.hud.Distance;
import dev.dusk.client.modules.hud.EntityCount;
import dev.dusk.client.modules.hud.FpsDisplay;
import dev.dusk.client.modules.hud.FullInventory;
import dev.dusk.client.modules.hud.LowDurability;
import dev.dusk.client.modules.hud.GameTime;
import dev.dusk.client.modules.hud.HeldItem;
import dev.dusk.client.modules.hud.InventoryDisplay;
import dev.dusk.client.modules.hud.Keystrokes;
import dev.dusk.client.modules.hud.LightLevel;
import dev.dusk.client.modules.hud.LookingAt;
import dev.dusk.client.modules.hud.ServerLag;
import dev.dusk.client.modules.misc.BackgroundFps;
import dev.dusk.client.modules.misc.LowInputLag;
import dev.dusk.client.modules.render.RenderScale;
import dev.dusk.client.modules.misc.ChatSearch;
import dev.dusk.client.modules.misc.SoundChanger;
import dev.dusk.client.modules.misc.NameHider;
import dev.dusk.client.modules.render.BlockHighlight;
import dev.dusk.client.modules.render.BossBarTweaks;
import dev.dusk.client.modules.render.ScoreboardTweaks;
import dev.dusk.client.modules.render.Styles;
import dev.dusk.client.modules.render.TabPing;
import dev.dusk.client.modules.hud.Memory;
import dev.dusk.client.modules.hud.Minimap;
import dev.dusk.client.modules.hud.NetherCoordinates;
import dev.dusk.client.modules.hud.Ping;
import dev.dusk.client.modules.hud.PitchDisplay;
import dev.dusk.client.modules.hud.Playtime;
import dev.dusk.client.modules.hud.PotionEffects;
import dev.dusk.client.modules.hud.Reach;
import dev.dusk.client.modules.hud.ServerAddress;
import dev.dusk.client.modules.hud.SignReader;
import dev.dusk.client.modules.hud.SneakStatus;
import dev.dusk.client.modules.hud.Speed;
import dev.dusk.client.modules.hud.SprintStatus;
import dev.dusk.client.modules.hud.Tps;
import dev.dusk.client.modules.hud.Weather;
import dev.dusk.client.modules.misc.ChatCopy;
import dev.dusk.client.modules.misc.ChatHeads;
import dev.dusk.client.modules.misc.ChatMentions;
import dev.dusk.client.modules.misc.ChatTimestamps;
import dev.dusk.client.modules.misc.CompactChat;
import dev.dusk.client.modules.misc.BoatMap;
import dev.dusk.client.modules.misc.AutoReconnect;
import dev.dusk.client.modules.misc.ChatHistory;
import dev.dusk.client.modules.misc.ChatMacros;
import dev.dusk.client.modules.misc.ConfirmDisconnect;
import dev.dusk.client.modules.misc.Statistics;
import dev.dusk.client.modules.misc.GameModeSwitcher;
import dev.dusk.client.modules.misc.TntCountdown;
import dev.dusk.client.modules.render.CustomCrosshair;
import dev.dusk.client.modules.render.CrosshairIndicator;
import dev.dusk.client.modules.render.ColorSaturation;
import dev.dusk.client.modules.render.ContainerPreview;
import dev.dusk.client.modules.render.DamageTint;
import dev.dusk.client.modules.render.FogControl;
import dev.dusk.client.modules.render.Fullbright;
import dev.dusk.client.modules.render.CustomSkies;
import dev.dusk.client.modules.render.LightOverlay;
import dev.dusk.client.modules.render.Hitbox;
import dev.dusk.client.modules.render.ItemScale;
import dev.dusk.client.modules.render.LegacyCombat;
import dev.dusk.client.modules.render.LowFire;
import dev.dusk.client.modules.render.TotemTweaks;
import dev.dusk.client.modules.render.GlintColor;
import dev.dusk.client.modules.render.ShieldTweaks;
import dev.dusk.client.modules.misc.Waypoints;
import dev.dusk.client.perf.Perf;
import dev.dusk.client.waypoints.WaypointCommands;
import dev.dusk.client.modules.render.MotionBlur;
import dev.dusk.client.modules.render.Nametags;
import dev.dusk.client.modules.render.BehindYou;
import dev.dusk.client.modules.render.Zoom;
import dev.dusk.client.modules.render.Freecam;
import dev.dusk.client.modules.render.Freelook;
import dev.dusk.client.modules.render.HungerInfo;
import dev.dusk.client.modules.render.CapePhysics;
import dev.dusk.client.modules.render.Particles;
import dev.dusk.client.modules.render.SkinLayers3D;
import dev.dusk.client.modules.render.FovChanger;
import dev.dusk.client.modules.hud.TotemCounter;
import dev.dusk.client.modules.hud.ItemCounter;
import dev.dusk.client.modules.hud.ItemPickups;
import dev.dusk.client.modules.hud.BedwarsResources;
import dev.dusk.client.modules.hud.SkyblockStats;
import dev.dusk.client.modules.misc.HypixelTweaks;
import dev.dusk.client.modules.misc.ScrollTransfer;
import dev.dusk.client.modules.misc.ScrollableTooltips;
import dev.dusk.client.modules.render.FancyThirdPerson;
import dev.dusk.client.modules.render.ItemPhysics;
import dev.dusk.client.modules.misc.SlotLock;
import dev.dusk.client.modules.misc.EnchantOracle;
import dev.dusk.client.modules.render.NoNightVision;
import dev.dusk.client.modules.render.NoPumpkinBlur;
import dev.dusk.client.modules.render.HideWorldBorder;
import dev.dusk.client.modules.render.TimeChanger;
import dev.dusk.client.modules.render.WeatherChanger;
import dev.dusk.client.modules.toggle.ToggleSprint;
import dev.dusk.client.server.ServerApi;
import dev.dusk.client.social.SocialNotifier;
import dev.dusk.client.gui.QuestsScreen;
import dev.dusk.client.gui.DuskSettingsScreen;
import dev.dusk.client.gui.DuskStatsScreen;
import dev.dusk.client.gui.SocialScreen;
import dev.dusk.client.gui.StylesScreen;
import dev.dusk.client.compat.ScreenWidgets;
import dev.dusk.client.render.highlight.HighlightPlatform;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point. Registers every module and the keybinds. Anti-cheat safety
 * rule: modules are client-side-only (rendering/HUD/input) and never alter
 * outbound packets or movement math.
 */
public class DuskClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("duskclient");
    private static ModuleManager modules;
    private static KeyMapping settingsKey;
    private static KeyMapping clipKey;
    private static KeyMapping recordKey;
    private static KeyMapping friendsKey;

    public static ModuleManager modules() {
        return modules;
    }

    /** The key that opens (and, inside the editor, closes) the HUD editor. */
    public static KeyMapping settingsKey() {
        return settingsKey;
    }

    /** Saves the clip buffer (Media → Clips). */
    public static KeyMapping clipKey() {
        return clipKey;
    }

    /** Starts and stops a screen recording (Media → Videos). */
    public static KeyMapping recordKey() {
        return recordKey;
    }

    /** Opens Friends & Chat. */
    public static KeyMapping friendsKey() {
        return friendsKey;
    }

    @Override
    public void onInitializeClient() {
        modules = new ModuleManager();
        // Keystroke-ish HUD
        // first, so it heads the Dusk section of Controls; module keys register with their modules
        settingsKey = Compat.registerKey("key.duskclient.settings", InputConstants.KEY_RSHIFT);
        modules.register(new Keystrokes());
        modules.register(new CpsCounter());
        modules.register(new FpsDisplay());
        modules.register(new dev.dusk.client.modules.hud.FpsSpoofer());
        modules.register(new Ping());
        modules.register(new Tps());
        modules.register(new ArmorStatus());
        modules.register(new HeldItem());
        modules.register(new PotionEffects());
        modules.register(new ComboDisplay());
        modules.register(new Reach());
        modules.register(new SprintStatus());
        modules.register(new SneakStatus());
        modules.register(new FullInventory());
        modules.register(new LowDurability());
        modules.register(new InventoryDisplay());
        TotemCounter totemCounter = new TotemCounter();
        modules.register(totemCounter);
        TotemCounter.register();
        ClientCommandRegistrationCallback.EVENT.register(TotemCounter::registerCommands);
        modules.register(new ItemCounter());
        modules.register(new ItemPickups());
        // Info HUD
        modules.register(new Coordinates());
        modules.register(new NetherCoordinates());
        modules.register(new Compass());
        modules.register(new Minimap());
        modules.register(new PitchDisplay());
        modules.register(new Speed());
        modules.register(new Biome());
        modules.register(new LightLevel());
        modules.register(new Clock());
        modules.register(new GameTime());
        modules.register(new DayCounter());
        modules.register(new Weather());
        modules.register(new Playtime());
        modules.register(new EntityCount());
        modules.register(new Memory());
        modules.register(new ServerAddress());
        modules.register(new Distance());
        modules.register(new SignReader());
        modules.register(new LookingAt());
        modules.register(new ServerLag());
        modules.register(new Stopwatch());
        modules.register(new ResourcePacks());
        Styles styles = new Styles();
        modules.register(styles);
        // Movement / render
        modules.register(new ToggleSprint());
        modules.register(new CustomCrosshair());
        modules.register(new CrosshairIndicator());
        modules.register(new Fullbright());
        modules.register(new MotionBlur());
        if (Compat.RENDER_SCALE) modules.register(new RenderScale());
        modules.register(new TntCountdown());
        modules.register(new NameHider());
        modules.register(new FovChanger());
        modules.register(new SlotLock());
        modules.register(new EnchantOracle());
        modules.register(new ScrollTransfer());
        modules.register(new ScrollableTooltips());
        // Hypixel: chat tweaks, Bed Wars and SkyBlock HUDs
        modules.register(new HypixelTweaks());
        HypixelTweaks.register();
        modules.register(new BedwarsResources());
        modules.register(new SkyblockStats());
        SkyblockStats.register();
        // BactroMod ports and friends; they hook client internals that differ per version (Features)
        if (Features.has("nopumpkinblur")) modules.register(new NoPumpkinBlur());
        if (Features.has("hideworldborder")) modules.register(new HideWorldBorder());
        if (Features.has("lowfire")) modules.register(new LowFire());
        if (Features.has("totemtweaks")) modules.register(new TotemTweaks());
        if (Features.has("glintcolor")) modules.register(new GlintColor());
        if (Features.has("cooldowns")) modules.register(new Cooldowns());
        if (Features.has("nonightvision")) modules.register(new NoNightVision());
        if (Features.has("shieldtweaks")) modules.register(new ShieldTweaks());
        if (Features.has("itemscale")) modules.register(new ItemScale());
        if (Features.has("itemphysics")) modules.register(new ItemPhysics());
        if (Features.has("fancythirdperson")) modules.register(new FancyThirdPerson());
        if (Features.has("emotes") && !FabricLoader.getInstance().isModLoaded("emotecraft")) modules.register(new dev.dusk.client.modules.misc.Emotes());
        if (Features.has("fogcontrol")) modules.register(new FogControl());
        if (Features.has("boatmap")) modules.register(new BoatMap());
        if (Features.has("gamemodeswitcher")) modules.register(new GameModeSwitcher());
        if (Features.has("timechanger")) modules.register(new TimeChanger());
        if (Features.has("weatherchanger")) modules.register(new WeatherChanger());
        if (Features.has("damagetint")) modules.register(new DamageTint());
        if (Features.has("colorsaturation")) modules.register(new ColorSaturation());
        if (Features.has("hitbox")) modules.register(new Hitbox());
        if (Features.has("particles")) modules.register(new Particles());
        if (Features.has("nametags")) modules.register(new Nametags());
        if (Features.has("scoreboard")) modules.register(new ScoreboardTweaks());
        if (Features.has("bossbar")) modules.register(new BossBarTweaks());
        // both step aside for the standalone mods the default pack already ships
        if (Features.has("tabping") && !FabricLoader.getInstance().isModLoaded("betterpingdisplay")) modules.register(new TabPing());
        if (Features.has("blockhighlight") && !FabricLoader.getInstance().isModLoaded("custom-block-highlight")) {
            modules.register(new BlockHighlight());
            HighlightPlatform.register();
        }
        if (Features.has("backgroundfps") && !FabricLoader.getInstance().isModLoaded("dynamic_fps")) modules.register(new BackgroundFps());
        // drawn by Nuit when it is installed (its interop reads the same packs)
        if (Features.has("customskies") && !FabricLoader.getInstance().isModLoaded("nuit") && !FabricLoader.getInstance().isModLoaded("nuit_interop")) modules.register(new CustomSkies());
        BehindYou behindYou = new BehindYou();
        modules.register(behindYou);
        // essentials the launcher's injection brings everywhere; each steps aside for its standalone mod
        FabricLoader fabric = FabricLoader.getInstance();
        Zoom zoom = fabric.isModLoaded("zoomify") ? null : new Zoom();
        if (zoom != null) modules.register(zoom);
        Freelook freelook = fabric.isModLoaded("freelook") || fabric.isModLoaded("perspectivemod") ? null : new Freelook();
        if (freelook != null) modules.register(freelook);
        Freecam freecam = fabric.isModLoaded("freecam") ? null : new Freecam();
        if (freecam != null) modules.register(freecam);
        if (!fabric.isModLoaded("appleskin")) modules.register(new HungerInfo());
        if (!fabric.isModLoaded("shulkerboxtooltip")) modules.register(new ContainerPreview());
        if (!fabric.isModLoaded("skinlayers3d")) modules.register(new SkinLayers3D());
        if (!fabric.isModLoaded("waveycapes")) modules.register(new CapePhysics());
        if (!fabric.isModLoaded("lightoverlay")) modules.register(new LightOverlay());
        modules.register(new CompactChat()); // Compact Chat
        modules.register(new ChatTimestamps()); // Plague's Chat Timestamps
        modules.register(new ChatMentions());
        if (ChatCompat.HEADS && !fabric.isModLoaded("chat_heads")) modules.register(new ChatHeads());
        modules.register(new ConfirmDisconnect());
        modules.register(new Statistics());
        modules.register(new ChatHistory());
        modules.register(new ChatSearch());
        ChatSearch.register();
        EnchantOracle.register();
        if (Features.has("chatcopy")) modules.register(new ChatCopy());
        ChatMacros chatMacros = new ChatMacros();
        modules.register(chatMacros);
        modules.register(new SoundChanger());
        modules.register(new AutoReconnect());
        if (LowInputLag.available()) modules.register(new LowInputLag());
        if (LegacyCombat.available() && !fabric.isModLoaded("oldanimations") && !fabric.isModLoaded("animatium")) {
            modules.register(new LegacyCombat());
        }
        AutoReconnect.register();
        Waypoints waypoints = new Waypoints();
        modules.register(waypoints);
        ClientCommandRegistrationCallback.EVENT.register(WaypointCommands::register);
        modules.register(new dev.dusk.client.voice.VoiceChat());
        modules.register(new dev.dusk.client.voice.VoiceHud());
        ClientCommandRegistrationCallback.EVENT.register(dev.dusk.client.voice.VoiceCommands::register);
        modules.loadConfig();
        DuskConfig.get(); // ensure duskclient.json exists for the launcher bridge
        CosmeticsManager.init();
        HudHooks.register();
        ServerApi.init();
        dev.dusk.client.voice.Voice.init();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            TpsTracker.reset();
            dev.dusk.client.voice.Voice.join();
            dev.dusk.client.hud.PingTracker.reset();
            ServerApi.greetIfListening();
            // the launcher reads these lines to show friends where you are; a replay is not a server
            if (MediaBackend.replaying()) return;
            var server = client.getCurrentServer();
            if (server != null && server.ip != null && !server.ip.isBlank()) LOGGER.info("[DuskPresence] server {}", server.ip);
            else {
                LOGGER.info("[DuskPresence] singleplayer");
                dev.dusk.client.social.WorldHost.onJoin(client);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ServerApi.reset();
            dev.dusk.client.voice.Voice.leave();
            LOGGER.info("[DuskPresence] menu");
        });
        clipKey = Compat.registerKey("key.duskclient.save_clip", InputConstants.KEY_F8);
        recordKey = Compat.registerKey("key.duskclient.record_video", InputConstants.KEY_F9);
        friendsKey = Compat.registerKey("key.duskclient.friends", Input.UNKNOWN);
        MediaBackend.init();
        SocialNotifier.start();
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof PauseScreen) {
                // Dusk+ has its own Social/Quests/Styles pages; these would open the old Dusk window
                if (!dev.dusk.client.gui.DuskLobbyScreen.yieldsToDuskPlus()) addFriendsButton(screen);
                replaceStatsButton(screen);
            }
        });

        Perf.Section housekeeping = Perf.part("Keybinds & housekeeping"), voice = Perf.part("Voice chat");
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            long t0 = Perf.start();
            LoadoutWatcher.tick();
            // vanilla's Statistics screen reached some other way than the pause menu
            if (Statistics.on() && Compat.currentScreen(client) instanceof Screen stats
                    && stats.getClass() == net.minecraft.client.gui.screens.achievement.StatsScreen.class) {
                DuskStatsScreen.show(DuskStatsScreen.parentOf(stats));
            }
            SocialNotifier.tick(client);
            dev.dusk.client.lobby.LobbyState.tick(client);
            while (settingsKey.consumeClick()) {
                Screen current = Compat.currentScreen(client);
                if (client.player != null && !(current instanceof MenuScreen)) {
                    Compat.setScreen(client, new DuskSettingsScreen(current));
                }
            }
            boolean changed = Fullbright.instance().tickKeys();
            changed |= modules.get(ToggleSprint.class).tickKeys();
            if (TimeChanger.instance() != null) changed |= TimeChanger.instance().tickKeys();
            changed |= ShieldTweaks.tickKeys();
            changed |= modules.tickToggleKeys(client);
            if (changed) modules.saveConfig();
            while (clipKey.consumeClick()) MediaBackend.saveClip();
            while (recordKey.consumeClick()) MediaBackend.toggleVideoRecording();
            while (friendsKey.consumeClick()) {
                Screen current = Compat.currentScreen(client);
                if (!(current instanceof SocialScreen)) SocialScreen.show(current);
            }
            behindYou.tickKeys();
            if (zoom != null) zoom.tickKeys();
            if (freelook != null) freelook.tickKeys();
            if (freecam != null) freecam.tickKeys();
            chatMacros.tickKeys();
            waypoints.tickKeys();
            styles.tickKey();
            totemCounter.tickKeys();
            if (modules.get(Distance.class).enabled() || modules.get(SignReader.class).enabled()) {
                Raycast.tick(client);
            }
            Perf.end(housekeeping, Perf.TICK, t0);
            modules.tick();
            t0 = Perf.start();
            dev.dusk.client.voice.Voice.tick(client);
            Perf.end(voice, Perf.TICK, t0);
        });
        LOGGER.info("DuskClient initialized with {} modules", modules.all().size());
    }

    /** The pause menu's Statistics button opens {@link DuskStatsScreen} while {@link Statistics} is on. */
    private static void replaceStatsButton(Screen screen) {
        if (!Statistics.on()) return;
        var widgets = ScreenWidgets.of(screen);
        Component label = Component.translatable("gui.stats");
        for (int i = 0; i < widgets.size(); i++) {
            AbstractWidget b = widgets.get(i);
            if (!(b instanceof Button) || !label.equals(b.getMessage())) continue;
            Button mine = Button.builder(b.getMessage(), x -> DuskStatsScreen.show(screen))
                    .bounds(b.getX(), b.getY(), b.getWidth(), b.getHeight()).build();
            mine.active = b.active;
            widgets.set(i, mine);
            return;
        }
    }

    /** Friends & Chat and Quests under the pause menu's buttons (none when the menu is hidden, F3+Esc). */
    private static void addFriendsButton(Screen screen) {
        var widgets = ScreenWidgets.of(screen);
        int x = -1, width = 204, bottom = 0;
        for (AbstractWidget b : widgets) {
            if (b.getY() + b.getHeight() >= bottom) {
                bottom = b.getY() + b.getHeight();
                x = b.getX();
                width = b.getWidth();
            }
        }
        if (x < 0) return;
        int n = SocialNotifier.badge(), q = SocialNotifier.ready();
        String label = n > 0 ? "Friends & Chat (" + n + ")" : "Friends & Chat";
        String quests = q > 0 ? "Quests (" + q + ")" : "Quests";
        // vanilla's paired rows: two 98s with 8 between, so the seam lines up with theirs
        int left = screen.width / 2 - width / 2, y = Math.min(bottom + 4, screen.height - 48), half = (width - 8) / 2;
        widgets.add(Button.builder(Component.literal(label), b -> SocialScreen.show(screen))
                .bounds(left, y, half, 20).build());
        widgets.add(Button.builder(Component.literal(quests), b -> QuestsScreen.show(screen))
                .bounds(left + width - half, y, half, 20).build());
        widgets.add(Button.builder(Component.literal("Styles"), b -> Compat.setScreen(net.minecraft.client.Minecraft.getInstance(), new StylesScreen(screen)))
                .bounds(left, y + 24, width, 20).build());
    }
}
