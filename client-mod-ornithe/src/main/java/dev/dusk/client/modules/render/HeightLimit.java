package dev.dusk.client.modules.render;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ColorSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.BedwarsParse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.world.HitResult;
import org.lwjgl.opengl.GL11;

/**
 * The build limit, drawn as a translucent sheet at its Y once you are near
 * it, and as an optional "N blocks to limit" HUD line. The limit is a setting
 * or learned per world: a refusal in chat while placing ("Build height limit
 * reached!", vanilla's "Height limit for building is 256") records the Y you
 * were placing at. A plain "You can't place blocks here" is also what
 * protected areas say, so it only counts once the same Y is refused twice.
 * HyBedWars' height-limit overlay, behaviour only.
 */
public class HeightLimit extends TextHud {
    /** Ticks a placement attempt stays the one a refusal is about. */
    private static final int ATTEMPT_TICKS = 40;

    private final IntSetting limitY = add(new IntSetting("limitY", "Build limit Y", 0, 0, 256, 1, "")
            .format(v -> v == 0 ? "Learn" : String.valueOf(v)), "Limit");
    private final BoolSetting learn = add(new BoolSetting("learn", "Learn from chat", true), "Limit");
    private final IntSetting showWithin = add(new IntSetting("showWithin", "Show within", 8, 1, 32, 1, " blocks"), "Sheet");
    private final IntSetting radius = add(new IntSetting("radius", "Sheet radius", 4, 1, 12, 1, " blocks"), "Sheet");
    private final ColorSetting sheetColor = add(new ColorSetting("sheetColor", "Sheet colour", 0x40FF5555), "Sheet");
    private final BoolSetting hudLine = add(new BoolSetting("hudLine", "\"Blocks to limit\" line", true), "HUD line");
    private final BoolSetting overlay = add(new BoolSetting("overlay", "Darken the top layer (Bed Wars, The Bridge)", true), "Overlay");
    private final IntSetting overlayOpacity = add(new IntSetting("overlayOpacity", "Overlay opacity", 67, 5, 100, 1, "%"), "Overlay");

    private ClientWorld seenWorld;
    private int learned;
    private int attemptY = Integer.MIN_VALUE;
    private long attemptAt = Long.MIN_VALUE;
    private int refusedY = Integer.MIN_VALUE;

    public HeightLimit() {
        super("heightlimit", "Height Limit", "Shows the build limit as you near it; learns it from chat refusals.", 0xFFFF5555);
        setPosition(200, 150);
    }

    @Override
    public Category category() { return Category.RENDER; }

    /** The limit in use: this world's learned one, else the setting; 0 = unknown. */
    public int limit() { return learned > 0 ? learned : limitY.get(); }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.world != seenWorld) {
            seenWorld = mc.world;
            learned = 0;
            refusedY = Integer.MIN_VALUE;
            attemptAt = Long.MIN_VALUE;
        }
        HeightOverlay.tick(mc, overlay.get() ? limit() : -1);
        if (mc.world == null || mc.player == null || !mc.options.useKey.isPressed()) return;
        HitResult hit = mc.crosshairTarget;
        ItemStack held = mc.player.getItemInHand();
        if (hit == null || hit.type != HitResult.Type.BLOCK || hit.face == null) return;
        if (held == null || !(held.getItem() instanceof BlockItem)) return;
        attemptY = hit.getPos().getY() + hit.face.getOffsetY();
        attemptAt = mc.world.getTime();
    }

    public void onChat(String plain) {
        if (!learn.get()) return;
        int stated = BedwarsParse.heightLimitNumber(plain);
        if (stated > 0) {
            learned = stated;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean recent = mc.world != null && mc.world.getTime() - attemptAt <= ATTEMPT_TICKS;
        if (!recent) return;
        if (BedwarsParse.heightLimitHit(plain)) learned = attemptY;
        else if (BedwarsParse.placeRefused(plain)) {
            if (attemptY == refusedY) learned = attemptY;
            refusedY = attemptY;
        }
    }

    @Override
    protected String text(HudContext ctx) {
        LocalClientPlayerEntity p = ctx.player();
        int limit = limit();
        if (!hudLine.get() || p == null || limit <= 0) return null;
        int left = limit - (int) Math.floor(p.y);
        if (left > showWithin.get()) return null;
        return left <= 0 ? "At the build limit" : left + (left == 1 ? " block to limit" : " blocks to limit");
    }

    @Override
    protected String sample() { return "3 blocks to limit"; }

    /** The sheet at the limit, camera-relative, in the world-last pass. */
    public void renderWorld(Minecraft mc, float partialTicks) {
        if (overlay.get()) HeightOverlay.render(mc, overlayOpacity.get());
        int limit = limit();
        LocalClientPlayerEntity p = mc.player;
        if (limit <= 0 || p == null || mc.world == null) return;
        double py = p.prevY + (p.y - p.prevY) * partialTicks;
        double gap = Math.abs(limit - py);
        if (gap > showWithin.get()) return;
        double px = p.prevX + (p.x - p.prevX) * partialTicks;
        double pz = p.prevZ + (p.z - p.prevZ) * partialTicks;
        EntityRenderDispatcher cam = mc.getEntityRenderDispatcher();
        int r = radius.get();
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        double x1 = bx - r - cam.cameraX, x2 = bx + r + 1 - cam.cameraX;
        double z1 = bz - r - cam.cameraZ, z2 = bz + r + 1 - cam.cameraZ;
        double y = limit - cam.cameraY;

        int argb = sheetColor.argb();
        // fades in over the last blocks of the approach
        float fade = (float) (1 - gap / (showWithin.get() + 1));
        float red = (argb >> 16 & 0xFF) / 255f, green = (argb >> 8 & 0xFF) / 255f, blue = (argb & 0xFF) / 255f;
        float alpha = (argb >>> 24) / 255f * fade;

        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        Tesselator tessellator = Tesselator.getInstance();
        BufferBuilder buf = tessellator.getBuffer();

        GlStateManager.color4f(red, green, blue, alpha);
        buf.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION);
        buf.vertex(x1, y, z1).nextVertex();
        buf.vertex(x2, y, z1).nextVertex();
        buf.vertex(x2, y, z2).nextVertex();
        buf.vertex(x1, y, z2).nextVertex();
        tessellator.end();

        // block grid, so the sheet reads as a plane and not a tint
        GL11.glLineWidth(1.5f);
        GlStateManager.color4f(red, green, blue, Math.min(1f, alpha * 2.5f));
        buf.begin(GL11.GL_LINES, DefaultVertexFormat.POSITION);
        for (int i = 0; i <= 2 * r + 1; i++) {
            buf.vertex(x1 + i, y, z1).nextVertex();
            buf.vertex(x1 + i, y, z2).nextVertex();
            buf.vertex(x1, y, z1 + i).nextVertex();
            buf.vertex(x2, y, z1 + i).nextVertex();
        }
        tessellator.end();

        GlStateManager.color4f(1, 1, 1, 1);
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
    }
}
