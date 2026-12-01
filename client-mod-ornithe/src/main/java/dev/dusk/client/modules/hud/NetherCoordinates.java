package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;

/** Flex-HUD's Nether Coordinates: where you would land through a portal, "Nether: 12 -40". */
public class NetherCoordinates extends TextHud {
    private final BoolSetting onlyOverworld = add(new BoolSetting("onlyWhenInOverworld", "Only in the Overworld", false));

    public NetherCoordinates() {
        super("nethercoords", "Nether Coordinates", "Overworld <-> Nether converted coordinates.");
        setPosition(5, 49);
    }

    @Override
    protected String text(HudContext ctx) {
        LocalClientPlayerEntity p = ctx.player();
        ClientWorld level = ctx.level();
        if (p == null || level == null) return null;
        int dimension = level.dimension.getId();
        if (dimension == 0) {
            return "Nether: " + (int) Math.floor(p.x / 8) + " " + (int) Math.floor(p.z / 8);
        }
        if (dimension == -1 && !onlyOverworld.get()) {
            return "Overworld: " + (int) Math.floor(p.x * 8) + " " + (int) Math.floor(p.z * 8);
        }
        return null;
    }

    @Override
    protected String sample() {
        return "Nether: 1 -6";
    }
}
