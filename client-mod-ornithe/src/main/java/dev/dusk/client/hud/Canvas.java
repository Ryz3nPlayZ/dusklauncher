package dev.dusk.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;

/** The few drawing calls HUD code needs, over 1.8.9's GL state. */
public final class Canvas {
    private final Minecraft mc;

    public Canvas(Minecraft mc) { this.mc = mc; }

    public Minecraft mc() { return mc; }

    private int depth;

    public void push() { GlStateManager.pushMatrix(); depth++; }
    public void pop() { GlStateManager.popMatrix(); depth--; }
    public int depth() { return depth; }
    /** Unwinds pushes left open by a draw that threw. */
    public void popTo(int target) { while (depth > target) pop(); }
    public void translate(float x, float y) { GlStateManager.translatef(x, y, 0); }
    public void scale(float x, float y) { GlStateManager.scalef(x, y, 1); }

    public void fill(int x1, int y1, int x2, int y2, int argb) {
        dev.dusk.client.gui.GraphicsCanvas.rect(x1, y1, x2, y2, argb);
    }

    public void fill(float x1, float y1, float x2, float y2, int argb) {
        dev.dusk.client.gui.GraphicsCanvas.rect(x1, y1, x2, y2, argb);
    }

    public void outline(int x1, int y1, int x2, int y2, int argb) {
        fill(x1, y1, x2, y1 + 1, argb);
        fill(x1, y2 - 1, x2, y2, argb);
        fill(x1, y1 + 1, x1 + 1, y2 - 1, argb);
        fill(x2 - 1, y1 + 1, x2, y2 - 1, argb);
    }

    public void text(String s, float x, float y, int argb, boolean shadow) {
        if ((argb >>> 24) < 4) return;
        mc.textRenderer.draw(s, x, y, argb, shadow);
        GlStateManager.color4f(1, 1, 1, 1);
    }

    public void centeredText(String s, float cx, float y, int argb, boolean shadow) {
        text(s, cx - mc.textRenderer.getWidth(s) / 2f, y, argb, shadow);
    }

    public void item(ItemStack stack, int x, int y) {
        if (stack == null) return;
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        Lighting.turnOnGui();
        mc.getItemRenderer().renderGuiItem(stack, x, y);
        Lighting.turnOff();
        GlStateManager.disableRescaleNormal();
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.color4f(1, 1, 1, 1);
    }

    /** The stack-size number and durability bar on an item, as in the hotbar. */
    public void itemOverlay(ItemStack stack, int x, int y, String text) {
        if (stack == null) return;
        mc.getItemRenderer().renderGuiItemDecorations(mc.textRenderer, stack, x, y, text);
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.enableTexture();
        GlStateManager.color4f(1, 1, 1, 1);
    }

    private static final Identifier INVENTORY = new Identifier("textures/gui/container/inventory.png");

    /** A potion's 18 px icon from the inventory sheet, drawn {@code size} px wide. */
    public void effectIcon(net.minecraft.entity.living.effect.StatusEffect potion, int x, int y, int size) {
        if (potion == null || !potion.hasIcon()) return;
        int index = potion.getIconIndex();
        push();
        translate(x, y);
        scale(size / 18f, size / 18f);
        blit(INVENTORY, 0, 0, index % 8 * 18, 198 + index / 8 * 18, 18, 18, 256, 256);
        pop();
    }

    public void blit(Identifier tex, int x, int y, float u, float v, int w, int h, float texW, float texH) {
        mc.getTextureManager().bind(tex);
        GlStateManager.enableBlend();
        GlStateManager.color4f(1, 1, 1, 1);
        GuiElement.drawTexture(x, y, u, v, w, h, texW, texH);
    }
}
