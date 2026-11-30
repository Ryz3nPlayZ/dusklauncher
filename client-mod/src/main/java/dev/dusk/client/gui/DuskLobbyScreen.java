package dev.dusk.client.gui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.realmsclient.RealmsMainScreen;
import dev.dusk.client.account.DuskAccount;
import dev.dusk.client.compat.Compat;
import dev.dusk.client.compat.LobbyCompat;
import dev.dusk.client.compat.SkinCompat;
import dev.dusk.client.config.DuskConfig;
import dev.dusk.client.gui.widget.TextFieldWidget;
import dev.dusk.client.gui.widget.ToggleWidget;
import dev.dusk.client.lobby.LobbyState;
import dev.dusk.client.media.MediaScreen;
import dev.dusk.client.social.Heads;
import dev.dusk.client.social.Social;
import dev.dusk.client.social.SocialNotifier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The menu after launch, laid out after OneClient's lobby: the last place you
 * played as a still 360° behind everything, a top bar of tabs (Home, Friends,
 * Stats, then Quests and the Wardrobe) between the wordmark and the
 * shortcuts and account pill, and on Home a welcome with Play straight back
 * into that place, your model to turn with the mouse, and a column of cards.
 * The palette cell opens the customizer: the backdrop, the music, how dark,
 * and which cards.
 *
 * Immediate mode: every frame lays out and draws, and records what can be
 * clicked as it goes, so a click hits exactly what was drawn last frame.
 */
public class DuskLobbyScreen extends DuskScreen {

    // ---- routing --------------------------------------------------------------

    /** The menu to show after launch and after leaving a world: the lobby, or the plain title screen. */
    public static Screen menu() {
        // Dusk+ (the OneClient lobby fork) owns the menu when it's loaded:
        // hand it vanilla's title screen, which it replaces itself
        if (yieldsToDuskPlus()) return new net.minecraft.client.gui.screens.TitleScreen();
        return DuskConfig.get().lobby ? new DuskLobbyScreen() : new DuskTitleScreen();
    }

    private static final boolean DUSK_PLUS = FabricLoader.getInstance().isModLoaded("polyplus");

    /** Whether Dusk+ is loaded, so DuskClient leaves the title screen to it. */
    public static boolean yieldsToDuskPlus() {
        return DUSK_PLUS;
    }

    /** Whether the world backdrop is drawn sharp (no vanilla menu blur). */
    public static boolean crispBackdrop() {
        return !DuskConfig.get().lobbyBlur;
    }

    // ---- state ----------------------------------------------------------------

    private enum Tab { HOME, FRIENDS, STATS }

