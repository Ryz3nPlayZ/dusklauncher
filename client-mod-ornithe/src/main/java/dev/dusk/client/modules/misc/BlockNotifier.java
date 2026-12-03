package dev.dusk.client.modules.misc;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.util.HypixelLocation;
import dev.dusk.client.util.NotifySounds;
import net.minecraft.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldSettings;

/**
 * Two warning sounds a second apart when the block stack in your hand runs
 * low in a Hypixel game, so you stop bridging before you run out.
 * HyBedWars' Block Notifier (GPL-3.0, TomekoYT).
 */
public class BlockNotifier extends Module {
    private final IntSetting below = add(new IntSetting("blocks", "Warn at", 10, 4, 20, 1, " blocks"), "Notifier");
    private final ChoiceSetting sound = add(new ChoiceSetting("sound", "Sound", NotifySounds.NAMES[0], NotifySounds.NAMES), "Notifier");
    private final BoolSetting survivalOnly = add(new BoolSetting("survivalOnly", "Only in survival", true), "Notifier");

    private int ticks = -1;

    public BlockNotifier() {
        super("blocknotifier", "Block Notifier", Category.MISC,
                "Plays a sound when the blocks in your hand run low in a Hypixel game.");
    }

    @Override
    public void tick() {
        if (!lowOnBlocks()) {
            ticks = -1;
            return;
        }
        ticks++;
        if (ticks == 0 || ticks == 20) NotifySounds.play(sound.index());
        // the pair repeats every two seconds while you stay low
        if (ticks > 40) ticks = -1;
    }

    private boolean lowOnBlocks() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !HypixelLocation.inGame()) return false;
        String type = HypixelLocation.type();
        if ("BUILDBATTLE".equals(type) || "HOUSING".equals(type) || "SKYBLOCK".equals(type)) return false;
        if (survivalOnly.get() && mc.interactionManager != null) {
            WorldSettings.GameMode mode = mc.interactionManager.getGameMode();
            if (mode != WorldSettings.GameMode.SURVIVAL && mode != WorldSettings.GameMode.ADVENTURE) return false;
        }
        ItemStack held = mc.player.getItemInHand();
        if (held == null || !(held.getItem() instanceof BlockItem)) return false;
        if (((BlockItem) held.getItem()).getBlock() == Blocks.TNT) return false;
        return held.size > 4 && held.size <= below.get();
    }
}
