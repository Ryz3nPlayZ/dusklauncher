package dev.dusk.client;

import dev.dusk.client.gui.DuskSettingsScreen;
import dev.dusk.client.media.ScreenRecorder;
import dev.dusk.client.module.ModuleManager;
import dev.dusk.client.module.setting.KeySetting;
import dev.dusk.client.modules.misc.ChatCopy;
import dev.dusk.client.modules.misc.ChatFilter;
import dev.dusk.client.modules.misc.ChatHeads;
import dev.dusk.client.modules.misc.ChatHistory;
import dev.dusk.client.modules.misc.ChatMacros;
import dev.dusk.client.modules.misc.ChatMentions;
import dev.dusk.client.modules.misc.ChatSearch;
import dev.dusk.client.modules.misc.ChatTimestamps;
import dev.dusk.client.modules.misc.CompactChat;
import dev.dusk.client.modules.misc.HypixelTweaks;
import dev.dusk.client.modules.misc.NameHider;
import dev.dusk.client.modules.misc.Clips;
import dev.dusk.client.util.Guard;
import dev.dusk.client.modules.hud.ArmorStatus;
import dev.dusk.client.modules.hud.Battery;
import dev.dusk.client.modules.hud.BedwarsResources;
import dev.dusk.client.modules.hud.BedwarsTeams;
import dev.dusk.client.modules.hud.BedwarsUpgrades;
import dev.dusk.client.modules.misc.BedwarsAlerts;
import dev.dusk.client.modules.render.HeightLimit;
import dev.dusk.client.modules.hud.Biome;
import dev.dusk.client.modules.hud.BlockAbove;
import dev.dusk.client.modules.hud.Clock;
import dev.dusk.client.modules.hud.ComboDisplay;
import dev.dusk.client.modules.hud.Compass;
import dev.dusk.client.modules.hud.Coordinates;
import dev.dusk.client.modules.hud.CpsCounter;
import dev.dusk.client.modules.hud.CustomText;
import dev.dusk.client.modules.hud.DayCounter;
import dev.dusk.client.modules.hud.Distance;
import dev.dusk.client.modules.hud.EntityCount;
import dev.dusk.client.modules.hud.FpsDisplay;
import dev.dusk.client.modules.hud.GameTime;
import dev.dusk.client.modules.hud.HeldItem;
import dev.dusk.client.modules.hud.InventoryDisplay;
import dev.dusk.client.modules.hud.ItemCounter;
import dev.dusk.client.modules.hud.ItemPickups;
import dev.dusk.client.modules.hud.Keystrokes;
import dev.dusk.client.modules.hud.LightLevel;
import dev.dusk.client.modules.hud.LookingAt;
import dev.dusk.client.modules.hud.LowDurability;
import dev.dusk.client.modules.hud.Memory;
import dev.dusk.client.modules.hud.Ping;
import dev.dusk.client.modules.hud.PitchDisplay;
import dev.dusk.client.modules.hud.PlayerCount;
import dev.dusk.client.modules.hud.Playtime;
import dev.dusk.client.modules.hud.PotionEffects;
import dev.dusk.client.modules.hud.Reach;
import dev.dusk.client.modules.hud.ResourcePacks;
import dev.dusk.client.modules.hud.Saturation;
import dev.dusk.client.modules.hud.ServerAddress;
import dev.dusk.client.modules.hud.SneakStatus;
import dev.dusk.client.modules.hud.Speed;
import dev.dusk.client.modules.hud.SprintStatus;
import dev.dusk.client.modules.hud.Stopwatch;
import dev.dusk.client.modules.hud.Tps;
import dev.dusk.client.modules.hud.Weather;
import dev.dusk.client.modules.misc.LowInputLag;
import dev.dusk.client.modules.misc.MouseTweaks;
import dev.dusk.client.modules.misc.TntCountdown;
import dev.dusk.client.modules.movement.ToggleSprint;
import dev.dusk.client.modules.render.BlockHighlight;
import dev.dusk.client.modules.render.CrispVanillaCrosshair;
import dev.dusk.client.modules.render.CustomCrosshair;
import dev.dusk.client.modules.render.DamageTint;
import dev.dusk.client.modules.render.FovChanger;
import dev.dusk.client.modules.render.Freecam;
import dev.dusk.client.modules.render.Freelook;
import dev.dusk.client.modules.render.Fullbright;
import dev.dusk.client.modules.render.Hitbox;
import dev.dusk.client.modules.render.LowFire;
import dev.dusk.client.modules.render.CleanVoid;
import dev.dusk.client.modules.render.MotionBlur;
import dev.dusk.client.modules.render.Nametags;
import dev.dusk.client.modules.render.Particles;
import dev.dusk.client.modules.render.ScoreboardTweaks;
import dev.dusk.client.modules.render.TabPing;
import dev.dusk.client.modules.render.Zoom;
import dev.dusk.client.modules.misc.ConfirmDisconnect;
import dev.dusk.client.modules.misc.NumericalEnchants;
import dev.dusk.client.modules.misc.ScrollableTooltips;
import dev.dusk.client.modules.misc.AutoReconnect;
import dev.dusk.client.modules.misc.SoundChanger;
import dev.dusk.client.modules.render.NoPumpkinBlur;
import dev.dusk.client.modules.render.HungerInfo;
import dev.dusk.client.modules.render.SkinLayers3D;
import dev.dusk.client.modules.render.CapePhysics;
import dev.dusk.client.modules.render.RenderScale;
import dev.dusk.client.modules.render.FogControl;
import dev.dusk.client.modules.render.ItemScale;
import dev.dusk.client.modules.hud.FullInventory;
import dev.dusk.client.modules.hud.NetherCoordinates;
import dev.dusk.client.modules.hud.SignReader;
import dev.dusk.client.modules.hud.ServerLag;
import dev.dusk.client.modules.misc.SlotLock;
import dev.dusk.client.modules.render.CrosshairIndicator;
import dev.dusk.client.modules.render.LightOverlay;
import dev.dusk.client.modules.misc.Waypoints;
import dev.dusk.client.modules.render.BehindYou;
import dev.dusk.client.modules.render.BossBarTweaks;
import dev.dusk.client.modules.render.ColorSaturation;
import dev.dusk.client.modules.render.GlintColor;
import dev.dusk.client.modules.render.HurtCam;
import dev.dusk.client.modules.render.ItemPhysics;
import dev.dusk.client.modules.render.NoNightVision;
import dev.dusk.client.modules.render.TimeChanger;
import dev.dusk.client.modules.render.WeatherChanger;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.KeyBinding;
import net.ornithemc.osl.keybinds.api.KeybindRegistry;
import net.ornithemc.osl.lifecycle.api.client.MinecraftClientEvents;
import org.lwjgl.input.Keyboard;

