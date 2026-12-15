package dev.dusk.client.gui;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.entity.Entities;
import net.minecraft.entity.living.mob.ambient.AmbientMobEntity;
import net.minecraft.entity.living.mob.monster.Monster;
import net.minecraft.entity.living.mob.passive.animal.AnimalEntity;
import net.minecraft.entity.living.mob.water.WaterMobEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.resource.Identifier;
import net.minecraft.stat.PlayerStats;
import net.minecraft.stat.Stat;
import net.minecraft.stat.Stats;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Stats page's rows on 1.8.9, in the shape the modern DuskStatsScreen.pageRows
 * hands Dusk+: {name, id, mod, kind, int[] values, shown, is block, icon item id}.
 * 1.8.9 keeps no per-item picked-up or dropped counts, so those two stay 0, and
 * only mobs with a spawn egg have kill stats at all.
 */
final class StatRows {
    private static final int GENERAL = 0, ITEMS = 1;
    private static final long REQUEST_MS = 10_000;
    private static long requestedAt;

    private StatRows() {}

    static List<Object[]> rows(int t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || t < 0 || t > 2) return Collections.emptyList();
        long now = System.currentTimeMillis();
        ClientPlayNetworkHandler conn = mc.getNetworkHandler();
        if (now - requestedAt > REQUEST_MS && conn != null) {
            requestedAt = now;
            conn.sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Status.REQUEST_STATS));
        }
        PlayerStats st = mc.player.getStats();
        List<Object[]> out = new ArrayList<>();
        if (t == GENERAL) {
            for (Stat s : Stats.GENERAL) {
                int v = st.get(s);
                out.add(new Object[]{s.getDecoratedName().getString(), s.key, "Minecraft", generalKind(s.key),
                        new int[]{v}, s.format(v), false, ""});
            }
        } else if (t == ITEMS) {
            for (Item item : Item.REGISTRY) {
                int raw = Item.REGISTRY.getId(item);
                Block block = Block.byItem(item);
                int blockId = block == null ? 0 : Block.getId(block);
                boolean isBlock = blockId > 0;
                int[] v = {isBlock ? get(st, Stats.BLOCKS_MINED, blockId) : 0, get(st, Stats.ITEMS_CRAFTED, raw),
                        get(st, Stats.ITEMS_USED, raw), get(st, Stats.ITEMS_BROKEN, raw), 0, 0};
                String id = String.valueOf(Item.REGISTRY.getKey(item));
                out.add(new Object[]{new ItemStack(item).getHoverName(), id, "Minecraft", isBlock ? "Blocks" : "Items",
                        v, "", isBlock, id});
            }
        } else {
            for (Entities.SpawnEggData egg : Entities.SPAWN_EGG_DATA.values()) {
                String key = Entities.getKey(egg.id);
                if (key == null) continue;
                int[] v = {st.get(egg.killEntityStat), st.get(egg.entityKilledByStat)};
                out.add(new Object[]{I18n.translate("entity." + key + ".name"), "minecraft:" + key, "Minecraft",
                        mobKind(Entities.getType(egg.id)), v, "", false, "minecraft:spawn_egg"});
            }
        }
        return out;
    }

    private static int get(PlayerStats st, Stat[] stats, int i) {
        return i >= 0 && i < stats.length && stats[i] != null ? st.get(stats[i]) : 0;
    }

    private static String generalKind(String key) {
        String k = key.toLowerCase();
        if (k.endsWith("onecm")) return "Distance";
        if (k.contains("time") || k.contains("minutes") || k.contains("since")) return "Time";
        if (k.contains("damage")) return "Damage";
        if (k.contains("interact") || k.contains("open") || k.contains("inspect")) return "Interactions";
        return "Other";
    }

    private static String mobKind(@Nullable Class<?> type) {
        if (type == null) return "Other";
        if (Monster.class.isAssignableFrom(type)) return "Hostile";
        if (AnimalEntity.class.isAssignableFrom(type)) return "Animals";
        if (WaterMobEntity.class.isAssignableFrom(type)) return "Water";
        if (AmbientMobEntity.class.isAssignableFrom(type)) return "Ambient";
        return "Other";
    }

    /** An item's flat picture as PNG bytes: its particle sprite, the first frame if animated; null if none. */
    static byte @Nullable [] icon(String itemId) {
        try {
            Item item = Item.REGISTRY.get(new Identifier(itemId));
            if (item == null) return null;
            Minecraft mc = Minecraft.getInstance();
            TextureAtlasSprite sprite = mc.getItemRenderer().getModelShaper().getParticleIcon(item);
            if (sprite == null) return null;
            Identifier name = new Identifier(sprite.getName());
            Identifier png = new Identifier(name.getNamespace(), "textures/" + name.getPath() + ".png");
            BufferedImage img;
            try (InputStream in = mc.getResourceManager().getResource(png).asStream()) {
                img = ImageIO.read(in);
            }
            if (img == null) return null;
            if (img.getHeight() > img.getWidth()) img = img.getSubimage(0, 0, img.getWidth(), img.getWidth());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            return null; // a missing texture just leaves the slot blank
        }
    }
}
