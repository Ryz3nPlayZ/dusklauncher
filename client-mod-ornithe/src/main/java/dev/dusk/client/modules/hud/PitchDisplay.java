package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.Fmt;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * Flex-HUD's pitch gauge: a vertical strip of angle ticks around your pitch.
 * 1.8.9 has no elytra, so the modern "only with an elytra" option is left out;
 * and with no scissor, ticks fade to nothing at the strip's ends instead.
 */
public class PitchDisplay extends TextHud {
    private static final int STRIP_HEIGHT = 150;
    private static final String MARKER = "▶";
    private static final String TICK = "|";

    private final BoolSetting showMarker = add(new BoolSetting("showMarker", "Show marker", true));
    private final BoolSetting showDegrees = add(new BoolSetting("showDegrees", "Show degrees", false));
    private final IntSetting degreesDecimals = add(new IntSetting("degreesDecimals", "Degree decimals", 0, 0, 3));

    public PitchDisplay() {
        super("pitchdisplay", "Pitch Display", "A vertical pitch gauge, like an aircraft's ladder.");
        setPosition(380, 40);
    }

    private String pitchText(HudContext ctx) {
        LocalClientPlayerEntity player = ctx.player();
        float pitch = player == null || ctx.editing() ? 0.0f : -player.pitch;
        return Fmt.fixed(pitch, degreesDecimals.get());
    }

    @Override
    protected String text(HudContext ctx) {
        return "";
    }

    @Override
    public int width(HudContext ctx) {
        double w = 34;
        if (showDegrees.get()) w += ctx.textWidth(pitchText(ctx)) * 0.75f + 2;
        if (showMarker.get()) w += ctx.textWidth(MARKER) / 2.0 + 5;
        return (int) w;
    }

    @Override
    public int height(HudContext ctx) {
        return STRIP_HEIGHT;
    }

    @Override
    public void render(Canvas c, HudContext ctx) {
        LocalClientPlayerEntity player = ctx.player();
        float pitch = player == null || ctx.editing() ? 0.0f : (player.pitch % 360 + 360) % 360;

        float hudX = 0;
        if (showDegrees.get()) {
            String text = pitchText(ctx);
            c.push();
            c.translate(hudX, (STRIP_HEIGHT - ctx.lineHeight()) / 2.0f);
            c.scale(0.75f, 0.75f);
            c.text(text, 0, 0, textColor(), shadow.get());
            c.pop();
            hudX += ctx.textWidth(text) * 0.75f + 2;
        }

        if (showMarker.get()) {
            c.push();
            c.translate(hudX, (STRIP_HEIGHT - ctx.lineHeight()) / 2.0f);
            c.scale(0.5f, 1.0f);
            c.text(MARKER, 0, 0, textColor(), shadow.get());
            c.pop();
            hudX += ctx.textWidth(MARKER) / 2.0f + 5;
        }

        drawIntermediate(c, ctx, -165, pitch, hudX);
        drawIntermediate(c, ctx, -150, pitch, hudX);
        for (int angle = -135; angle <= 135; angle += 45) {
            drawPitchPoint(c, ctx, angle, pitch, hudX);
            drawIntermediate(c, ctx, angle + 15, pitch, hudX);
            drawIntermediate(c, ctx, angle + 30, pitch, hudX);
        }
    }

    private void drawPitchPoint(Canvas c, HudContext ctx, int angle, float pitch, float x) {
        String angleStr = String.valueOf(angle);
        float angleDifference = ((-angle) - pitch + 540) % 360 - 180;
        if (Math.abs(angleDifference) > 120) return;

        float scaleFactor = 1.25f;
        float angleScale = 0.75f;
        float positionY = (STRIP_HEIGHT / 2.0f) + angleDifference * (STRIP_HEIGHT / 180.0f);
        float pointWidth = ctx.textWidth(TICK) * scaleFactor;
        float angleHeight = ctx.lineHeight() * angleScale;

        c.push();
        c.translate(x + 14, positionY - angleHeight / 2.0f);
        c.scale(angleScale, angleScale);
        c.text(angleStr, 0, 0, faded(positionY), shadow.get());
        c.pop();

        c.push();
        c.translate(x + 9, positionY - pointWidth / 2.0f);
        c.scale(scaleFactor, scaleFactor);
        GlStateManager.rotatef(90, 0, 0, 1);
        c.text(TICK, 0, 0, faded(positionY), shadow.get());
        c.pop();
    }

    private void drawIntermediate(Canvas c, HudContext ctx, int angle, float pitch, float x) {
        float angleDifference = ((-angle) - pitch + 540) % 360 - 180;
        if (Math.abs(angleDifference) > 120) return;

        float scaleFactor = 0.75f;
        float positionY = (STRIP_HEIGHT / 2.0f) + angleDifference * (STRIP_HEIGHT / 180.0f);
        float pointWidth = ctx.textWidth(TICK) * scaleFactor;

        c.push();
        c.translate(x + 5.6f, positionY - pointWidth / 2.0f);
        c.scale(scaleFactor, scaleFactor);
        GlStateManager.rotatef(90, 0, 0, 1);
        c.text(TICK, 0, 0, faded(positionY), shadow.get());
        c.pop();
    }

    /** Ticks fade out towards the ends of the strip; past them alpha is 0 and Canvas skips the text. */
    private int faded(float centerY) {
        double distanceFromCenter = Math.abs(centerY - STRIP_HEIGHT / 2.0);
        int alpha = 0xFF;
        if (distanceFromCenter > STRIP_HEIGHT / 4.0) {
            alpha = Math.max(0xFF - (int) ((distanceFromCenter - STRIP_HEIGHT / 4.0) / (STRIP_HEIGHT / 4.0) * 0xFF), 0);
        }
        return alpha << 24 | textColor() & 0xFFFFFF;
    }
}
