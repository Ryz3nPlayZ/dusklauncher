package dev.dusk.client;

import dev.dusk.client.gui.HudEditorScreen;
import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.HudRenderer;
import dev.dusk.client.module.ModuleManager;
import dev.dusk.client.modules.hud.ComboDisplay;
import dev.dusk.client.modules.hud.Reach;
import dev.dusk.client.modules.misc.Clips;
import dev.dusk.client.modules.misc.MouseTweaks;
import dev.dusk.client.modules.movement.ToggleSprint;
import dev.dusk.client.modules.render.CrispVanillaCrosshair;
import dev.dusk.client.modules.render.CustomCrosshair;
import dev.dusk.client.modules.render.CrosshairIndicator;
import dev.dusk.client.modules.render.LightOverlay;
import dev.dusk.client.modules.render.FovChanger;
import dev.dusk.client.modules.render.Freecam;
import dev.dusk.client.modules.render.MotionBlur;
import dev.dusk.client.modules.render.Nametags;
import dev.dusk.client.modules.render.Particles;
import dev.dusk.client.modules.render.Zoom;
import dev.dusk.client.render.MotionBlurRenderer;
import dev.dusk.client.util.ClickTracker;
import dev.dusk.client.util.Guard;
import dev.dusk.client.util.TpsTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.Window;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.lwjgl.input.Mouse;

/**
 * What the Forge build took from Forge's event bus, called from the mixins in
 * dev.dusk.client.mixin.events at the spots Forge fired each event. Every
 * hook is a no-op until the modules exist (they are made once the client is
 * up, after the first frames).
 */
public final class DuskEvents {
    private DuskEvents() {}

    private static ModuleManager modules() { return DuskClient.modules(); }

    /** In-world mouse event, before vanilla reads it. True = vanilla skips it. */
    public static boolean mouse() {
        final ModuleManager modules = modules();
        if (modules == null) return false;
        final Minecraft mc = Minecraft.getInstance();
        final int button = Mouse.getEventButton();
        final boolean down = Mouse.getEventButtonState();
        final int wheel = Mouse.getEventDWheel();
        if (button >= 0) Guard.run("click tracking", null, () -> ClickTracker.onMouseButton(mc, button, down));
        final boolean[] cancel = {false};
        if (wheel != 0) {
            final Zoom zoom = modules.get(Zoom.class);
            if (zoom != null) Guard.run("Zoom scroll", zoom, () -> {
                if (zoom.scroll(wheel)) cancel[0] = true;
            });
        }
        reassertSprint(mc);
        return cancel[0];
    }

    /** After each in-world key event (and once before the first). */
    public static void keyInput() {
        if (modules() != null) reassertSprint(Minecraft.getInstance());
    }

    private static void reassertSprint(Minecraft mc) {
        final ToggleSprint sprint = modules().get(ToggleSprint.class);
        if (sprint != null) Guard.run("ToggleSprint keys", sprint, () -> sprint.reassert(mc));
    }

    /** A screen's mouse event, before the screen reads it. True = the screen skips it. */
    public static boolean screenMouse(final Screen screen) {
        final ModuleManager modules = modules();
        final MouseTweaks tweaks = modules == null ? null : modules.get(MouseTweaks.class);
        if (tweaks == null || !tweaks.enabled()) return false;
        final boolean[] cancel = {false};
        Guard.run("Mouse Tweaks", tweaks, () -> {
            if (MouseTweaks.onMouseInput(screen)) cancel[0] = true;
        });
        return cancel[0];
    }

    /** The HUD, drawn over vanilla's. */
    public static void hud(final float partialTicks) {
        final ModuleManager modules = modules();
        if (modules == null) return;
        final Minecraft mc = Minecraft.getInstance();
        Guard.run("HUD", null, () -> {
            ClickTracker.update(mc);
            Window res = new Window(mc);
            Canvas canvas = new Canvas(mc);
            HudContext ctx = new HudContext(mc, res.getWidth(), res.getHeight(),
                    partialTicks, mc.screen instanceof HudEditorScreen);
            HudRenderer.render(canvas, ctx);
            Clips clips = modules.get(Clips.class);
            if (clips != null) clips.drawIndicator(canvas, ctx);
        });
    }

