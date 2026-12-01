package dev.dusk.client.modules.misc;

import dev.dusk.client.mixin.InventorySlotAccessor;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.KeySetting;
import dev.dusk.client.module.setting.TextSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.living.player.PlayerInventory;
import net.minecraft.inventory.slot.InventorySlot;
import org.lwjgl.input.Keyboard;

import java.util.BitSet;

/**
 * Slot locking, the inventory-mod staple: hover a slot of your own inventory
 * and press the lock key, and that slot can no longer be clicked, shift-clicked,
 * swapped with a number key or dropped with Q, so a sword or pearls cannot be
 * thrown or moved by accident. Purely client-side: it only holds back your
 * own clicks, it never sends any.
 */
public class SlotLock extends Module {
    public static final int OUTLINE = 0xFFFF5555, TINT = 0x30FF5555;
    private static SlotLock instance;

    private final KeySetting key = add(new KeySetting("slotlock", "Lock key (hover a slot)", Keyboard.KEY_K));
    /** Locked inventory indices (0–8 hotbar, 9–35 main, 36–39 armour), comma-separated. */
    private final TextSetting locked = add(new TextSetting("locked", "Locked slots", "", 160));

    private String parsedFrom;
    private final BitSet slots = new BitSet(40);
    private boolean keyWasDown;

    public SlotLock() {
        super("slotlock", "Slot Lock", Category.MISC,
                "Hover a slot in your inventory and press K: it can't be moved or dropped until you unlock it.");
        instance = this;
    }

    public static SlotLock active() {
        SlotLock m = instance;
        return m != null && m.enabled() ? m : null;
    }

    private BitSet slots() {
        String raw = locked.get();
        if (!raw.equals(parsedFrom)) {
            parsedFrom = raw;
            slots.clear();
            for (String part : raw.split(",")) {
                try {
                    int i = Integer.parseInt(part.trim());
                    if (i >= 0 && i < 40) slots.set(i);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return slots;
    }

    public boolean isLocked(int inventoryIndex) {
        return inventoryIndex >= 0 && slots().get(inventoryIndex);
    }

    /** Whether {@code slot} is one of your own inventory's locked slots. */
    public boolean isLocked(InventorySlot slot) {
        return slot != null && slot.inventory instanceof PlayerInventory && isLocked(index(slot));
    }

    private static int index(InventorySlot slot) {
        return ((InventorySlotAccessor) slot).dusk$inventoryIndex();
    }

    private void toggle(int index) {
        BitSet s = slots();
        s.flip(index);
        StringBuilder out = new StringBuilder();
        for (int i = s.nextSetBit(0); i >= 0; i = s.nextSetBit(i + 1)) {
            if (out.length() > 0) out.append(',');
            out.append(i);
        }
        locked.set(out.toString());
        parsedFrom = locked.get();
        if (dev.dusk.client.DuskClient.modules() != null) dev.dusk.client.DuskClient.modules().saveConfig();
    }

    /**
     * Whether a container click must be held back: any click on a locked slot,
     * or a number-key swap (action 2, button = hotbar slot) that would pull a
     * locked hotbar slot along.
     */
    public static boolean blocks(InventorySlot slot, int button, int action) {
        SlotLock m = active();
        if (m == null) return false;
        if (m.isLocked(slot)) return true;
        return action == 2 && m.isLocked(button);
    }

    /** Q on a locked hotbar slot. */
    public static boolean blocksDrop(PlayerEntity player) {
        SlotLock m = active();
        return m != null && m.isLocked(player.inventory.selectedSlot);
    }

    /** Polled every frame a container screen draws: the lock key toggles the hovered slot. */
    public static void poll(InventorySlot hovered) {
        SlotLock m = active();
        if (m == null) return;
        boolean down = m.key.held();
        if (down && !m.keyWasDown && hovered != null && hovered.inventory instanceof PlayerInventory
                && Minecraft.getInstance().player != null) {
            int i = index(hovered);
            if (i >= 0 && i < 40) m.toggle(i);
        }
        m.keyWasDown = down;
    }
}
