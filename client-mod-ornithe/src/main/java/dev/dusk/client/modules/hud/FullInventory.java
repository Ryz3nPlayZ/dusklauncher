package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;

/**
 * Flex-HUD's full-inventory warning, with a chime when it fills up. 1.8.9 has
 * no armour-equip sound, so the horse's leather saddle sound stands in.
 */
public class FullInventory extends TextHud {
    private static final Identifier CHIME = new Identifier("mob.horse.leather");

    private final BoolSetting playSound = add(new BoolSetting("playSound", "Play a sound", true));

    private boolean full;

    public FullInventory() {
        super("fullinventory", "Full Inventory", "Warns you when every inventory slot is taken.", 0xFFFF0000);
        setPosition(150, 159);
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            full = false;
            return;
        }

        for (ItemStack stack : mc.player.inventory.items) {
            if (stack == null) {
                full = false;
                return;
            }
        }

        if (!full && playSound.get()) {
            mc.getSoundManager().play(SimpleSoundInstance.of(CHIME, 2.0f));
        }
        full = true;
    }

    @Override
    protected String text(HudContext ctx) {
        return full ? "Inventory full !" : null;
    }

    @Override
    protected String sample() {
        return "Inventory full !";
    }
}
