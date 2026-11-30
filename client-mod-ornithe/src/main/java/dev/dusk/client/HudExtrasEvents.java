package dev.dusk.client;

import dev.dusk.client.modules.hud.ItemPickups;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;

/** Game events the extra HUD elements listen to, called from their mixins on the client thread. */
public final class HudExtrasEvents {
    private HudExtrasEvents() {}

    /**
     * The server says {@code collectorId} picked up entity {@code itemId}. 1.8.9 only
     * sends this once the whole stack is taken, so the item entity's stack is the amount.
     */
    public static void onEntityPickup(int itemId, int collectorId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.world == null || collectorId != mc.player.getNetworkId()) return;
        if (ItemPickups.active() == null) return;
        Entity e = mc.world.getEntity(itemId);
        if (e instanceof ItemEntity) {
            ItemPickups.picked(((ItemEntity) e).getItem(), ((ItemEntity) e).getItem().size);
        }
    }
}
