package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.Canvas;
import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.HudElement;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.resource.Identifier;
import net.minecraft.text.Text;
import net.minecraft.world.HitResult;

/**
 * Flex-HUD's sign reader: draws the sign you are looking at, face texture
 * and all, so you can read it from a distance. 1.8.9 signs are one-sided,
 * oak-only and undyed, so hanging, glow and wood types are dropped.
 */
public class SignReader extends HudElement {
    private static final Identifier TEXTURE = new Identifier("textures/entity/sign.png");
    private static final String[] PLACEHOLDER = {"", "Sign Reader", "", ""};
    private String[] lines;

    public SignReader() {
        super("signreader", "Sign Reader", "Shows the text of the sign you are looking at.");
        setPosition(80, 60);
    }

    @Override
    public void tick() {
        lines = collect();
    }

    @Override
    public boolean visible(HudContext ctx) {
        return ctx.player() != null && lines != null;
    }

    @Override
    public int width(HudContext ctx) { return 24 * 4; }

    @Override
    public int height(HudContext ctx) { return 12 * 4; }

    @Override
    public void render(Canvas c, HudContext ctx) {
        String[] d = lines != null ? lines : PLACEHOLDER;
        int w = width(ctx);
        // only the face of the 64x32 sign sheet, blown up to HUD size
        c.blit(TEXTURE, 0, 0, 8, 8, w, height(ctx), 256, 128);
        for (int i = 0; i < 4; i++) {
            int x = (w - ctx.font().getWidth(d[i])) / 2;
            c.text(d[i], x, 4 + 10 * i, 0xFF000000, false);
        }
    }

    private static String[] collect() {
        Minecraft mc = Minecraft.getInstance();
        HitResult hit = mc.crosshairTarget;
        if (mc.player == null || mc.world == null || hit == null || hit.type != HitResult.Type.BLOCK) return null;
        BlockEntity be = mc.world.getBlockEntity(hit.getPos());
        if (!(be instanceof SignBlockEntity sign)) return null;
        String[] out = new String[4];
        for (int i = 0; i < 4; i++) {
            Text t = sign.lines[i];
            out[i] = t == null ? "" : t.getFormattedString();
        }
        return out;
    }
}
