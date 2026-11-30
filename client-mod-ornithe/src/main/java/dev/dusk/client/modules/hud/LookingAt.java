package dev.dusk.client.modules.hud;

import dev.dusk.client.gui.Theme;
import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.HudElement;
import dev.dusk.client.mixin.InteractionManagerAccessor;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import net.minecraft.block.Block;
import net.minecraft.block.CauldronBlock;
import net.minecraft.block.CocoaBlock;
import net.minecraft.block.NetherWartBlock;
import net.minecraft.block.StemBlock;
import net.minecraft.block.WheatBlock;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockState;
import net.minecraft.block.state.property.IntegerProperty;
import net.minecraft.block.state.property.Property;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.mob.passive.animal.tameable.TameableEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.HitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Looking At, after Jade/WTHIT's idea: a small panel naming the block or mob
 * under the crosshair, whether your tool can harvest it, crop growth and other
 * block states, a mob's health and armour, and the breaking progress. All of
 * it is vanilla data the client already has, rebuilt once a tick. The modern
 * build's mod-name line, horse stats and composter level have no 1.8.9 data.
 */
public class LookingAt extends HudElement {
    /** The reserved width the panel aligns inside, so it does not jump about as names change. */
    private static final int BOX_W = 180;
    private static final int ICON = 16, INSET = 4, LINE = 10;
    private static final int NAME = 0xFFFFFFFF, INFO = 0xFFAAAAAA, GOOD = 0xFF55FF55, BAD = 0xFFFF5555,
            HEART = 0xFFFF5555, BORDER = 0x50FFFFFF;

    private final ChoiceSetting alignment = add(new ChoiceSetting("alignment", "Alignment", "Auto", "Auto", "Left", "Center", "Right"));
    private final BoolSetting blocks = add(new BoolSetting("blocks", "Blocks", true), "Show");
    private final BoolSetting entities = add(new BoolSetting("entities", "Mobs and entities", true), "Show");
    private final BoolSetting fluids = add(new BoolSetting("fluids", "Fluids", false), "Show");
    private final ChoiceSetting details = add(new ChoiceSetting("details", "Details", "Always", "Always", "While sneaking", "Never"), "Show");
    private final BoolSetting icon = add(new BoolSetting("icon", "Item icon", true), "Show");
    private final BoolSetting harvest = add(new BoolSetting("harvest", "Harvest tool", true), "Show");
    private final BoolSetting states = add(new BoolSetting("states", "Growth and block states", true), "Show");
    private final BoolSetting health = add(new BoolSetting("health", "Health and armour", true), "Show");
    private final BoolSetting progress = add(new BoolSetting("progress", "Breaking progress", true), "Show");
    private final BoolSetting border = add(new BoolSetting("border", "Border", true));

    private Info info;

    public LookingAt() {
        super("lookingat", "Looking At", "Names the block or mob you are looking at, like Jade or WAILA: harvest tool, crop growth, health.", true);
        setPosition(230, 4);
    }

    @Override
    public void tick() {
        info = collect();
    }

    /** The panel draws its own background, sized to what it says. */
    @Override
    public boolean background() {
        return false;
    }

    @Override
    public boolean visible(HudContext ctx) {
        return ctx.player() != null && info != null;
    }

    @Override
    public int width(HudContext ctx) {
        return Math.max(BOX_W, panelWidth(ctx, shown(ctx)));
    }

    @Override
    public int height(HudContext ctx) {
        return panelHeight(shown(ctx));
    }

    private Info shown(HudContext ctx) {
        return info != null ? info : sample();
    }

    private boolean iconOn(Info i) {
        return icon.get() && i.stack != null;
    }

    private int panelWidth(HudContext ctx, Info i) {
        int text = 0;
        for (Line l : i.lines) text = Math.max(text, ctx.textWidth(l.text));
        return INSET * 2 + (iconOn(i) ? ICON + 4 : 0) + text;
    }

    private int panelHeight(Info i) {
        int text = i.lines.size() * LINE - 1;
        int h = INSET * 2 + Math.max(iconOn(i) ? ICON : 0, text);
        return i.progress >= 0 ? h + 3 : h;
    }

