package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.module.setting.ColorSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.lwjgl.opengl.GL11;

/**
 * Crosshair Indicator (SwimmingDog1 and MGC8, CC0): four corner brackets
 * around the crosshair while it is on a player close enough to hit. The game
 * only sets the crosshair's target within reach, so no distance check is needed.
 */
public class CrosshairIndicator extends Module {
    private static final String PLAYERS = "Players", LIVING = "Players and mobs", ANY = "Anything you can hit";

    /** The mod's sprite, on the crosshair's 15x15 grid. */
    private static final int[][] BRACKETS = {
            {4, 4}, {5, 4}, {9, 4}, {10, 4},
            {4, 5}, {10, 5},
            {4, 9}, {10, 9},
            {4, 10}, {5, 10}, {9, 10}, {10, 10},
    };

    private static CrosshairIndicator instance;

    private final ChoiceSetting targets = add(new ChoiceSetting("targets", "Show on", PLAYERS, PLAYERS, LIVING, ANY));
    private final BoolSetting invert = add(new BoolSetting("invert", "Invert what's behind it, like the crosshair", true));
    private final ColorSetting color = add(new ColorSetting("color", "Colour", 0xFFFFFFFF));

    public CrosshairIndicator() {
        super("crosshairindicator", "Crosshair Indicator", Category.RENDER,
                "Brackets around your crosshair while it's on a player you can hit.");
        instance = this;
    }

    /**
     * Drawn from the crosshair hook (only when vanilla would show a crosshair),
     * centred where the crosshair is.
     */
    public static void draw(Minecraft mc, int guiWidth, int guiHeight) {
        CrosshairIndicator m = instance;
        if (m == null || !m.enabled() || mc.player == null || mc.options.perspective != 0) return;
        Entity target = mc.targetEntity;
        boolean hit = switch (m.targets.get()) {
            case LIVING -> target instanceof LivingEntity;
            case ANY -> target != null;
            default -> target instanceof PlayerEntity;
        };
        if (!hit) return;
        CustomCrosshair crosshair = CustomCrosshair.instance();
        float s = crosshair != null && crosshair.shouldDraw(mc) ? crosshair.scaleFactor() : 1f;
        int argb = 0xFF000000 | m.color.argb();
        float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;

        GlStateManager.pushMatrix();
        GlStateManager.translatef(CustomCrosshair.centre(guiWidth), CustomCrosshair.centre(guiHeight), 0);
        GlStateManager.scalef(s, s, 1);
        GlStateManager.translatef(-CustomCrosshair.SIZE / 2f, -CustomCrosshair.SIZE / 2f, 0);
        GlStateManager.enableBlend();
        GlStateManager.disableTexture();
        // vanilla's crosshair blend: the colour inverts whatever is behind it
        if (m.invert.get()) GlStateManager.blendFuncSeparate(775, 769, 1, 0);
        else GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        Tesselator t = Tesselator.getInstance();
        BufferBuilder w = t.getBuffer();
        w.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int[] p : BRACKETS) {
            int x = p[0], y = p[1];
            w.vertex(x, y + 1, 0).color(r, g, b, 1f).nextVertex();
            w.vertex(x + 1, y + 1, 0).color(r, g, b, 1f).nextVertex();
            w.vertex(x + 1, y, 0).color(r, g, b, 1f).nextVertex();
            w.vertex(x, y, 0).color(r, g, b, 1f).nextVertex();
        }
        t.end();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.enableTexture();
        GlStateManager.popMatrix();
        GlStateManager.color4f(1, 1, 1, 1);
    }
}
