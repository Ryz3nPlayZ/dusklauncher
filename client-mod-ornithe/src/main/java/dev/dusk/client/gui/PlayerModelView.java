package dev.dusk.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.resource.Identifier;
import org.lwjgl.opengl.GL11;

/**
 * The player standing in a box, turned by dragging: 1.8.9's stand-in for
 * the PlayerSkinWidget the modern title screen and wardrobe use. The model
 * fills 97% of the box's height; dragging sideways spins it, dragging up
 * and down tilts it (within 50 degrees), 2.5 degrees a GUI pixel, as
 * vanilla's widget does. There is no entity behind it, so the parts are
 * posed and drawn by hand.
 */
public final class PlayerModelView {
    private static final float UNIT = 0.0625f;
    private static PlayerModel wide, slim;

    public int x, y, w, h;
    private float pitch = 5f, yaw = 30f;
    private boolean dragging;
    private double lastX, lastY;

    public PlayerModelView(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public boolean contains(double mx, double my) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    /** Starts a drag when the press lands on the box. */
    public boolean press(double mx, double my) {
        if (!contains(mx, my)) return false;
        dragging = true;
        lastX = mx;
        lastY = my;
        return true;
    }

    public boolean drag(double mx, double my) {
        if (!dragging) return false;
        yaw += (float) (mx - lastX) * 2.5f;
        pitch = Math.max(-50f, Math.min(50f, pitch + (float) (my - lastY) * 2.5f));
        lastX = mx;
        lastY = my;
        return true;
    }

    public boolean release() {
        boolean was = dragging;
        dragging = false;
        return was;
    }

    /**
     * Draws the model with {@code skin} (a texture id). The depth buffer is
     * cleared after, so later GUI drawing never hides behind the model.
     * {@code cape} (a texture, or null) hangs off the back at rest.
     */
    public void draw(Minecraft mc, String skin, boolean slimArms, Identifier cape) {
        PlayerModel model = model(slimArms);
        float s = 0.97f * h / 2.125f;

        mc.getTextureManager().bind(new Identifier(skin));
        GlStateManager.color4f(1f, 1f, 1f, 1f);
        GlStateManager.enableDepthTest();
        GlStateManager.depthMask(true);
        GlStateManager.disableCull();
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableAlphaTest();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        Lighting.turnOnGui();

        GlStateManager.pushMatrix();
        GlStateManager.translatef(x + w / 2f, y + h / 2f, 150f);
        // model space has y down like the GUI but faces -z: flipping z turns
        // it to the viewer and undoes the GUI's mirror
        GlStateManager.scalef(s, s, -s);
        GlStateManager.rotatef(pitch, 1f, 0f, 0f);
        GlStateManager.rotatef(-yaw, 0f, 1f, 0f);
        // the model runs from the hat (y -0.5) to the feet (1.5): centre it
        GlStateManager.translatef(0f, -0.5f, 0f);
        model.head.render(UNIT);
        model.body.render(UNIT);
        model.rightArm.render(UNIT);
        model.leftArm.render(UNIT);
        model.rightLeg.render(UNIT);
        model.leftLeg.render(UNIT);
        model.hat.render(UNIT);
        model.jacket.render(UNIT);
        model.rightSleeve.render(UNIT);
        model.leftSleeve.render(UNIT);
        model.rightPants.render(UNIT);
        model.leftPants.render(UNIT);
        if (cape != null) {
            // LayerCape's transform for a player standing still
            mc.getTextureManager().bind(cape);
            GlStateManager.pushMatrix();
            GlStateManager.translatef(0f, 0f, 0.125f);
            GlStateManager.rotatef(6f, 1f, 0f, 0f);
            GlStateManager.rotatef(180f, 0f, 1f, 0f);
            model.renderCape(UNIT);
            GlStateManager.popMatrix();
        }
        GlStateManager.popMatrix();

        Lighting.turnOff();
        GlStateManager.disableRescaleNormal();
        GlStateManager.enableCull();
        GlStateManager.disableDepthTest();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.color4f(1f, 1f, 1f, 1f);
    }

    /** A model at rest: everything straight, the arms 0.1 rad out (vanilla's idle bob at tick 0). */
    private static PlayerModel model(boolean slimArms) {
        PlayerModel m = slimArms ? slim : wide;
        if (m == null) {
            m = new PlayerModel(0f, slimArms);
            m.isBaby = false;
            m.rightArm.rotationZ = 0.1f;
            m.leftArm.rotationZ = -0.1f;
            Model.copyRotation(m.head, m.hat);
            Model.copyRotation(m.body, m.jacket);
            Model.copyRotation(m.rightArm, m.rightSleeve);
            Model.copyRotation(m.leftArm, m.leftSleeve);
            Model.copyRotation(m.rightLeg, m.rightPants);
            Model.copyRotation(m.leftLeg, m.leftPants);
            if (slimArms) slim = m;
            else wide = m;
        }
        return m;
    }
}