    @Override
    public void render(Canvas c, HudContext ctx) {
        Info i = shown(ctx);
        int pw = panelWidth(ctx, i), ph = panelHeight(i), total = width(ctx);
        String a = alignment.get();
        boolean centred = Math.abs(x() + screenWidth(ctx) / 2.0 - ctx.width() / 2.0) < ctx.width() / 6.0;
        boolean right = x() + screenWidth(ctx) / 2.0 > ctx.width() / 2.0;
        int ox;
        if (a.equals("Center") || a.equals("Auto") && centred) ox = (total - pw) / 2;
        else if (a.equals("Right") || a.equals("Auto") && right) ox = total - pw;
        else ox = 0;

        if (background.get()) c.fill(ox, 0, ox + pw, ph, backgroundColor());
        if (border.get()) c.outline(ox, 0, ox + pw, ph, BORDER);

        int tx = ox + INSET;
        int lines = i.lines.size() * LINE - 1;
        if (iconOn(i)) {
            int iy = INSET + Math.max(0, (lines - ICON) / 2);
            c.item(i.stack, tx, iy);
            tx += ICON + 4;
        }
        int ty = INSET + Math.max(0, ((iconOn(i) ? ICON : 0) - lines) / 2);
        for (Line l : i.lines) {
            c.text(l.text, tx, ty, l.color, true);
            ty += LINE;
        }
        if (i.progress >= 0) {
            int bx0 = ox + 2, bx1 = ox + pw - 2, by = ph - 3;
            c.fill(bx0, by, bx1, by + 1, 0x60000000);
            c.fill(bx0, by, bx0 + Math.round((bx1 - bx0) * i.progress), by + 1, Theme.ACCENT);
        }
    }

    // ---- what is under the crosshair ----------------------------------------

    private record Line(String text, int color) {}

    private static final class Info {
        ItemStack stack;
        final List<Line> lines = new ArrayList<>();
        /** 0..1 while breaking the block, else -1. */
        float progress = -1;

        void add(String text, int color) {
            lines.add(new Line(text, color));
        }
    }

    private Info sample() {
        Info i = new Info();
        i.stack = new ItemStack(Items.WHEAT);
        i.add("Wheat Crops", NAME);
        if (details.is("Always")) i.add("Growth: 71%", INFO);
        return i;
    }

    private Info collect() {
        Minecraft mc = Minecraft.getInstance();
        LocalClientPlayerEntity player = mc.player;
        ClientWorld level = mc.world;
        Entity camera = mc.getCamera();
        if (player == null || level == null || camera == null) return null;
        boolean more = details.is("Always") || details.is("While sneaking") && player.isSneaking();

        HitResult hit = mc.crosshairTarget;
        if (hit != null && hit.type == HitResult.Type.ENTITY && hit.entity != null && entities.get()) {
            return entity(hit.entity, more);
        }
        if (hit != null && hit.type == HitResult.Type.BLOCK && blocks.get()) {
            return block(mc, level, player, hit.getPos(), more);
        }
        if (fluids.get() && mc.interactionManager != null) {
            Vec3d eye = camera.getEyePosition(1), look = camera.getRotationVector(1);
            double reach = mc.interactionManager.getReach();
            HitResult f = level.rayTrace(eye, eye.add(look.x * reach, look.y * reach, look.z * reach), true);
            if (f != null && f.type == HitResult.Type.BLOCK) {
                Block b = level.getBlockState(f.getPos()).getBlock();
                if (b.getMaterial().isLiquid()) return fluid(b);
            }
        }
        return null;
    }

    private Info block(Minecraft mc, ClientWorld level, LocalClientPlayerEntity player, BlockPos pos, boolean more) {
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        Info i = new Info();
        Item pick = block.getPickItem(level, pos);
        if (pick != null) i.stack = new ItemStack(pick, 1, block.getPickItemMetadata(level, pos));
        // a block with its own item names its variant ("Red Wool"); crops and the like only have the block's name
        i.add(i.stack != null && Item.byBlock(block) == pick ? i.stack.getHoverName() : block.getName(), NAME);
        if (more && states.get()) blockStates(i, state);
        if (more && harvest.get()) harvest(i, player, block);
        ClientPlayerInteractionManager im = mc.interactionManager;
        if (progress.get() && im != null && im.isMiningBlock() && pos.equals(((InteractionManagerAccessor) im).dusk$miningTarget())) {
            i.progress = Math.min(1, Math.max(0, ((InteractionManagerAccessor) im).dusk$miningProgress()));
        }
        return i;
    }

    private Info fluid(Block b) {
        Info i = new Info();
        i.stack = new ItemStack(b.getMaterial() == Material.LAVA ? Items.LAVA_BUCKET : Items.WATER_BUCKET);
        i.add(b.getName(), NAME);
        return i;
    }

