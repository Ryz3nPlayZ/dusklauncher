package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.Fmt;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;

/** How much head room you have: the gap to the nearest solid block straight above you. */
public class BlockAbove extends TextHud {
    private final IntSetting range = add(new IntSetting("range", "Check up to", 10, 1, 64, 1, " blocks"));

    public BlockAbove() {
        super("blockabove", "Block Above", "The distance to the nearest solid block over your head.");
        setPosition(5, 126);
    }

    @Override
    protected String text(HudContext ctx) {
        LocalClientPlayerEntity p = ctx.player();
        ClientWorld world = ctx.level();
        if (p == null || world == null) return null;
        double head = p.y + p.height;
        int x = (int) Math.floor(p.x), z = (int) Math.floor(p.z);
        for (int y = (int) Math.floor(head), top = (int) Math.floor(head) + range.get(); y <= top; y++) {
            if (world.getBlockState(new BlockPos(x, y, z)).getBlock().getMaterial().blocksMovement()) {
                return "Block above: " + Fmt.fixed(Math.max(0, y - head), 1);
            }
        }
        return null;
    }

    @Override
    protected String sample() { return "Block above: 3.2"; }
}