    /** Draws Dusk's crosshair, or the crisp vanilla one. True = vanilla's is skipped. */
    public static boolean crosshair() {
        final ModuleManager modules = modules();
        if (modules == null) return false;
        final Minecraft mc = Minecraft.getInstance();
        final Window res = new Window(mc);
        final boolean[] drew = {false};
        Guard.run("Crosshair Indicator", modules.get(CrosshairIndicator.class),
                () -> CrosshairIndicator.draw(mc, res.getWidth(), res.getHeight()));
        final CustomCrosshair crosshair = modules.get(CustomCrosshair.class);
        if (crosshair == null || !crosshair.shouldDraw(mc)) {
            // texture-pack/vanilla crosshair; skipped only once the crisp one drew
            Guard.run("Crisp crosshair", null, () -> {
                if (CrispVanillaCrosshair.draw(mc, res)) drew[0] = true;
            });
            return drew[0];
        }
        Guard.run("Custom Crosshair", crosshair, () -> {
            crosshair.render(new Canvas(mc),
                    CustomCrosshair.centre(res.getWidth()),
                    CustomCrosshair.centre(res.getHeight()),
                    mc, res.getScale());
            // skipped only once ours drew, so a failure leaves vanilla's crosshair
            drew[0] = true;
        });
        return drew[0];
    }

    public static void attack(final PlayerEntity player, final Entity target) {
        final ModuleManager modules = modules();
        final Minecraft mc = Minecraft.getInstance();
        if (modules == null || target == null || mc.player != player) return;
        Guard.run("Reach", modules.get(Reach.class), () -> Reach.onAttack(player, target));
        Guard.run("Combo Display", modules.get(ComboDisplay.class), () -> ComboDisplay.onAttack(target));
        Guard.run("Particles", modules.get(Particles.class), () -> Particles.onAttack(mc, player, target));
    }

    /** The player's FOV modifier (speed, bow), with FOV Changer applied. */
    public static float fovModifier(final float fov) {
        final ModuleManager modules = modules();
        if (modules == null) return fov;
        final float[] out = {fov};
        Guard.run("FOV Changer", modules.get(FovChanger.class), () -> out[0] = FovChanger.apply(fov));
        return out[0];
    }

    /** The camera FOV, divided down while zooming. */
    public static float viewFov(final float fov) {
        final ModuleManager modules = modules();
        if (modules == null) return fov;
        final float[] out = {fov};
        Guard.run("Zoom FOV", modules.get(Zoom.class), () -> {
            double divisor = Zoom.fovDivisor();
            if (divisor != 1) out[0] = (float) (fov / divisor);
        });
        return out[0];
    }

    /** No first-person hand while the camera is off flying. */
    public static boolean hideHand() {
        return modules() != null && Freecam.active() != null;
    }

    /** The world is drawn, the hand not yet. */
    public static void worldLast(final float partialTicks) {
        final ModuleManager modules = modules();
        if (modules == null) return;
        final Minecraft mc = Minecraft.getInstance();
        Guard.run("Motion Blur", modules.get(MotionBlur.class), () -> MotionBlurRenderer.postPass(partialTicks));
        Guard.run("Nametags", modules.get(Nametags.class), () -> Nametags.renderWorldLast(mc, partialTicks));
        Guard.run("Light Overlay", modules.get(LightOverlay.class), () -> LightOverlay.renderWorldLast(mc));
        Guard.run("Hypixel Stats", modules.get(dev.dusk.client.modules.misc.HypixelStats.class),
                () -> dev.dusk.client.modules.misc.HypixelStats.renderWorldLast(mc, partialTicks));
        BedwarsEvents.worldLast(partialTicks);
        Guard.run("Render extras", null, () -> RenderExtrasEvents.worldLast(partialTicks));
    }

    public static void disconnect() {
        Guard.run("TPS reset", null, TpsTracker::reset);
    }
}
