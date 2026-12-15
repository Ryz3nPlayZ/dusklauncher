package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.HudElement;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.HypixelLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.resource.Identifier;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.world.WorldSettings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Your Bed Wars teammates with their skin face and health, struck through
 * while dead. Teams come from the tab list's colour before the one-letter
 * team tag ("[1152✫] B Name"), so rank colours in the pre-game lobby never
 * count. HyBedWars' Teammates HUD (GPL-3.0, TomekoYT); vertical layout only.
 */
public class TeammatesHud extends HudElement {
    private static final Identifier ICONS = new Identifier("textures/gui/icons.png");
    private static final int ROW_H = 10, HEAD = 8, HEART = 9, GAP = 4;

    private final BoolSetting showHead = add(new BoolSetting("showHead", "Player heads", true), "Players");
    private final BoolSetting showSelf = add(new BoolSetting("showSelf", "Show yourself", false), "Players");
    private final BoolSetting showDead = add(new BoolSetting("showDead", "Show dead teammates", true), "Players");
    private final IntSetting maxPlayers = add(new IntSetting("maxPlayers", "Most shown", 10, 1, 40, 1, ""), "Players");
    private final BoolSetting castleNearby = add(new BoolSetting("castleNearby", "Only nearby in Castle", true), "Players");
    private final IntSetting castleRange = add(new IntSetting("castleRange", "Castle range", 25, 5, 100, 1, " blocks"), "Players");
    private final BoolSetting showHeart = add(new BoolSetting("showHeart", "Heart icon", true), "Health");
    private final BoolSetting colorHealth = add(new BoolSetting("colorHealth", "Colour by health", true), "Health");
    private final BoolSetting shadow = add(new BoolSetting("shadow", "Text shadow", true), "Health");

    private static final class Mate {
        final String name;
        final float health, maxHealth;
        final boolean dead;
        final Identifier skin;

        Mate(String name, float health, float maxHealth, boolean dead, Identifier skin) {
            this.name = name;
            this.health = health;
            this.maxHealth = maxHealth;
            this.dead = dead;
            this.skin = skin;
        }
    }

    private static final List<Mate> SAMPLE = java.util.Arrays.asList(
            new Mate("§cTeammateOne", 20, 20, false, null), new Mate("§cTeammateTwo", 11, 20, false, null),
            new Mate("§cTeammateThree", 4, 20, false, null), new Mate("§cTeammateFour", 0, 20, true, null));

    private final Map<String, Identifier> known = new LinkedHashMap<String, Identifier>();
    private char knownColor;
    private String knownServer;
    private List<Mate> rows = Collections.emptyList();

    public TeammatesHud() {
        super("teammateshud", "Bed Wars Teammates", "Your Bed Wars teammates and their health.");
        castleRange.visibleWhen(castleNearby::get);
        setPosition(5, 60);
    }

    @Override
    public void tick() {
        try {
            rows = HypixelLocation.inBedwars() && HypixelLocation.inGame() ? collect(Minecraft.getInstance()) : Collections.<Mate>emptyList();
        } catch (RuntimeException e) {
            rows = Collections.emptyList();
        }
    }

    private List<Mate> list(HudContext ctx) {
        return rows.isEmpty() && ctx.editing() ? SAMPLE : rows;
    }

    @Override
    public boolean visible(HudContext ctx) { return ctx.player() != null && !list(ctx).isEmpty(); }

    // ---- collecting -----------------------------------------------------------------

    private List<Mate> collect(Minecraft mc) {
        ClientPlayNetworkHandler net = mc.getNetworkHandler();
        if (mc.player == null || mc.world == null || net == null) return Collections.emptyList();
        String server = HypixelLocation.server();
        if (server == null ? knownServer != null : !server.equals(knownServer)) {
            knownServer = server;
            known.clear();
            knownColor = 0;
        }
        String myName = mc.player.getName();
        PlayerInfo myInfo = net.getOnlinePlayer(mc.player.getUuid());
        char myColor = myInfo == null ? 0 : teamColor(mc, myInfo);
        if (myColor == 0 || myColor == '7') {
            // spectating after your own final kill: keep showing the team you had
            if (!showDead.get() || knownColor == 0) return Collections.emptyList();
            myColor = knownColor;
        } else if (myColor != knownColor) {
            known.clear();
            knownColor = myColor;
        }

        String mode = HypixelLocation.mode();
        boolean nearby = castleNearby.get() && mode != null && mode.toUpperCase(Locale.ROOT).contains("CASTLE");
        double rangeSq = (double) castleRange.get() * castleRange.get();
        final Map<Mate, Double> distances = new HashMap<Mate, Double>();
        List<Mate> out = new ArrayList<Mate>();
        Set<String> inTab = new HashSet<String>();

        for (PlayerInfo info : net.getOnlinePlayers()) {
            String name = info.getProfile().getName();
            Identifier skin = info.getSkinTexture();
            char color = teamColor(mc, info);
            boolean spectator = info.getGameMode() == WorldSettings.GameMode.SPECTATOR;
            boolean alive = !spectator && color == myColor;
            if (alive) known.put(name, skin);
            else if (!spectator && color != 0 && color != '7') known.remove(name);
            inTab.add(name);
            if (!showSelf.get() && name.equals(myName)) continue;
            String display = "§" + myColor + name;
            PlayerEntity player = mc.world.getPlayer(name);

            if (nearby) {
                if (!alive || player == null) continue;
                double d = player.squaredDistanceTo(mc.player);
                if (d > rangeSq) continue;
                Mate m = dead(player) ? new Mate(display, 0, player.getMaxHealth(), true, skin)
                        : new Mate(display, player.getHealth() + player.getAbsorption(), player.getMaxHealth(), false, skin);
                if (!m.dead || showDead.get()) {
                    distances.put(m, d);
                    out.add(m);
                }
                continue;
            }
            if (!alive) {
                if (showDead.get() && known.containsKey(name)) out.add(new Mate(display, 0, 20, true, skin));
            } else if (player != null && dead(player)) {
                if (showDead.get()) out.add(new Mate(display, 0, player.getMaxHealth(), true, skin));
            } else if (player != null) {
                out.add(new Mate(display, player.getHealth() + player.getAbsorption(), player.getMaxHealth(), false, skin));
            } else {
                out.add(new Mate(display, tabHealth(mc, name), 20, false, skin));
            }
        }
        // final-killed teammates leave the tab list; keep them listed as dead
        if (showDead.get() && !nearby) {
            for (Map.Entry<String, Identifier> e : known.entrySet()) {
                if (inTab.contains(e.getKey()) || !showSelf.get() && e.getKey().equals(myName)) continue;
                out.add(new Mate("§" + myColor + e.getKey(), 0, 20, true, e.getValue()));
            }
        }
        if (nearby) Collections.sort(out, (a, b) -> Double.compare(distances.get(a), distances.get(b)));
        else Collections.sort(out, (a, b) -> plain(a.name).compareToIgnoreCase(plain(b.name)));
        return out.size() > maxPlayers.get() ? new ArrayList<Mate>(out.subList(0, maxPlayers.get())) : out;
    }