    private Info entity(Entity e, boolean more) {
        Info i = new Info();
        if (e instanceof ItemEntity && ((ItemEntity) e).getItem() != null) {
            ItemStack stack = ((ItemEntity) e).getItem();
            i.stack = stack;
            i.add(stack.getHoverName() + (stack.size > 1 ? " ×" + stack.size : ""), NAME);
        } else if (e instanceof ItemFrameEntity && ((ItemFrameEntity) e).getDisplayItem() != null) {
            ItemStack stack = ((ItemFrameEntity) e).getDisplayItem();
            i.stack = stack;
            i.add(e.getDisplayName().getString(), NAME);
            i.add(stack.getHoverName(), INFO);
        } else {
            i.add(e.getDisplayName().getString(), NAME);
        }
        if (more && health.get() && e instanceof LivingEntity living) {
            i.add("❤ " + half(living.getHealth()) + " / " + half(living.getMaxHealth()), HEART);
            int armour = living.getArmorProtection();
            if (armour > 0) i.add("Armour " + armour, INFO);
        }
        if (more && states.get()) {
            if (e instanceof LivingEntity living && living.isBaby()) i.add("Baby", INFO);
            if (e instanceof TameableEntity pet && pet.isTamed()) i.add("Tamed", INFO);
        }
        return i;
    }

    private static String half(float v) {
        float r = Math.round(v * 2) / 2f;
        return r == Math.floor(r) ? String.valueOf((int) r) : String.valueOf(r);
    }

    // ---- block details ------------------------------------------------------------

    private static void blockStates(Info i, BlockState state) {
        Block b = state.getBlock();
        if (b instanceof WheatBlock || b instanceof StemBlock || b instanceof CocoaBlock || b instanceof NetherWartBlock) {
            float g = growth(state);
            if (g >= 0) i.add(g >= 1 ? "Growth: mature" : "Growth: " + Math.round(g * 100) + "%", g >= 1 ? GOOD : INFO);
            return;
        }
        if (b instanceof CauldronBlock) {
            String v = value(state, "level");
            if (v != null) i.add("Level: " + v + " / 3", INFO);
            return;
        }
        // the 1.8.9 counterparts of the modern list: no note, honey, charges, pickles, eggs, candles or lit states yet
        String[][] shown = {{"power", "Power"}, {"delay", "Delay"}, {"mode", "Mode"}, {"bites", "Bites"}, {"powered", "Powered"}};
        for (String[] s : shown) {
            String v = value(state, s[0]);
            if (v == null) continue;
            if (v.equals("true") || v.equals("false")) {
                i.add(s[1] + ": " + (v.equals("true") ? "yes" : "no"), INFO);
            } else {
                i.add(s[1] + ": " + v.toLowerCase(java.util.Locale.ROOT), INFO);
            }
        }
    }

    /** 0..1 along the block's "age" property, or -1 without one. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static float growth(BlockState state) {
        for (Property p : state.properties()) {
            if (p instanceof IntegerProperty && p.getName().equals("age")) {
                int max = 0;
                for (Object v : p.values()) max = Math.max(max, (Integer) v);
                return max == 0 ? 1 : (Integer) state.get(p) / (float) max;
            }
        }
        return -1;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String value(BlockState state, String name) {
        for (Property p : state.properties()) {
            if (p.getName().equals(name)) return p.getName(state.get(p));
        }
        return null;
    }

    private static ItemStack[] probes;

    /** Which tool a block wants and the lowest pickaxe tier that drops it, from vanilla's own tool checks. */
    private static void harvest(Info i, LocalClientPlayerEntity player, Block block) {
        if (probes == null) {
            probes = new ItemStack[] {new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.DIAMOND_AXE),
                    new ItemStack(Items.DIAMOND_SHOVEL)};
        }
        String tool = probes[0].getItem().getMiningSpeed(probes[0], block) > 1 ? "Pickaxe"
                : probes[1].getItem().getMiningSpeed(probes[1], block) > 1 ? "Axe"
                : probes[2].getItem().getMiningSpeed(probes[2], block) > 1 ? "Shovel" : null;
        boolean requires = !block.getMaterial().isToolNotRequired();
        if (tool == null && !requires) return;
        String tier = null;
        if (requires && !Items.WOODEN_PICKAXE.canMineBlock(block)) {
            tier = Items.STONE_PICKAXE.canMineBlock(block) ? "stone"
                    : Items.IRON_PICKAXE.canMineBlock(block) ? "iron"
                    : Items.DIAMOND_PICKAXE.canMineBlock(block) ? "diamond" : null;
        }
        String what = (tool != null ? tool : "Tool") + (tier != null ? " (" + tier + "+)" : "");
        if (!requires) {
            i.add("Tool: " + what, INFO);
        } else if (player.canMineBlock(block)) {
            i.add("✔ " + what, GOOD);
        } else {
            i.add("✘ " + what, BAD);
        }
    }
}