/**
 * The Ornithe port's entry point. Modules are made once the client is up
 * (where Forge's init ran) and then read config/duskclient-hud.json, same ids
 * as 1.21.11 so configs copy over. Ticks come from OSL's lifecycle events;
 * the rest of what the Forge build took from Forge's event bus comes through
 * {@link DuskEvents}, called from the mixins in dev.dusk.client.mixin.events.
 *
 * <p>Left out against the Forge build, because Dusk+ (or a pinned mod) does
 * the same on this instance: the Dusk title screen, the pause menu's "Dusk
 * Client" button, Background FPS, and cosmetics.
 */
public class DuskClient implements ClientModInitializer {
    public static final String MODID = "duskclient";

    private static ModuleManager modules;
    private static KeyBinding menuKey;

    public static ModuleManager modules() { return modules; }

    public static KeyBinding settingsKey() { return menuKey; }

    @Override
    public void onInitializeClient() {
        MinecraftClientEvents.READY.register(DuskClient::init);
        MinecraftClientEvents.TICK_START.register(DuskClient::tickStart);
        MinecraftClientEvents.TICK_END.register(mc -> {
            dev.dusk.client.social.Quests.tick(mc);
            Guard.run("Hypixel location", null, () -> dev.dusk.client.util.HypixelLocation.tick(mc));
            if (modules == null) return;
            modules.tickToggleKeys(mc);
            modules.tick();
        });
    }

