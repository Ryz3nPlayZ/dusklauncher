package dev.dusk.client.modules.misc;

import dev.dusk.client.BedwarsEvents;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.util.HypixelLocation;
import dev.dusk.client.util.NotifySounds;
import dev.dusk.client.util.BedwarsParse;
import dev.dusk.client.util.BedwarsParse.TeamLine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.living.effect.StatusEffect;
import net.minecraft.resource.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * A big on-screen line and a ping for the Bed Wars moments worth looking up
 * for: your bed going (chat's "Your Bed was destroyed", or your sidebar row
 * losing its ✔), a teammate dying (a death line whose victim is in your team
 * colour), Mining Fatigue landing on you (an enemy's trap), and optionally
 * other teams' beds. Can also switch the hearts to hardcore once your bed is
 * gone. HyBedWars' alerts, behaviour only.
 */
public class BedwarsAlerts extends TextHud {
    private static final long SHOW_MS = 3000, DEDUPE_MS = 8000;
    private static BedwarsAlerts instance;

    private final BoolSetting ownBed = add(new BoolSetting("ownBed", "Your bed destroyed", true), "Alerts");
    private final BoolSetting teammateDeath = add(new BoolSetting("teammateDeath", "Teammate died", true), "Alerts");
    private final BoolSetting miningFatigue = add(new BoolSetting("miningFatigue", "Mining Fatigue (trap)", true), "Alerts");
    private final BoolSetting otherBeds = add(new BoolSetting("otherBeds", "Other teams' beds", false), "Alerts");
    private final BoolSetting sound = add(new BoolSetting("sound", "Sound", true), "Alerts");
    // HyBedWars (GPL-3.0, TomekoYT): its own sound for a teammate's death, and fatigue alerts off in SkyBlock
    private final ChoiceSetting deathSound = add(new ChoiceSetting("deathSound", "Teammate death sound", NotifySounds.NAMES[1], NotifySounds.NAMES), "Alerts");
    private final BoolSetting skyblockFatigue = add(new BoolSetting("skyblockFatigue", "Mining Fatigue in SkyBlock", false), "Alerts");
    private final BoolSetting hardcore = add(new BoolSetting("hardcoreHearts", "Hardcore hearts once your bed is gone", false), "Hearts");

    private final Map<String, BedwarsParse.State> lastStates = new HashMap<String, BedwarsParse.State>();
    private final Map<String, Long> lastFired = new HashMap<String, Long>();
    private ClientWorld seenWorld;
    private boolean fatigued, bedGoneInChat, bedGone;
    private String alert;
    private int alertColor;
    private long alertUntil;

    public BedwarsAlerts() {
        super("bedwarsalerts", "Bed Wars Alerts", "Alerts for your bed, teammates' deaths and Mining Fatigue traps.");
        instance = this;
        scale.set(200);
        setPosition(150, 50);
    }

    @Override
    public Category category() { return Category.MISC; }

    public static boolean hardcoreHearts() {
        BedwarsAlerts m = instance;
        return m != null && m.enabled() && m.hardcore.get() && m.bedGone;
    }

    @Override
    protected void onDisable() { reset(); }

    private void reset() {
        lastStates.clear();
        lastFired.clear();
        fatigued = bedGoneInChat = bedGone = false;
        alert = null;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.world != seenWorld) {
            seenWorld = mc.world;
            reset();
        }
        if (mc.world == null || mc.player == null) return;

        TeamLine mine = BedwarsEvents.myTeam(mc);
        for (TeamLine t : BedwarsEvents.teams(mc)) {
            BedwarsParse.State before = lastStates.put(t.name, t.state);
            if (before != BedwarsParse.State.BED || t.state == BedwarsParse.State.BED) continue;
            if (mine != null && t.name.equals(mine.name)) ownBedGone();
            else otherBedGone(t.name, t.color);
        }
        bedGone = bedGoneInChat || mine != null && mine.state != BedwarsParse.State.BED;

        boolean now = mc.player.hasStatusEffect(StatusEffect.MINING_FATIGUE);
        if (now && !fatigued && miningFatigue.get() && (skyblockFatigue.get() || !HypixelLocation.inSkyblock())) fire("fatigue", "Mining Fatigue! A trap went off", 0xFFFFAA00, 0.5f);
        fatigued = now;
    }

    public void onChat(String raw, String plain) {
        Minecraft mc = Minecraft.getInstance();
        if (BedwarsParse.gameStart(plain)) {
            bedGoneInChat = false;
            return;
        }
        if (BedwarsParse.ownBedDestroyed(plain)) {
            ownBedGone();
            return;
        }
        String team = BedwarsParse.teamBedDestroyed(plain);
        if (team != null) {
            TeamLine mine = BedwarsEvents.myTeam(mc);
            if (mine != null && mine.name.equalsIgnoreCase(team)) ownBedGone();
            else otherBedGone(team, BedwarsParse.teamColor(team));
            return;
        }
        String victim = BedwarsParse.deathVictim(plain);
        if (victim == null || !teammateDeath.get() || mc.player == null) return;
        if (victim.equals(mc.player.getName()) || BedwarsEvents.teams(mc).isEmpty()) return;
        char mine = BedwarsEvents.myColor(mc);
        if (mine != 0 && BedwarsParse.colorAt(raw) == mine) fire("death " + victim, victim + " died", 0xFFFF5555, -deathSound.index() - 1);
    }

    private void ownBedGone() {
        bedGoneInChat = true;
        bedGone = true;
        if (ownBed.get()) fire("bed you", "Your bed was destroyed!", 0xFFFF5555, 0.6f);
    }

    private void otherBedGone(String team, char color) {
        if (!otherBeds.get()) return;
        int rgb = color == 0 ? 0xFFFFFF : textColorOf(color);
        fire("bed " + team.toLowerCase(java.util.Locale.ROOT), team + " bed destroyed", 0xFF000000 | rgb, 1.0f);
    }

    /** The RGB vanilla's font gives a § colour code. */
    private static int textColorOf(char code) {
        int i = Character.digit(code, 16);
        int j = (i >> 3 & 1) * 85;
        int r = (i >> 2 & 1) * 170 + j, g = (i >> 1 & 1) * 170 + j, b = (i & 1) * 170 + j;
        if (i == 6) r += 85;
        return r << 16 | g << 8 | b;
    }

    /** A negative pitch picks NotifySounds entry -pitch-1 instead of the pling. */
    private void fire(String key, String text, int argb, float pitch) {
        long now = System.currentTimeMillis();
        Long last = lastFired.get(key);
        if (last != null && now - last < DEDUPE_MS) return;
        lastFired.put(key, now);
        alert = text;
        alertColor = argb;
        alertUntil = now + SHOW_MS;
        if (sound.get() && pitch < 0) {
            NotifySounds.play((int) -pitch - 1);
        } else if (sound.get()) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.of(new Identifier("note.pling"), pitch));
        }
    }

    @Override
    protected String text(HudContext ctx) {
        return alert != null && System.currentTimeMillis() < alertUntil ? alert : null;
    }

    @Override
    protected String sample() { return "Your bed was destroyed!"; }

    @Override
    protected int color(HudContext ctx) {
        return chroma.get() || text(ctx) == null ? textColor() : alertColor;
    }
}
