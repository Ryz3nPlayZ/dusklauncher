package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.Fmt;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.world.HitResult;

/** Flex-HUD's Distance: how far the block under your crosshair is, out to render distance. */
public class Distance extends TextHud {
    private final IntSetting digits = add(new IntSetting("digits", "Decimals", 0, 0, 4));

    public Distance() {
        super("distance", "Distance", "Distance to the block under your crosshair, out to your render distance.");
        setPosition(150, 148);
    }

    @Override
    protected String text(HudContext ctx) {
        Minecraft mc = ctx.mc();
        Entity camera = mc.getCamera();
        if (camera == null || mc.player == null) return null;
        // vanilla's crosshair target stops at reach, so cast again out to render distance
        HitResult hit = camera.rayTrace(mc.options.viewDistance * 16, ctx.partialTick());
        if (hit == null || hit.type == HitResult.Type.MISS) return "[∞]";
        if (hit.type != HitResult.Type.BLOCK) return null;
        return "[" + Fmt.fixed(hit.facePos.distanceTo(camera.getEyePosition(ctx.partialTick())), digits.get()) + "]";
    }

    @Override
    protected String sample() {
        return "[" + Fmt.fixed(20.0, digits.get()) + "]";
    }
}