    private static boolean dead(PlayerEntity p) {
        return p.removed || p.getHealth() <= 0;
    }

    /** The tab list's health objective (Bed Wars shows hearts there), -1 when unknown. */
    private static float tabHealth(Minecraft mc, String name) {
        Scoreboard board = mc.world.getScoreboard();
        ScoreboardObjective objective = board == null ? null : board.getDisplayObjective(0);
        if (objective == null) return -1;
        ScoreboardScore score = board.getScores(name).get(objective);
        return score == null ? -1 : score.get();
    }

    /** The last colour code before a one-letter uppercase team tag in front of the name; 0 = no team. */
    private static char teamColor(Minecraft mc, PlayerInfo info) {
        String formatted = mc.gui.getPlayerTabOverlay().getDisplayName(info);
        String name = info.getProfile().getName();
        int at = formatted == null ? -1 : formatted.indexOf(name);
        if (at < 0) return 0;
        String prefix = formatted.substring(0, at);
        String tag = plain(prefix).trim();
        tag = tag.substring(tag.lastIndexOf(' ') + 1);
        if (tag.length() != 1 || !Character.isUpperCase(tag.charAt(0))) return 0;
        char color = 0;
        for (int i = 0; i < prefix.length() - 1; i++) {
            if (prefix.charAt(i) != '§') continue;
            char code = Character.toLowerCase(prefix.charAt(i + 1));
            if (code >= '0' && code <= '9' || code >= 'a' && code <= 'f') color = code;
        }
        return color;
    }

    private static String plain(String s) { return s.replaceAll("§.", ""); }

    // ---- drawing --------------------------------------------------------------------

    private String nameText(Mate m) { return m.dead ? "§7§m" + plain(m.name) : m.name; }

    private String healthText(Mate m) {
        if (m.dead) return "§7Dead";
        if (m.health < 0) return "§7?";
        String color = "§f";
        if (colorHealth.get()) {
            float f = m.health / Math.max(1f, m.maxHealth);
            color = f > 0.6f ? "§a" : f > 0.3f ? "§e" : "§c";
        }
        return color + (int) Math.ceil(m.health);
    }

    private int nameX() { return showHead.get() ? HEAD + 2 : 0; }

    private int maxWidth(HudContext ctx, boolean names) {
        int w = 0;
        for (Mate m : list(ctx)) w = Math.max(w, ctx.textWidth(names ? nameText(m) : healthText(m)));
        return w;
    }

    @Override
    public int width(HudContext ctx) {
        return nameX() + maxWidth(ctx, true) + GAP + (showHeart.get() ? HEART + 1 : 0) + maxWidth(ctx, false);
    }

    @Override
    public int height(HudContext ctx) { return Math.max(1, list(ctx).size()) * ROW_H - 1; }

    @Override
    public void render(Canvas c, HudContext ctx) {
        int heartX = nameX() + maxWidth(ctx, true) + GAP;
        int healthX = heartX + (showHeart.get() ? HEART + 1 : 0);
        int y = 0;
        for (Mate m : list(ctx)) {
            if (showHead.get()) {
                Identifier skin = m.skin != null ? m.skin : new Identifier("textures/entity/steve.png");
                c.blit(skin, 0, y, 8, 8, HEAD, HEAD, 64, 64);
                c.blit(skin, 0, y, 40, 8, HEAD, HEAD, 64, 64);
                if (m.dead) c.fill(0, y, HEAD, y + HEAD, 0x80000000);
            }
            c.text(nameText(m), nameX(), y, 0xFFFFFFFF, shadow.get());
            if (showHeart.get()) {
                c.blit(ICONS, heartX, y - 1, 16, 0, HEART, HEART, 256, 256);
                if (!m.dead) c.blit(ICONS, heartX, y - 1, 52, 0, HEART, HEART, 256, 256);
            }
            c.text(healthText(m), healthX, y, 0xFFFFFFFF, shadow.get());
            y += ROW_H;
        }
    }
}
