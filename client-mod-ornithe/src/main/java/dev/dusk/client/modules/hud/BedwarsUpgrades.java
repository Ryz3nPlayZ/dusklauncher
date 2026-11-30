package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.util.BedwarsParse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Your team's upgrades and queued traps, from the purchase lines in chat
 * ("Notch purchased Reinforced Armor II"); a "trap set off" line takes the
 * named trap, or the oldest, off the queue. Cleared on a new world or game
 * start. HyBedWars' upgrades HUD, behaviour only.
 */
public class BedwarsUpgrades extends TextHud {
    private static final List<String> SAMPLE = Arrays.asList("§bSharpened Swords", "§bReinforced Armor II",
            "§bManiac Miner I", "§c1. It's a trap!", "§c2. Alarm Trap");

    private final BoolSetting showTraps = add(new BoolSetting("traps", "Show traps", true));

    private final Map<String, String> upgrades = new LinkedHashMap<String, String>();
    private final List<String> traps = new ArrayList<String>();
    private ClientWorld seenWorld;

    public BedwarsUpgrades() {
        super("bedwarsupgrades", "Bed Wars Upgrades", "Your team's upgrades and traps, tracked from chat.");
        setPosition(10, 230);
    }

    @Override
    public void tick() {
        ClientWorld world = Minecraft.getInstance().world;
        if (world != seenWorld) {
            seenWorld = world;
            reset();
        }
    }

    @Override
    protected void onDisable() { reset(); }

    private void reset() {
        upgrades.clear();
        traps.clear();
    }

    public void onChat(String plain) {
        if (BedwarsParse.gameStart(plain)) {
            reset();
            return;
        }
        BedwarsParse.Upgrade u = BedwarsParse.upgrade(plain);
        if (u != null) {
            if (u.trap) traps.add(u.display);
            else {
                upgrades.remove(u.family); // re-added last, in purchase order
                upgrades.put(u.family, u.display);
            }
            return;
        }
        String set = BedwarsParse.trapSetOff(plain);
        if (set == null || traps.isEmpty()) return;
        for (int i = 0; i < traps.size(); i++) {
            if (!set.isEmpty() && traps.get(i).toLowerCase(Locale.ROOT).contains(set)) {
                traps.remove(i);
                return;
            }
        }
        traps.remove(0);
    }

    private List<String> lines(HudContext ctx) {
        List<String> out = new ArrayList<String>();
        for (String u : upgrades.values()) out.add("§b" + u);
        if (showTraps.get()) for (int i = 0; i < traps.size(); i++) out.add("§c" + (i + 1) + ". " + traps.get(i));
        return out.isEmpty() && ctx.editing() ? SAMPLE : out;
    }

    @Override
    protected String text(HudContext ctx) {
        return upgrades.isEmpty() && (traps.isEmpty() || !showTraps.get()) ? null : "";
    }

    @Override
    public int width(HudContext ctx) {
        int w = 0;
        for (String s : lines(ctx)) w = Math.max(w, ctx.textWidth(s));
        return w;
    }

    @Override
    public int height(HudContext ctx) {
        int n = lines(ctx).size();
        return n == 0 ? 0 : n * (ctx.lineHeight() + 1) - 1;
    }

    @Override
    public void render(Canvas c, HudContext ctx) {
        int y = 0;
        for (String s : lines(ctx)) {
            c.text(s, 0, y, textColor(), shadow.get());
            y += ctx.lineHeight() + 1;
        }
    }
}