    private static void init(Minecraft mc) {
        dev.dusk.client.social.Quests.start();
        ModuleManager modules = new ModuleManager();
        menuKey = KeybindRegistry.register(new KeyBinding("key.duskclient.settings", Keyboard.KEY_RSHIFT, "Dusk Client"));

        // HUD elements, in the modern build's order so a copied config reads naturally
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
        modules.register(new LowDurability());
        modules.register(new InventoryDisplay());
        modules.register(new ItemCounter());
        modules.register(new ItemPickups());
        modules.register(new BedwarsResources());
        modules.register(new BedwarsTeams());
        modules.register(new BedwarsUpgrades());
        modules.register(new Coordinates());
        modules.register(new Compass());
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
        modules.register(new LookingAt());
        modules.register(new Stopwatch());
        modules.register(new ResourcePacks());
        modules.register(new Saturation());
        modules.register(new BlockAbove());
        modules.register(new CustomText());
        modules.register(new Battery());
        modules.register(new PlayerCount());
        modules.register(new dev.dusk.client.modules.hud.Minimap());
        // Movement / render / misc
        modules.register(new ToggleSprint());
        modules.register(new CustomCrosshair());
        modules.register(new Fullbright());
        modules.register(new MotionBlur());
        modules.register(new TntCountdown());
        modules.register(new FovChanger());
        modules.register(new LowFire());
        modules.register(new CleanVoid());
        modules.register(new dev.dusk.client.modules.render.CustomSkies());
        modules.register(new dev.dusk.client.modules.render.HideWorldBorder());
        modules.register(new DamageTint());
        modules.register(new Hitbox());
        modules.register(new Particles());
        modules.register(new Nametags());
        modules.register(new ScoreboardTweaks());
        modules.register(new HeightLimit());
        modules.register(new BedwarsAlerts());
        modules.register(new TabPing());
        modules.register(new BlockHighlight());
        modules.register(new MouseTweaks());
        modules.register(new Zoom());
        modules.register(new Freelook());
        modules.register(new Freecam());
        modules.register(new Clips());
        modules.register(new CompactChat());
        modules.register(new ChatHistory());
        modules.register(new ChatMacros());
        modules.register(new ChatSearch());
        modules.register(new ChatHeads());
        modules.register(new ChatMentions());
        modules.register(new ChatCopy());
        modules.register(new ChatTimestamps());
        modules.register(new dev.dusk.client.modules.misc.BackgroundFps());
        modules.register(new ChatFilter());
        modules.register(new NameHider());
        modules.register(new HypixelTweaks());
        modules.register(new dev.dusk.client.modules.misc.HypixelChat());
        modules.register(new dev.dusk.client.modules.misc.Tipper());
        if (LowInputLag.available()) modules.register(new LowInputLag());
        modules.register(new GlintColor());
        modules.register(new ItemPhysics());
        modules.register(new ColorSaturation());
        modules.register(new NoNightVision());
        modules.register(new TimeChanger());
        modules.register(new WeatherChanger());
        modules.register(new BehindYou());
        modules.register(new BossBarTweaks());
        modules.register(new HurtCam());
        modules.register(new ConfirmDisconnect());
        modules.register(new ScrollableTooltips());
        modules.register(new NumericalEnchants());
        modules.register(new Waypoints());
        modules.register(new AutoReconnect());
        modules.register(new SoundChanger());
        modules.register(new NoPumpkinBlur());
        modules.register(new HungerInfo());
        modules.register(new SkinLayers3D());
        modules.register(new CapePhysics());
        modules.register(new RenderScale());
        modules.register(new FogControl());
        modules.register(new FullInventory());
        modules.register(new ItemScale());
        modules.register(new NetherCoordinates());
        modules.register(new SignReader());
        modules.register(new ServerLag());
        modules.register(new SlotLock());
        modules.register(new CrosshairIndicator());
        modules.register(new LightOverlay());
        modules.register(new dev.dusk.client.modules.misc.QuickJoin());
        modules.register(new dev.dusk.client.modules.misc.LobbyTweaks());
        modules.register(new dev.dusk.client.modules.misc.BlockNotifier());
        modules.register(new dev.dusk.client.modules.misc.HypixelStats());
        modules.register(new dev.dusk.client.modules.hud.BedwarsMapName());
        modules.register(new dev.dusk.client.modules.hud.BedwarsGameMode());
        modules.register(new dev.dusk.client.modules.hud.TeammatesHud());
        modules.register(new dev.dusk.client.modules.render.HideArmor());
        // the keys were added after options.txt was read: give them their saved codes
        KeySetting.applySaved(mc, menuKey);
        modules.loadConfig();
        DuskClient.modules = modules;
    }

    private static void tickStart(Minecraft mc) {
        if (modules == null) return;
        // before the player reads its keys: latched sprint/sneak have to win
        final ToggleSprint sprint = modules.get(ToggleSprint.class);
        if (sprint != null) Guard.run("ToggleSprint tick", sprint, () -> sprint.preTick(mc));
        final Zoom zoom = modules.get(Zoom.class);
        if (zoom != null) Guard.run("Zoom keys", zoom, () -> zoom.tickKeys(mc));
        final Fullbright fullbright = modules.get(Fullbright.class);
        if (fullbright != null) Guard.run("Fullbright keys", fullbright, () -> {
            if (fullbright.tickKeys()) modules.markDirty();
        });
        final Freecam freecam = modules.get(Freecam.class);
        if (freecam != null) Guard.run("Freecam tick", freecam, () -> freecam.tickKeys(mc));
        final Freelook freelook = modules.get(Freelook.class);
        if (freelook != null) Guard.run("Freelook keys", freelook, () -> freelook.tickKeys(mc));
        final Clips clips = modules.get(Clips.class);
        if (clips != null) {
            Guard.run("Clips keys", clips, () -> clips.tickKeys(mc));
            // runs while Clips is off too: that is what ends the encoder
            Guard.run("Clips", clips, () -> ScreenRecorder.tick(mc));
        }
        // in-world only; in the pause menu Dusk+'s own panel has the button
        if (mc.player != null && mc.screen == null) {
            while (menuKey.consumeClick()) {
                mc.openScreen(new DuskSettingsScreen(null));
            }
        }
    }
}