    /** Something drawn last frame that a click acts on; {@code alt} takes the right button. */
    private record Hit(int x, int y, int w, int h, Runnable run, @Nullable Runnable alt) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }

    private record Cell(Icons icon, String tip, int priority, Runnable run) {}

    private static final String[] MUSIC = {"scene", "menu", "creative", "game", "nether", "end", "underwater", "off"};
    private static final String[] MUSIC_NAMES = {"Fits the last place", "Menu", "Creative", "Overworld", "Nether", "The End", "Underwater", "Off"};
    private static final String[] BACKDROPS = {"world", "panorama", "scene"};
    private static final String[] BACKDROP_NAMES = {"World", "Panorama", "Scene"};
    private static final String[] WIDGETS = {"clock", "friends", "quests", "session"};
    private static final String[] WIDGET_NAMES = {"Clock", "Friends online", "Quests", "Play time"};
    private static final RemoteImages HEADS = new RemoteImages(0);
    private static final long FRIENDS_EVERY_MS = 15_000, WORLDS_EVERY_MS = 60_000;

    private static Tab tab = Tab.HOME;

    private final List<Hit> hits = new ArrayList<>();
    private final AccountMenu menu = new AccountMenu(this, this::init);
    private float v = 1;
    private int top, ib, ig, edge, topH, bh, gap;
    /** the account pill's box last frame; w 0 when hidden */
    private int accX, accY, accW;
    private boolean customizing;
    /** the customizer's box last frame */
    private int cuX, cuY, cuW, cuH;
    private final float[] knobs = new float[8];
    private String lastMusic = DuskConfig.get().lobbyMusic;

    // scrolling pages
    private double scroll;
    private int scrollMax;

    // Friends tab
    @Nullable private static List<Social.Friend> friends;
    @Nullable private static Social.Requests requests;
    private static long friendsAt;
    @Nullable private static String friendsError;
    private static volatile boolean friendsLoading;
    @Nullable private String note;
    private boolean noteBad;
    private String adding = "";
    private final TextFieldWidget add = new TextFieldWidget(() -> adding, s -> adding = s, true, 16)
            .themed().placeholder("Add a friend by name");

    // Stats tab: totals across every world's own statistics file
    private record Worlds(int count, long ticks, long deaths, long kills, long cm, long jumps, long mined) {}
    @Nullable private static volatile Worlds worlds;
    private static long worldsAt;
    private static volatile boolean worldsLoading;

    public DuskLobbyScreen() {
        super(Component.literal("Dusk"));
        java.util.Arrays.fill(knobs, -1f);
    }

    // ---- lifecycle --------------------------------------------------------------

    @Override
    protected void init() {
        this.clearWidgets();
        Theme.sync();
        v = Math.max(8f / 11.5f, Math.min(this.width / 1440f, this.height / 900f));
        ib = Math.max(18, px(32));
        ig = Math.max(3, px(8));
        top = Math.max(6, px(18));
        edge = Math.max(8, px(40));
        topH = top * 2 + ib;
        bh = Math.max(20, px(40));
        gap = Math.max(4, px(8));
        add.setFocused(false);
        scroll = 0;
        refreshBackdrop();
        if (tab == Tab.HOME) placeModel();
        if (tab == Tab.FRIENDS) loadFriends(false);
        if (tab == Tab.STATS) loadWorlds(false);
    }

    @Override
    public void tick() {
        super.tick();
        refreshBackdrop();
        DuskConfig cfg = DuskConfig.get();
        if (this.minecraft != null) {
            if ("off".equals(cfg.lobbyMusic)) this.minecraft.getMusicManager().stopPlaying();
            else if (!cfg.lobbyMusic.equals(lastMusic)) this.minecraft.getMusicManager().stopPlaying();
        }
        lastMusic = cfg.lobbyMusic;
        if (tab == Tab.FRIENDS && System.currentTimeMillis() - friendsAt > FRIENDS_EVERY_MS) loadFriends(false);
    }

    @Override
    public void removed() {
        super.removed();
        LobbyCompat.showing = false;
    }

    private void refreshBackdrop() {
        boolean world = "world".equals(DuskConfig.get().lobbyBackdrop) && LobbyCompat.backdropSupported();
        LobbyCompat.showing = world && this.minecraft != null && LobbyCompat.refresh(this.minecraft, LobbyState.dir());
    }

    private void select(Tab t) {
        customizing = false;
        menu.close();
        if (tab == t) return;
        tab = t;
        init();
    }

    /** The music the lobby asks for; vanilla's music manager reads this every tick (1.21.4+). */
    public @Nullable Music getBackgroundMusic() {
        String m = DuskConfig.get().lobbyMusic;
        if ("off".equals(m)) return null;
        if ("scene".equals(m)) {
            if (!LobbyState.hasLastPlace()) return music("menu");
            String scene = LobbyState.data().scene;
            return music("overworld".equals(scene) ? "game" : scene);
        }
        return music(m);
    }

    private static Music music(String which) {
        return switch (which) {
            case "creative" -> new Music(SoundEvents.MUSIC_CREATIVE, 20, 600, true);
            case "game" -> new Music(SoundEvents.MUSIC_GAME, 20, 600, true);
            case "nether" -> new Music(SoundEvents.MUSIC_BIOME_NETHER_WASTES, 20, 600, true);
            case "end" -> new Music(SoundEvents.MUSIC_END, 20, 600, true);
            case "underwater" -> new Music(SoundEvents.MUSIC_UNDER_WATER, 20, 600, true);
            default -> new Music(SoundEvents.MUSIC_MENU, 20, 600, true);
        };
    }

    // ---- backdrop ---------------------------------------------------------------

    @Override
    protected boolean vanillaBackground() {
        return !"scene".equals(DuskConfig.get().lobbyBackdrop);
    }

    @Override
    protected void drawBackgroundOverlay(Canvas c) {
        DuskConfig cfg = DuskConfig.get();
        if ("scene".equals(cfg.lobbyBackdrop)) TitleScene.draw(c, this.width, this.height);
        int dim = Math.max(0, Math.min(80, cfg.lobbyDim)) * 255 / 100;
        if (dim > 0) c.fill(0, 0, this.width, this.height, dim << 24);
        // a shade under the top bar, the left column and the bottom edge, so text reads on any world
        c.fillGradient(0, 0, this.width, topH + top, 0x66000000, 0x00000000);
        c.fillGradient(0, this.height - this.height / 3, this.width, this.height, 0x00000000, 0x73000000);
        if (tab != Tab.HOME) c.fill(0, 0, this.width, this.height, 0x40000000);
    }

    // ---- drawing ----------------------------------------------------------------

    @Override
    protected void drawOverlay(Canvas c, int mouseX, int mouseY, float delta) {
        hits.clear();
        boolean blocked = menu.isOpen() || customizing && inside(mouseX, mouseY, cuX, cuY, cuW, cuH);
        int mx = blocked ? -1 : mouseX, my = blocked ? -1 : mouseY;
        String tip = topBar(c, mx, my);
        switch (tab) {
            case HOME -> home(c, mx, my);
            case FRIENDS -> friendsPage(c, mx, my);
            case STATS -> statsPage(c, mx, my);
        }
        panelHits = hits.size();
        if (customizing) customizer(c, mouseX, mouseY);
        else { cuW = 0; cuH = 0; }
        if (tip != null && !menu.isOpen()) tipAt(c, tip, mouseX, mouseY);
        if (accW > 0) menu.draw(c, accX + accW, accY + ib + 4, mouseX, mouseY);
    }

    // ---- top bar ----------------------------------------------------------------

    /** The wordmark, the tabs, the shortcut cells and the account pill; returns the hovered cell's tip. */
    private @Nullable String topBar(Canvas c, int mx, int my) {
        int unit = 1;
        while (Theme.wordmarkHeight(unit + 1) <= ib * 0.62f) unit++;
        int markW = Theme.wordmarkWidth(unit);
        Theme.wordmark(c, edge, top + (ib - Theme.wordmarkHeight(unit)) / 2, unit);
        int markR = edge + markW;

        // the account pill at the far right, the cells to its left
        int right = this.width - edge;
        accW = 0;
        if (DuskConfig.get().showAccountTile && this.minecraft != null) {
            accW = AccountMenu.pillWidth(this.minecraft, this.minecraft.getUser().getName(), ib, Math.max(4, px(10)));
            accX = right - accW;
            accY = top;
            right = accX - ig;
        }

        // the tabs: Home, Friends and Stats switch the page; Quests and Wardrobe open their screens
        String[] labels = {"Home", "Friends", "Stats", "Quests", "Wardrobe"};
        int pad = Math.max(8, px(18)), inset = 2;
        int[] tw = new int[labels.length];
        int tabsW = 2 * inset;
        for (int i = 0; i < labels.length; i++) {
            int n = i == 1 ? SocialNotifier.badge() : i == 3 ? SocialNotifier.ready() : 0;
            tw[i] = Math.round(Px.sansWidth(c, labels[i], Px.Size.S16, true)) + 2 * pad + (n > 0 ? badgeW(c, n) + 4 : 0);
            tabsW += tw[i];
        }
        int tabsX = Math.max(markR + 2 * ig, this.width / 2 - tabsW / 2);

        List<Cell> cells = cells();
        while (cells.size() > 2 && cellsLeft(right, cells.size()) < tabsX + tabsW + 2 * ig) {
            Cell low = cells.stream().max(Comparator.comparingInt(Cell::priority)).orElseThrow();
            cells.remove(low);
        }
        // past that, slide the tabs left to make room
        int cl = cellsLeft(right, cells.size());
        if (tabsX + tabsW + 2 * ig > cl) tabsX = Math.max(markR + ig, cl - 2 * ig - tabsW);

        Glass.cell(c, tabsX, top, tabsW, ib, false);
        int tx = tabsX + inset;
        Tab[] pages = {Tab.HOME, Tab.FRIENDS, Tab.STATS};
        for (int i = 0; i < labels.length; i++) {
            boolean sel = i < 3 && tab == pages[i];
            boolean hover = inside(mx, my, tx, top + inset, tw[i], ib - 2 * inset);
            if (sel) Round.fill(c, tx, top + inset, tw[i], ib - 2 * inset, 64, Glass.PANE_SEL, Theme.LINE_3);
            else if (hover) Round.fill(c, tx, top + inset, tw[i], ib - 2 * inset, 64, Theme.HOVER);
            int n = i == 1 ? SocialNotifier.badge() : i == 3 ? SocialNotifier.ready() : 0;
            int bw = n > 0 ? badgeW(c, n) + 4 : 0;
            Px.sans(c, labels[i], tx, top, tw[i] - bw, ib, Px.Size.S16, sel || hover ? Theme.TEXT : Theme.TEXT_MUTED, true, false);
            if (n > 0) badge(c, tx + tw[i] - pad / 2 - bw + 4 - pad / 2, top + (ib - 10) / 2, n);
            final int k = i;
            hits.add(new Hit(tx, top, tw[i], ib, () -> {
                switch (k) {
                    case 0 -> select(Tab.HOME);
                    case 1 -> select(Tab.FRIENDS);
                    case 2 -> select(Tab.STATS);
                    case 3 -> QuestsScreen.show(this);
                    default -> open(new WardrobeScreen(this));
                }
            }, null));
            tx += tw[i];
        }

        String tip = null;
        int iconScale = Math.max(1, Math.round(ib * 0.47f / 7));
        int x = cl;
        for (Cell cell : cells) {
            boolean hover = inside(mx, my, x, top, ib, ib);
            boolean lit = hover || cell.icon == Icons.PALETTE && customizing;
            Glass.cell(c, x, top, ib, ib, lit);
            cell.icon.drawCentered(c, x + ib / 2f, top + ib / 2f, Glass.glyph(lit), iconScale);
            if (hover) tip = cell.tip;
            Hit hit = new Hit(x, top, ib, ib, cell.run, null);
            if (cell.icon == Icons.PALETTE) paletteHit = hit;
            hits.add(hit);
            x += ib + ig;
        }

        if (accW > 0) {
            boolean hover = inside(mx, my, accX, accY, accW, ib);
            AccountMenu.drawPill(c, accX, accY, accW, ib, hover || menu.isOpen());
            hits.add(new Hit(accX, accY, accW, ib, menu::toggle, null));
            if (hover) tip = "Accounts";
        }
        return tip;
    }

    private int cellsLeft(int right, int n) {
        return right - n * ib - Math.max(0, n - 1) * ig;
    }

    /** The shortcut cells left to right; the highest {@code priority} goes first when the bar is short of room. */
    private List<Cell> cells() {
        List<Cell> out = new ArrayList<>();
        out.add(new Cell(Icons.PALETTE, "Customize the lobby", 0, () -> {
            customizing = !customizing;
            menu.close();
        }));
        out.add(new Cell(Icons.GRID, "Dusk Menu", 1, () -> open(new DuskSettingsScreen(this))));
        out.add(new Cell(Icons.PACK, "Resource Packs", 2, () -> open(new PackBrowserScreen(this, PackBrowserScreen.RESOURCE_PACKS))));
        if (FabricLoader.getInstance().isModLoaded("iris")) {
            out.add(new Cell(Icons.SHADER, "Shaders", 3, () -> open(new PackBrowserScreen(this, PackBrowserScreen.SHADERS))));
        }
        out.add(new Cell(Icons.MEDIA, "Media", 4, () -> open(new MediaScreen(this, MediaScreen.SCREENSHOTS))));
        out.add(new Cell(Icons.REALMS, "Realms", 5, () -> open(new RealmsMainScreen(this))));
        out.add(new Cell(Icons.GLOBE, "Language", 6, () -> {
            if (this.minecraft != null) open(new LanguageSelectScreen(this, this.minecraft.options, this.minecraft.getLanguageManager()));
        }));
        out.add(new Cell(Icons.ACCESS, "Accessibility", 7, () -> {
            if (this.minecraft != null) open(new AccessibilityOptionsScreen(this, this.minecraft.options));
        }));
        return out;
    }

    // ---- Home ---------------------------------------------------------------------

    private int colW() {
        return Math.min(this.width - 2 * edge, px(320));
    }

    private int cardW() {
        return px(260);
    }

    /** Whether the cards fit beside the column with room for the model between. */
    private boolean cardsFit() {
        return this.width - 2 * edge - colW() - cardW() >= Math.max(80, px(220));
    }

    /** The player's model, turned by dragging it, in the middle of the page. */
    private void placeModel() {
        if (this.minecraft == null) return;
        int left = edge + colW() + gap * 2;
        int right = cardsFit() ? this.width - edge - cardW() - gap * 2 : this.width - edge;
        int room = right - left;
        int mh = Math.min(px(420), this.height - topH - edge - px(40));
        int mw = Math.min(room, mh / 2 + 10);
        if (mw < 50 || mh < 90) return;
        mh = Math.min(mh, mw * 2 + 20);
        var model = SkinCompat.widget(this.minecraft, mw, mh, () -> null);
        model.setX(left + room / 2 - mw / 2);
        model.setY(topH + (this.height - topH - edge - mh) / 2);
        this.addRenderableWidget(model);
    }

    private void home(Canvas c, int mx, int my) {
        LobbyState.Data d = LobbyState.data();
        String name = this.minecraft != null ? this.minecraft.getUser().getName() : "";
        int cw = colW(), x = edge;
        boolean last = LobbyState.hasLastPlace();
        int lineH = Math.max(12, px(22)), nameH = Math.max(20, px(36));
        int blockH = lineH + nameH + (last ? lineH : 0) + px(22) + 4 * bh + 3 * gap;
        int y = Math.max(topH + gap, topH + (this.height - topH - edge - blockH) / 2);

        text(c, "Welcome back,", x, y, cw, lineH, Px.Size.S16, Theme.TEXT_MUTED, false);
        y += lineH;
        text(c, name, x, y, cw, nameH, Px.Size.S20, Theme.TEXT, true);
        y += nameH;
        if (last) {
            String when = d.lastPlayed > 0 ? " · " + SocialScreen.ago(d.lastPlayed / 1000) : "";
            String where = ("server".equals(d.kind) ? "Last on " : "Last in ") + d.name + when;
            text(c, where, x, y, cw, lineH, Px.Size.S16, Theme.TEXT_FAINT, false);
            y += lineH;
        }
        y += px(22);

        if (last) {
            String label = ("server".equals(d.kind) ? "Join " : "Play ") + d.name;
            bar(c, x, y, cw, bh, label, true, mx, my, this::resume);
            y += bh + gap;
            bar(c, x, y, cw, bh, "Singleplayer", false, mx, my, this::openWorlds);
        } else {
            bar(c, x, y, cw, bh, "Singleplayer", true, mx, my, this::openWorlds);
        }
        y += bh + gap;
        bar(c, x, y, cw, bh, "Multiplayer", false, mx, my, () -> open(new JoinMultiplayerScreen(this)));
        y += bh + gap;
        int half = (cw - gap) / 2;
        bar(c, x, y, half, bh, "Options", false, mx, my, () -> {
            if (this.minecraft != null) open(Compat.optionsScreen(this, this.minecraft));
        });
        bar(c, x + half + gap, y, cw - half - gap, bh, "Quit", false, mx, my, () -> {
            if (this.minecraft != null) this.minecraft.stop();
        });

        if (cardsFit()) cards(c, mx, my);
        c.text(version(), edge, this.height - Math.max(6, px(20)) - 8, 0x8CFFFFFF, false);
    }

    private void resume() {
        if (this.minecraft == null) return;
        LobbyState.Data d = LobbyState.data();
        Minecraft mc = this.minecraft;
        if ("world".equals(d.kind)) {
            try {
                if (mc.getLevelSource().levelExists(d.id)) {
                    mc.createWorldOpenFlows().openWorld(d.id, () -> Compat.setScreen(mc, this));
                    return;
                }
            } catch (Throwable ignored) {
                // fall through to the world list
            }
            openWorlds();
        } else if ("server".equals(d.kind)) {
            ConnectScreen.startConnecting(new JoinMultiplayerScreen(this), mc, ServerAddress.parseString(d.id),
                    new ServerData(d.name, d.id, ServerData.Type.OTHER), false, null);
        }
    }

    private void openWorlds() {
        open(new SelectWorldScreen(this));
    }

    // ---- Home cards -------------------------------------------------------------------

    private void cards(Canvas c, int mx, int my) {
        int w = cardW(), x = this.width - edge - w;
        int y = topH + gap;
        int p = Math.max(6, px(14)), row = Math.max(14, px(24));
        for (String id : DuskConfig.get().lobbyWidgets) {
            int h = switch (id) {
                case "clock" -> 2 * p + Math.max(20, px(36)) + row;
                case "friends" -> 2 * p + row + Math.max(1, Math.min(4, online().size())) * row;
                case "quests" -> 2 * p + 2 * row;
                case "session" -> 2 * p + 4 * row;
                default -> 0;
            };
            if (h == 0) continue;
            if (y + h > this.height - edge) break;
            boolean clickable = "friends".equals(id) || "quests".equals(id) || "session".equals(id);
            boolean hover = clickable && inside(mx, my, x, y, w, h);
            Glass.pane(c, x, y, w, h, Px.radius(h, 16), hover, 0);
            int ix = x + p, iw = w - 2 * p, iy = y + p;
            switch (id) {
                case "clock" -> {
                    LocalTime now = LocalTime.now();
                    text(c, now.format(DateTimeFormatter.ofPattern("HH:mm")), ix, iy, iw, Math.max(20, px(36)), Px.Size.S20, Theme.TEXT, true);
                    LocalDate today = LocalDate.now();
                    String date = today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()) + ", "
                            + today.getDayOfMonth() + " " + today.getMonth().getDisplayName(TextStyle.FULL, Locale.getDefault());
                    text(c, date, ix, iy + Math.max(20, px(36)), iw, row, Px.Size.S16, Theme.TEXT_MUTED, false);
                }
                case "friends" -> {
                    List<Social.Friend> on = online();
                    header(c, "Friends", on.isEmpty() ? "" : on.size() + " online", ix, iy, iw, row);
                    int ry = iy + row;
                    if (!DuskAccount.canSignIn()) {
                        text(c, "Start the game from the launcher to see friends", ix, ry, iw, row, Px.Size.S16, Theme.TEXT_FAINT, false);
                    } else if (on.isEmpty()) {
                        text(c, "No one's online right now", ix, ry, iw, row, Px.Size.S16, Theme.TEXT_FAINT, false);
                    } else {
                        for (Social.Friend f : on.subList(0, Math.min(4, on.size()))) {
                            friendLine(c, f, ix, ry, iw, row);
                            ry += row;
                        }
                    }
                    hits.add(new Hit(x, y, w, h, () -> select(Tab.FRIENDS), null));
                }
                case "quests" -> {
                    int ready = SocialNotifier.ready();
                    header(c, "Quests", "", ix, iy, iw, row);
                    String body = ready > 0 ? ready + (ready == 1 ? " reward" : " rewards") + " ready to claim" : "Daily and weekly quests";
                    text(c, body, ix, iy + row, iw, row, Px.Size.S16, ready > 0 ? Theme.ACCENT : Theme.TEXT_MUTED, ready > 0);
                    hits.add(new Hit(x, y, w, h, () -> QuestsScreen.show(this), null));
                }
                case "session" -> {
                    header(c, "Play time", "", ix, iy, iw, row);
                    LobbyState.Data d = LobbyState.data();
                    pair(c, "Today", duration(LobbyState.playedOn(LocalDate.now())), ix, iy + row, iw, row);
                    pair(c, "This week", duration(days(7)), ix, iy + 2 * row, iw, row);
                    pair(c, "All time", duration(d.totalMs), ix, iy + 3 * row, iw, row);
                    hits.add(new Hit(x, y, w, h, () -> select(Tab.STATS), null));
                }
                default -> {}
            }
            y += h + gap;
        }
    }

    private static List<Social.Friend> online() {
        List<Social.Friend> out = new ArrayList<>();
        for (Social.Friend f : SocialNotifier.knownFriends()) if (f.online()) out.add(f);
        out.sort(Comparator.comparing(f -> f.username().toLowerCase(Locale.ROOT)));
        return out;
    }

    private void friendLine(Canvas c, Social.Friend f, int x, int y, int w, int h) {
        int face = Math.max(8, h - 8);
        Heads.draw(c, HEADS, f.uuid(), x, y + (h - face) / 2, face);
        if (f.online()) Round.dot(c, x + face - 3, y + (h - face) / 2 + face - 3, 5, Theme.OK);
        int tx = x + face + 6;
        int nw = Math.min(w - face - 6, Math.round(Px.sansWidth(c, f.username(), Px.Size.S16, true)) + 2);
        text(c, f.username(), tx, y, nw, h, Px.Size.S16, Theme.TEXT, true);
        text(c, SocialScreen.status(f), tx + nw + 6, y, w - face - 6 - nw - 6, h, Px.Size.S14, Theme.TEXT_FAINT, false);
    }

    // ---- Stats ------------------------------------------------------------------------

    private void statsPage(Canvas c, int mx, int my) {
        int w = Math.min(this.width - 2 * edge, px(980)), x = (this.width - w) / 2;
        int y0 = topH + gap, h = this.height - edge - y0;
        Glass.sheet(c, x, y0, w, h, Px.radius(h, 22));
        int p = Math.max(8, px(24)), row = Math.max(14, px(24));
        int ix = x + p, iw = w - 2 * p, vy0 = y0 + p / 2, vy1 = y0 + h - p / 2;
        c.scissor(x, vy0, x + w, vy1);
        int y = y0 + p - (int) scroll;
        LobbyState.Data d = LobbyState.data();

        header(c, "Your play", "", ix, y, iw, row);
        y += row + gap;
        String[][] tiles = {
                {"Today", duration(LobbyState.playedOn(LocalDate.now()))},
                {"This week", duration(days(7))},
                {"All time", duration(d.totalMs)},
                {"Longest session", duration(d.longestSession)},
                {"Sessions", String.valueOf(d.sessions)},
        };
        int cols = iw >= px(700) ? 5 : iw >= px(420) ? 3 : 2;
        int tw = (iw - (cols - 1) * gap) / cols, th = 2 * Math.max(6, px(12)) + row + Math.max(20, px(34));
        for (int i = 0; i < tiles.length; i++) {
            int tx = ix + (i % cols) * (tw + gap), ty = y + (i / cols) * (th + gap);
            tile(c, tx, ty, tw, th, tiles[i][0], tiles[i][1], row);
        }
        y += ((tiles.length + cols - 1) / cols) * (th + gap) + gap;

        // the last 14 days
        header(c, "Last 14 days", duration(days(14)), ix, y, iw, row);
        y += row + gap;
        int chartH = Math.max(60, px(150));
        y = chart(c, ix, y, iw, chartH, mx, my) + 2 * gap;

        // top places and the worlds' own statistics, side by side when there's room
        boolean two = iw >= px(560);
        int colW = two ? (iw - 2 * gap) / 2 : iw;
        int ly = places(c, ix, y, colW, row, d);
        int ry = two ? worldStats(c, ix + colW + 2 * gap, y, colW, row) : worldStats(c, ix, ly + 2 * gap, colW, row);
        int bottom = Math.max(ly, ry) + p;
        c.unscissor();
        scrollMax = Math.max(0, bottom + (int) scroll - vy1);
        scroll = Math.max(0, Math.min(scroll, scrollMax));
        scrollbar(c, x + w - 4, vy0, vy1 - vy0);
    }

    private void tile(Canvas c, int x, int y, int w, int h, String label, String value, int row) {
        Glass.pane(c, x, y, w, h, Px.radius(h, 14), false, 0);
        int p = Math.max(6, px(12));
        text(c, label, x + p, y + p, w - 2 * p, row, Px.Size.S14, Theme.TEXT_MUTED, false);
        text(c, value, x + p, y + p + row, w - 2 * p, Math.max(20, px(34)), Px.Size.S20, Theme.TEXT, true);
    }

    /** Fourteen bars, today on the right; returns the bottom. */
    private int chart(Canvas c, int x, int y, int w, int h, int mx, int my) {
        Glass.pane(c, x, y, w, h, Px.radius(h, 14), false, 0);
        int p = Math.max(6, px(14)), labelH = Math.max(10, px(18));
        int bx = x + p, bw = w - 2 * p, by = y + p, bhMax = h - 2 * p - labelH;
        long[] ms = new long[14];
        long max = 1;
        LocalDate today = LocalDate.now();
        for (int i = 0; i < 14; i++) {
            ms[i] = LobbyState.playedOn(today.minusDays(13 - i));
            max = Math.max(max, ms[i]);
        }
        int slot = bw / 14, barW = Math.max(3, slot * 3 / 5);
        String tip = null;
        int tipX = 0, tipY = 0;
        for (int i = 0; i < 14; i++) {
            int sx = bx + i * slot + (slot - barW) / 2;
            int hgt = ms[i] == 0 ? 0 : Math.max(2, (int) (bhMax * ms[i] / max));
            Round.fill(c, sx, by, barW, bhMax, 64, 0x0FFFFFFF);
            boolean hover = inside(mx, my, bx + i * slot, by, slot, bhMax + labelH);
            if (hgt > 0) Round.fill(c, sx, by + bhMax - hgt, barW, hgt, 64, i == 13 || hover ? Theme.ACCENT : 0xB3FFFFFF);
            LocalDate day = today.minusDays(13 - i);
            String dl = i == 13 ? "Today" : day.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()).substring(0, 1);
            if (slot >= 22 || i == 13 || i % 2 == 1) {
                Px.sans(c, i == 13 && slot < 30 ? "•" : dl, bx + i * slot - 6, by + bhMax, slot + 12, labelH, Px.Size.S11,
                        i == 13 ? Theme.TEXT : Theme.TEXT_FAINT, false, false);
            }
            if (hover) {
                tip = day.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + day.getDayOfMonth() + ": " + duration(ms[i]);
                tipX = sx + barW / 2;
                tipY = by + bhMax - hgt - 4;
            }
        }
        if (tip != null) {
            int tw = c.textWidth(tip) + 12, th = 17;
            int tx = Math.max(x, Math.min(x + w - tw, tipX - tw / 2)), ty = Math.max(y, tipY - th);
            Vanilla.popBox(c, tx, ty, tw, th);
            c.text(tip, tx + 6, ty + (th - 7) / 2, Theme.TEXT, false);
        }
        return y + h;
    }

    /** The places you've played most, longest first; returns the bottom. */
    private int places(Canvas c, int x, int y, int w, int row, LobbyState.Data d) {
        header(c, "Most played", "", x, y, w, row);
        y += row + gap;
        List<Map.Entry<String, Long>> top = d.places.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(6).toList();
        int p = Math.max(6, px(12)), rh = Math.max(18, px(30));
        int h = 2 * p + Math.max(1, top.size()) * rh;
        Glass.pane(c, x, y, w, h, Px.radius(h, 14), false, 0);
        if (top.isEmpty()) {
            text(c, "Play a world or server and it shows here", x + p, y + p, w - 2 * p, rh, Px.Size.S16, Theme.TEXT_FAINT, false);
            return y + h;
        }
        long most = Math.max(1, top.get(0).getValue());
        int ry = y + p;
        for (Map.Entry<String, Long> e : top) {
            String key = e.getKey();
            String label = d.placeNames.getOrDefault(key, key.substring(key.indexOf(':') + 1));
            Icons icon = key.startsWith("server:") ? Icons.GLOBE : Icons.PERSON;
            icon.drawCentered(c, x + p + 5, ry + rh / 2f - 3, Theme.TEXT_MUTED, 1);
            int lx = x + p + 16, lw = w - 2 * p - 16;
            String value = duration(e.getValue());
            int vw = Math.round(Px.sansWidth(c, value, Px.Size.S14, false)) + 4;
            text(c, label, lx, ry, lw - vw - 6, rh - 6, Px.Size.S16, Theme.TEXT, false);
            text(c, value, lx + lw - vw, ry, vw, rh - 6, Px.Size.S14, Theme.TEXT_MUTED, false);
            int barW = Math.max(2, (int) ((long) lw * e.getValue() / most));
            Round.fill(c, lx, ry + rh - 7, lw, 3, 64, 0x14FFFFFF);
            Round.fill(c, lx, ry + rh - 7, barW, 3, 64, Theme.ACCENT);
            ry += rh;
        }
        return y + h;
    }

    /** The numbers vanilla keeps in each world, added up; returns the bottom. */
    private int worldStats(Canvas c, int x, int y, int w, int row) {
        Worlds ws = worlds;
        header(c, "Across your worlds", ws == null ? "" : ws.count + (ws.count == 1 ? " world" : " worlds"), x, y, w, row);
        y += row + gap;
        int p = Math.max(6, px(12)), rh = Math.max(16, px(28));
        String[][] rows = ws == null ? new String[0][] : new String[][]{
                {"Time in worlds", duration(ws.ticks * 50)},
                {"Blocks mined", number(ws.mined)},
                {"Mobs killed", number(ws.kills)},
                {"Distance travelled", distance(ws.cm)},
                {"Jumps", number(ws.jumps)},
                {"Deaths", number(ws.deaths)},
        };
        int h = 2 * p + Math.max(1, rows.length) * rh;
        Glass.pane(c, x, y, w, h, Px.radius(h, 14), false, 0);
        if (ws == null) {
            text(c, worldsLoading ? "Reading your worlds…" : "No singleplayer worlds yet", x + p, y + p, w - 2 * p, rh, Px.Size.S16, Theme.TEXT_FAINT, false);
            return y + h;
        }
        int ry = y + p;
        for (String[] r : rows) {
            pair(c, r[0], r[1], x + p, ry, w - 2 * p, rh);
            ry += rh;
        }
        return y + h;
    }

    private void loadWorlds(boolean force) {
        if (worldsLoading || this.minecraft == null) return;
        if (!force && worlds != null && System.currentTimeMillis() - worldsAt < WORLDS_EVERY_MS) return;
        worldsLoading = true;
        Path saves = this.minecraft.gameDirectory.toPath().resolve("saves");
        String uuid = this.minecraft.getUser().getProfileId().toString();
        Thread t = new Thread(() -> {
            try {
                worlds = readWorlds(saves, uuid);
                worldsAt = System.currentTimeMillis();
            } finally {
                worldsLoading = false;
            }
        }, "duskclient-lobby-worlds");
        t.setDaemon(true);
        t.start();
    }

    private static @Nullable Worlds readWorlds(Path saves, String uuid) {
        if (!Files.isDirectory(saves)) return null;
        int count = 0;
        long ticks = 0, deaths = 0, kills = 0, cm = 0, jumps = 0, mined = 0;
        try (Stream<Path> dirs = Files.list(saves)) {
            for (Path world : dirs.filter(Files::isDirectory).toList()) {
                if (!Files.isRegularFile(world.resolve("level.dat"))) continue;
                count++;
                Path file = world.resolve("stats").resolve(uuid + ".json");
                if (!Files.isRegularFile(file)) continue;
                try {
                    JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                    JsonObject stats = root.has("stats") ? root.getAsJsonObject("stats") : root;
                    JsonObject custom = stats.has("minecraft:custom") ? stats.getAsJsonObject("minecraft:custom") : new JsonObject();
                    ticks += num(custom, "minecraft:play_time");
                    deaths += num(custom, "minecraft:deaths");
                    kills += num(custom, "minecraft:mob_kills");
                    jumps += num(custom, "minecraft:jump");
                    for (String k : List.of("walk_one_cm", "sprint_one_cm", "crouch_one_cm", "swim_one_cm", "fly_one_cm",
                            "boat_one_cm", "horse_one_cm", "minecart_one_cm", "aviate_one_cm", "walk_on_water_one_cm",
                            "walk_under_water_one_cm", "climb_one_cm", "fall_one_cm", "pig_one_cm", "strider_one_cm")) {
                        cm += num(custom, "minecraft:" + k);
                    }
                    if (stats.has("minecraft:mined")) {
                        for (Map.Entry<String, JsonElement> e : stats.getAsJsonObject("minecraft:mined").entrySet()) {
                            mined += e.getValue().getAsLong();
                        }
                    }
                } catch (Exception ignored) {
                    // a world from another version, or a half-written file: skip it
                }
            }
        } catch (IOException e) {
            return null;
        }
        return count == 0 ? null : new Worlds(count, ticks, deaths, kills, cm, jumps, mined);
    }

    private static long num(JsonObject o, String key) {
        try {
            return o.has(key) ? o.get(key).getAsLong() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    // ---- Friends ----------------------------------------------------------------------

    private void loadFriends(boolean force) {
        if (friendsLoading || !DuskAccount.canSignIn()) return;
        if (!force && friends != null && System.currentTimeMillis() - friendsAt < FRIENDS_EVERY_MS) return;
        friendsLoading = true;
        friendsAt = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        Thread t = new Thread(() -> {
            List<Social.Friend> f = null;
            Social.Requests r = null;
            String err = null;
            try {
                f = Social.friends();
                r = Social.requests();
            } catch (IOException e) {
                err = e.getMessage() == null ? "Couldn't reach Dusk" : e.getMessage();
            }
            List<Social.Friend> ff = f;
            Social.Requests rr = r;
            String ee = err;
            mc.execute(() -> {
                friendsLoading = false;
                friendsAt = System.currentTimeMillis();
                if (ee != null) {
                    friendsError = ee;
                    return;
                }
                friendsError = null;
                friends = ff;
                requests = rr;
                SocialNotifier.seen(ff, rr.incoming().size());
            });
        }, "duskclient-lobby-friends");
        t.setDaemon(true);
        t.start();
    }

    /** Runs a friends call off the thread, then notes how it went and reloads. */
    private void act(String done, IoJob job) {
        Minecraft mc = Minecraft.getInstance();
        Thread t = new Thread(() -> {
            String err = null;
            try {
                job.run();
            } catch (IOException e) {
                err = e.getMessage() == null ? "Couldn't reach Dusk" : e.getMessage();
            }
            String e = err;
            mc.execute(() -> {
                note = e == null ? done : e;
                noteBad = e != null;
                loadFriends(true);
            });
        }, "duskclient-lobby-social");
        t.setDaemon(true);
        t.start();
    }

    private interface IoJob {
        void run() throws IOException;
    }

    private void sendRequest() {
        String name = adding.trim();
        if (name.isEmpty()) return;
        adding = "";
        add.setText("");
        add.setFocused(false);
        act("Request sent to " + name, () -> Social.sendRequest(name));
    }

    private void friendsPage(Canvas c, int mx, int my) {
        int w = Math.min(this.width - 2 * edge, px(820)), x = (this.width - w) / 2;
        int y0 = topH + gap, h = this.height - edge - y0;
        Glass.sheet(c, x, y0, w, h, Px.radius(h, 22));
        int p = Math.max(8, px(24)), row = Math.max(14, px(24));
        int ix = x + p, iw = w - 2 * p;
        if (!DuskAccount.canSignIn()) {
            text(c, "Friends need a Dusk sign-in", ix, y0 + p, iw, row, Px.Size.S20, Theme.TEXT, true);
            text(c, "Start the game from the Dusk launcher with your account to add friends and chat.",
                    ix, y0 + p + row + 4, iw, row, Px.Size.S16, Theme.TEXT_MUTED, false);
            return;
        }

        // the header: the add field and Send, then Open chat on the right
        int fh = Math.max(18, px(34)), y = y0 + p;
        int chatW = Math.max(60, Math.round(Px.sansWidth(c, "Open chat", Px.Size.S16, true)) + px(36));
        int sendW = Math.max(50, Math.round(Px.sansWidth(c, "Send", Px.Size.S16, true)) + px(36));
        int fieldW = Math.min(px(300), iw - chatW - sendW - 2 * gap);
        add.setBounds(ix, y, fieldW, fh);
        add.render(c, mx, my);
        bar(c, ix + fieldW + gap, y, sendW, fh, "Send", !adding.isBlank(), mx, my, this::sendRequest);
        bar(c, ix + iw - chatW, y, chatW, fh, "Open chat", false, mx, my, () -> SocialScreen.show(this));
        y += fh + gap;
        String status = note != null ? note : friendsError;
        boolean bad = note != null ? noteBad : friendsError != null;
        if (status != null) text(c, status, ix, y, iw, row, Px.Size.S14, bad ? Theme.BAD : Theme.TEXT_MUTED, false);
        y += row;

        int vy0 = y, vy1 = y0 + h - p / 2;
        c.scissor(x, vy0, x + w, vy1);
        y -= (int) scroll;
        int rh = Math.max(22, px(40));

        List<Social.Friend> list = friends;
        Social.Requests req = requests;
        if (list == null) {
            text(c, friendsLoading ? "Loading friends…" : "", ix, y, iw, row, Px.Size.S16, Theme.TEXT_FAINT, false);
            y += row;
        } else {
            if (req != null && !req.incoming().isEmpty()) {
                header(c, "Requests", String.valueOf(req.incoming().size()), ix, y, iw, row);
                y += row;
                for (Social.Request r : req.incoming()) {
                    y = requestRow(c, r, true, ix, y, iw, rh, mx, my, vy0, vy1);
                }
                y += gap;
            }
            List<Social.Friend> on = new ArrayList<>(), off = new ArrayList<>();
            for (Social.Friend f : list) (f.online() ? on : off).add(f);
            on.sort(Comparator.comparing(f -> f.username().toLowerCase(Locale.ROOT)));
            off.sort(Comparator.comparingLong(Social.Friend::lastSeen).reversed());
            header(c, "Online", String.valueOf(on.size()), ix, y, iw, row);
            y += row;
            if (on.isEmpty()) {
                text(c, list.isEmpty() ? "Add someone by their Minecraft name above" : "No one's online right now",
                        ix, y, iw, row, Px.Size.S16, Theme.TEXT_FAINT, false);
                y += row + gap;
            }
            for (Social.Friend f : on) y = friendRow(c, f, ix, y, iw, rh, mx, my, vy0, vy1);
            if (!off.isEmpty()) {
                y += gap;
                header(c, "Offline", String.valueOf(off.size()), ix, y, iw, row);
                y += row;
                for (Social.Friend f : off) y = friendRow(c, f, ix, y, iw, rh, mx, my, vy0, vy1);
            }
            if (req != null && !req.outgoing().isEmpty()) {
                y += gap;
                header(c, "Sent", String.valueOf(req.outgoing().size()), ix, y, iw, row);
                y += row;
                for (Social.Request r : req.outgoing()) y = requestRow(c, r, false, ix, y, iw, rh, mx, my, vy0, vy1);
            }
        }
        c.unscissor();
        int bottom = y + (int) scroll + p;
        scrollMax = Math.max(0, bottom - vy1);
        scroll = Math.max(0, Math.min(scroll, scrollMax));
        scrollbar(c, x + w - 4, vy0, vy1 - vy0);
    }

    private int friendRow(Canvas c, Social.Friend f, int x, int y, int w, int h, int mx, int my, int vy0, int vy1) {
        boolean visible = y + h > vy0 && y < vy1;
        boolean hover = visible && inside(mx, my, x, y, w, h) && my >= vy0 && my < vy1;
        if (hover) Round.fill(c, x - 4, y, w + 8, h, Px.radius(h, 12), Theme.HOVER);
        int face = Math.max(12, h - 12);
        Heads.draw(c, HEADS, f.uuid(), x + 4, y + (h - face) / 2, face);
        if (f.online()) {
            Round.dot(c, x + 4 + face - 4, y + (h - face) / 2 + face - 4, 7, Theme.BG);
            Round.dot(c, x + 4 + face - 3, y + (h - face) / 2 + face - 3, 5, Theme.OK);
        }
        int bw = Math.max(54, px(96)), bhh = Math.max(16, h - 12);
        int bx = x + w - bw;
        boolean canJoin = f.online() && f.server() != null;
        int textR = bx - gap - (canJoin ? bw + gap : 0);
        int tx = x + 4 + face + 8;
        int half = (h - 2) / 2;
        text(c, f.username(), tx, y + 1, textR - tx, half, Px.Size.S16, Theme.TEXT, true);
        String st = SocialScreen.status(f);
        if (f.unread() > 0) st = f.unread() + " new · " + st;
        text(c, st, tx, y + half, textR - tx, half, Px.Size.S14, f.unread() > 0 ? Theme.ACCENT : Theme.TEXT_FAINT, false);
        if (visible) {
            String uuid = f.uuid();
            clipBar(c, bx, y + (h - bhh) / 2, bw, bhh, "Message", false, mx, my, vy0, vy1, () -> SocialScreen.show(this, uuid));
            if (canJoin) {
                String ip = f.server();
                clipBar(c, bx - gap - bw, y + (h - bhh) / 2, bw, bhh, "Join", true, mx, my, vy0, vy1, () -> join(ip));
            }
        }
        return y + h;
    }

    private int requestRow(Canvas c, Social.Request r, boolean incoming, int x, int y, int w, int h, int mx, int my, int vy0, int vy1) {
        boolean visible = y + h > vy0 && y < vy1;
        int face = Math.max(12, h - 12);
        Heads.draw(c, HEADS, r.uuid(), x + 4, y + (h - face) / 2, face);
        int bw = Math.max(54, px(96)), bhh = Math.max(16, h - 12);
        int bx = x + w - bw;
        int tx = x + 4 + face + 8, textR = bx - gap - (incoming ? bw + gap : 0);
        int half = (h - 2) / 2;
        text(c, r.username(), tx, y + 1, textR - tx, half, Px.Size.S16, Theme.TEXT, true);
        text(c, (incoming ? "Wants to be friends · " : "Waiting · ") + SocialScreen.ago(r.createdAt()), tx, y + half,
                textR - tx, half, Px.Size.S14, Theme.TEXT_FAINT, false);
        if (visible) {
            long id = r.id();
            String name = r.username();
            if (incoming) {
                clipBar(c, bx - gap - bw, y + (h - bhh) / 2, bw, bhh, "Accept", true, mx, my, vy0, vy1,
                        () -> act("You and " + name + " are now friends", () -> Social.accept(id)));
                clipBar(c, bx, y + (h - bhh) / 2, bw, bhh, "Decline", false, mx, my, vy0, vy1,
                        () -> act("Declined " + name, () -> Social.decline(id)));
            } else {
                clipBar(c, bx, y + (h - bhh) / 2, bw, bhh, "Cancel", false, mx, my, vy0, vy1,
                        () -> act("Cancelled the request to " + name, () -> Social.decline(id)));
            }
        }
        return y + h;
    }

    private void join(String ip) {
        if (this.minecraft == null) return;
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(this), this.minecraft, ServerAddress.parseString(ip),
                new ServerData(ip, ip, ServerData.Type.OTHER), false, null);
    }

    // ---- customizer ---------------------------------------------------------------------

    private void customizer(Canvas c, int mx, int my) {
        DuskConfig cfg = DuskConfig.get();
        int w = Math.min(this.width - 2 * edge, px(340));
        int x = this.width - edge - w, y0 = topH;
        int p = Math.max(8, px(18)), row = Math.max(18, px(32)), lab = Math.max(12, px(20));
        int ix = x + p, iw = w - 2 * p;
        int h = p + lab + row + gap + lab + row + gap + lab + row + gap + lab + (2 + WIDGETS.length) * row + gap + row + p;
        h = Math.min(h, this.height - y0 - 4);
        cuX = x;
        cuY = y0;
        cuW = w;
        cuH = h;
        Glass.sheet(c, x, y0, w, h, Px.radius(h, 18));
        int y = y0 + p;

        // backdrop
        text(c, "Backdrop", ix, y, iw, lab, Px.Size.S14, Theme.TEXT_MUTED, true);
        y += lab;
        int segW = iw / BACKDROPS.length;
        Glass.cell(c, ix, y, iw, row, false);
        for (int i = 0; i < BACKDROPS.length; i++) {
            boolean sel = BACKDROPS[i].equals(cfg.lobbyBackdrop);
            boolean off = "world".equals(BACKDROPS[i]) && !LobbyCompat.backdropSupported();
            int sx = ix + i * segW + 2, sw = (i == BACKDROPS.length - 1 ? iw - i * segW : segW) - 4;
            boolean hover = !off && inside(mx, my, sx, y + 2, sw, row - 4);
            if (sel) Round.fill(c, sx, y + 2, sw, row - 4, 64, Glass.PANE_SEL, Theme.LINE_3);
            else if (hover) Round.fill(c, sx, y + 2, sw, row - 4, 64, Theme.HOVER);
            Px.sans(c, BACKDROP_NAMES[i], sx, y, sw, row, Px.Size.S16, off ? 0x66F4F4F5 : sel || hover ? Theme.TEXT : Theme.TEXT_MUTED, true, false);
            String id = BACKDROPS[i];
            if (!off) hits.add(new Hit(sx, y, sw, row, () -> {
                cfg.lobbyBackdrop = id;
                DuskConfig.save();
                refreshBackdrop();
            }, null));
        }
        y += row + gap;
        String hint = switch (cfg.lobbyBackdrop) {
            case "world" -> !LobbyCompat.backdropSupported() ? "Needs Minecraft 1.21.8 or newer"
                    : LobbyCompat.ready() ? "A 360° of the last place you paused in" : "Pause in a world to take one";
            case "scene" -> "The launcher's animated scene";
            default -> "Minecraft's own panorama";
        };
        text(c, hint, ix, y, iw, lab, Px.Size.S14, Theme.TEXT_FAINT, false);
        y += lab;

        // music: click for the next, right-click for the one before
        text(c, "Music", ix, y, iw, lab, Px.Size.S14, Theme.TEXT_MUTED, true);
        y += lab;
        int mi = Math.max(0, java.util.Arrays.asList(MUSIC).indexOf(cfg.lobbyMusic));
        boolean mh = inside(mx, my, ix, y, iw, row);
        Glass.cell(c, ix, y, iw, row, mh);
        Icons.BACK.drawCentered(c, ix + row / 2f, y + row / 2f, Glass.glyph(mh), 1);
        Icons.NEXT.drawCentered(c, ix + iw - row / 2f, y + row / 2f, Glass.glyph(mh), 1);
        Px.sans(c, MUSIC_NAMES[mi], ix + row, y, iw - 2 * row, row, Px.Size.S16, Theme.TEXT, true, false);
        hits.add(new Hit(ix, y, iw / 3, row, () -> setMusic(mi - 1), () -> setMusic(mi - 1)));
        hits.add(new Hit(ix + iw / 3, y, iw - iw / 3, row, () -> setMusic(mi + 1), () -> setMusic(mi - 1)));
        y += row + gap;

        // dim
        text(c, "Darken", ix, y, iw, lab, Px.Size.S14, Theme.TEXT_MUTED, true);
        y += lab;
        Glass.cell(c, ix, y, iw, row, false);
        boolean minus = inside(mx, my, ix, y, row, row), plus = inside(mx, my, ix + iw - row, y, row, row);
        if (minus) Round.fill(c, ix + 2, y + 2, row - 4, row - 4, 64, Theme.HOVER);
        if (plus) Round.fill(c, ix + iw - row + 2, y + 2, row - 4, row - 4, 64, Theme.HOVER);
        Px.sans(c, "–", ix, y, row, row, Px.Size.S20, Glass.glyph(minus), true, false);
        Px.sans(c, "+", ix + iw - row, y, row, row, Px.Size.S20, Glass.glyph(plus), true, false);
        int track = iw - 2 * row - 2 * gap, tx = ix + row + gap;
        int fill = track * Math.max(0, Math.min(80, cfg.lobbyDim)) / 80;
        Round.fill(c, tx, y + row / 2 - 2, track, 4, 64, Theme.TRACK);
        if (fill > 0) Round.fill(c, tx, y + row / 2 - 2, fill, 4, 64, Theme.ACCENT);
        String pct = cfg.lobbyDim + "%";
        int pw = Math.round(Px.sansWidth(c, pct, Px.Size.S14, true)) + 8;
        Px.sans(c, pct, Math.max(tx, Math.min(tx + track - pw, tx + fill - pw / 2)), y - row / 2 + 4, pw, row / 2, Px.Size.S14, Theme.TEXT_MUTED, true, false);
        hits.add(new Hit(ix, y, row, row, () -> setDim(cfg.lobbyDim - 5), null));
        hits.add(new Hit(ix + iw - row, y, row, row, () -> setDim(cfg.lobbyDim + 5), null));
        hits.add(new Hit(tx, y, track, row, () -> {
            double at = (lastClickX - tx) / Math.max(1.0, track);
            setDim((int) Math.round(at * 16) * 5);
        }, null));
        y += row + gap;

        // switches
        text(c, "Lobby", ix, y, iw, lab, Px.Size.S14, Theme.TEXT_MUTED, true);
        y += lab;
        y = toggle(c, 0, "Blur the backdrop", cfg.lobbyBlur, ix, y, iw, row, mx, my, () -> {
            cfg.lobbyBlur = !cfg.lobbyBlur;
            DuskConfig.save();
        });
        y = toggle(c, 1, "Refresh the 360° when you pause", cfg.lobbyCapture, ix, y, iw, row, mx, my, () -> {
            cfg.lobbyCapture = !cfg.lobbyCapture;
            DuskConfig.save();
        });
        for (int i = 0; i < WIDGETS.length; i++) {
            String id = WIDGETS[i];
            boolean on = cfg.lobbyWidgets.contains(id);
            y = toggle(c, 2 + i, WIDGET_NAMES[i] + " card", on, ix, y, iw, row, mx, my, () -> toggleWidget(id));
        }
        y += gap;
        bar(c, ix, y, iw, row, "Use the classic title screen", false, mx, my, () -> {
            cfg.lobby = false;
            DuskConfig.save();
            open(new DuskTitleScreen());
        });
    }

    private int toggle(Canvas c, int k, String label, boolean value, int x, int y, int w, int h, int mx, int my, Runnable flip) {
        boolean hover = inside(mx, my, x, y, w, h);
        if (hover) Round.fill(c, x - 4, y, w + 8, h, Px.radius(h, 10), Theme.HOVER);
        text(c, label, x, y, w - ToggleWidget.SWITCH_W - 8, h, Px.Size.S16, Theme.TEXT, false);
        knobs[k] = ToggleWidget.drawSwitch(c, x + w - ToggleWidget.SWITCH_W, y + (h - ToggleWidget.SWITCH_H) / 2, value, hover, knobs[k]);
        hits.add(new Hit(x, y, w, h, flip, null));
        return y + h;
    }

    /** Turns a card on or off, keeping the cards in their usual order. */
    private static void toggleWidget(String id) {
        DuskConfig cfg = DuskConfig.get();
        List<String> next = new ArrayList<>();
        boolean on = cfg.lobbyWidgets.contains(id);
        for (String w : WIDGETS) if (w.equals(id) ? !on : cfg.lobbyWidgets.contains(w)) next.add(w);
        cfg.lobbyWidgets = next;
        DuskConfig.save();
    }

    private void setMusic(int i) {
        DuskConfig cfg = DuskConfig.get();
        cfg.lobbyMusic = MUSIC[Math.floorMod(i, MUSIC.length)];
        DuskConfig.save();
        if (this.minecraft != null) this.minecraft.getMusicManager().stopPlaying();
    }

    private static void setDim(int d) {
        DuskConfig cfg = DuskConfig.get();
        cfg.lobbyDim = Math.max(0, Math.min(80, d));
        DuskConfig.save();
    }

    // ---- shared pieces -------------------------------------------------------------------

    private void bar(Canvas c, int x, int y, int w, int h, String label, boolean primary, int mx, int my, Runnable run) {
        boolean hover = inside(mx, my, x, y, w, h);
        Glass.bar(c, x, y, w, h, hover, false, primary);
        Glass.label(c, label, x, y, w, h, Glass.text(hover, false, primary));
        hits.add(new Hit(x, y, w, h, run, null));
    }

    /** A bar in a scrolled list: only the part inside the view takes clicks. */
    private void clipBar(Canvas c, int x, int y, int w, int h, String label, boolean primary, int mx, int my,
                         int vy0, int vy1, Runnable run) {
        boolean hover = inside(mx, my, x, y, w, h) && my >= vy0 && my < vy1;
        Glass.bar(c, x, y, w, h, hover, false, primary);
        Glass.label(c, label, x, y, w, h, Glass.text(hover, false, primary));
        int cy0 = Math.max(y, vy0), cy1 = Math.min(y + h, vy1);
        if (cy1 > cy0) hits.add(new Hit(x, cy0, w, cy1 - cy0, run, null));
    }

    /** Left-aligned sans from exactly {@code x}: Px.sans pads its box, so the box starts that much before. */
    private static void text(Canvas c, String s, int x, int y, int w, int h, Px.Size size, int argb, boolean bold) {
        int pad = Px.pad();
        Px.sans(c, s, x - pad, y, w + 2 * pad, h, size, argb, bold, true);
    }

    /** A section title, with a quieter count or total on the right. */
    private static void header(Canvas c, String title, String side, int x, int y, int w, int h) {
        int sw = side.isEmpty() ? 0 : Math.round(Px.sansWidth(c, side, Px.Size.S14, false)) + 4;
        text(c, title, x, y, w - sw - 6, h, Px.Size.S16, Theme.TEXT, true);
        if (sw > 0) text(c, side, x + w - sw, y, sw, h, Px.Size.S14, Theme.TEXT_FAINT, false);
    }

    /** A label on the left and its value on the right of one line. */
    private static void pair(Canvas c, String label, String value, int x, int y, int w, int h) {
        int vw = Math.round(Px.sansWidth(c, value, Px.Size.S16, true)) + 4;
        text(c, label, x, y, w - vw - 6, h, Px.Size.S16, Theme.TEXT_MUTED, false);
        text(c, value, x + w - vw, y, vw, h, Px.Size.S16, Theme.TEXT, true);
    }

    private void scrollbar(Canvas c, int x, int y, int h) {
        if (scrollMax <= 0) return;
        int total = h + scrollMax;
        int th = Math.max(16, h * h / total), ty = y + (int) ((h - th) * scroll / scrollMax);
        Round.fill(c, x, ty, 3, th, 64, 0x33FFFFFF);
    }

    private static int badgeW(Canvas c, int n) {
        return Math.max(10, c.textWidth(n > 99 ? "99+" : String.valueOf(n)) + 5);
    }

    private static void badge(Canvas c, int x, int y, int n) {
        String s = n > 99 ? "99+" : String.valueOf(n);
        int w = badgeW(c, n), h = 10;
        Round.pill(c, x, y, w, h, Theme.ACCENT);
        c.text(s, x + (w - c.textWidth(s)) / 2, y + (h - 7) / 2, Theme.INK, false);
    }

    private void tipAt(Canvas c, String tip, int mx, int my) {
        int pad = 6, th = 17, w = c.textWidth(tip) + 2 * pad;
        int x = Math.max(2, Math.min(this.width - 2 - w, mx - w / 2)), y = top + ib + 4;
        Vanilla.popBox(c, x, y, w, th);
        c.text(tip, x + pad, y + (th - 7) / 2, Theme.TEXT, false);
    }

    private int px(float css) {
        return Math.round(css * v);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    private void open(Screen screen) {
        if (this.minecraft != null) Compat.setScreen(this.minecraft, screen);
    }

    private static long days(int n) {
        long sum = 0;
        LocalDate today = LocalDate.now();
        for (int i = 0; i < n; i++) sum += LobbyState.playedOn(today.minusDays(i));
        return sum;
    }

    /** "2 h 14 m", "14 m", or "0 m". */
    static String duration(long ms) {
        long m = ms / 60_000, h = m / 60;
        if (h >= 100) return h + " h";
        return h > 0 ? h + " h " + m % 60 + " m" : m + " m";
    }

    private static String number(long n) {
        if (n >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", n / 1e6);
        if (n >= 10_000) return String.format(Locale.ROOT, "%.1fk", n / 1e3);
        return String.format(Locale.ROOT, "%,d", n);
    }

    private static String distance(long cm) {
        double km = cm / 100_000.0;
        return km >= 1 ? String.format(Locale.ROOT, "%.1f km", km) : String.format(Locale.ROOT, "%d m", cm / 100);
    }

    private String version() {
        String mod = FabricLoader.getInstance().getModContainer("duskclient")
                .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
        String mc = this.minecraft != null ? this.minecraft.getLaunchedVersion() : "";
        return "Dusk " + mod + "  ·  Minecraft " + mc;
    }

    // ---- input ----------------------------------------------------------------------------

    private double lastClickX;
    /** the palette cell's hit last frame: clicking it toggles the customizer instead of closing it first */
    @Nullable private Hit paletteHit;
    /** where the customizer's hits start in {@link #hits} */
    private int panelHits;

    @Override
    protected boolean onClick(double mx, double my, int button) {
        lastClickX = mx;
        if (menu.isOpen()) return menu.click(mx, my);
        if (tab == Tab.FRIENDS && DuskAccount.canSignIn()) {
            if (add.click(mx, my, button)) return true;
        }
        if (button != 0 && button != 1) return false;
        // inside the customizer only its own controls count, not what lies under the sheet
        int from = customizing && inside(mx, my, cuX, cuY, cuW, cuH) ? panelHits : 0;
        for (int i = hits.size() - 1; i >= from; i--) {
            Hit h = hits.get(i);
            if (!h.contains(mx, my)) continue;
            if (customizing && !inside(mx, my, cuX, cuY, cuW, cuH) && h != paletteHit) customizing = false;
            if (button == 1) {
                if (h.alt == null) return false;
                h.alt.run();
            } else {
                h.run.run();
            }
            return true;
        }
        // the customizer is a solid sheet: nothing under it (the model) takes the click
        if (customizing) {
            if (!inside(mx, my, cuX, cuY, cuW, cuH)) customizing = false;
            return true;
        }
        return false;
    }

    @Override
    protected boolean onScroll(double mx, double my, double amount) {
        if (tab == Tab.HOME || customizing && inside(mx, my, cuX, cuY, cuW, cuH)) return false;
        scroll = Math.max(0, Math.min(scrollMax, scroll - amount * 24));
        return true;
    }

    @Override
    protected boolean onKey(int key, int scancode, int modifiers) {
        if (add.focused()) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                sendRequest();
                return true;
            }
            return add.keyPressed(key, modifiers);
        }
        if (key == InputConstants.KEY_ESCAPE) {
            if (menu.isOpen()) menu.close();
            else if (customizing) customizing = false;
            else if (tab != Tab.HOME) select(Tab.HOME);
            return true;
        }
        if (isSettingsKey(key, scancode)) {
            open(new DuskSettingsScreen(this));
            return true;
        }
        return false;
    }

    @Override
    protected boolean onChar(char ch) {
        return add.focused() && add.charTyped(ch);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
