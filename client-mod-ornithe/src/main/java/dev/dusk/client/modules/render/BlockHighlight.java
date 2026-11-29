package dev.dusk.client.modules.render;

import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ColorSetting;
import dev.dusk.client.module.setting.IntSetting;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.HitResult;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

/**
 * Block Highlight, simplified from CBH's option list (behaviour only): the
 * box around the block you're looking at gets a colour and width of its own,
 * and can be filled in. The full CBH shape picking and per-face pages are a
 * modern-build thing; one box covers what bedwars wants (placing bridges and
 * clutching without the black wireframe fighting your crosshair).
 */
public class BlockHighlight extends Module {
    private static BlockHighlight instance;

    private final ColorSetting outlineColor = add(new ColorSetting("outlineColor", "Outline colour", 0xFF00C8FF), "Outline");
    private final IntSetting width = add(new IntSetting("lineWidth", "Outline width", 100, 10, 300, 10, "%"), "Outline");
    private final BoolSetting fill = add(new BoolSetting("fill", "Fill", false), "Fill");
    private final ColorSetting fillColor = add(new ColorSetting("fillColor", "Fill colour", 0x3300C8FF), "Fill");
    private final BoolSetting throughWalls = add(new BoolSetting("throughWalls", "See through walls", false), "Outline");

    public BlockHighlight() {
        super("blockhighlight", "Block Highlight", Category.RENDER,
                "Recolours and widens the box around the block you're looking at.");
        instance = this;
    }

    public static boolean active() {
        BlockHighlight m = instance;
        return m != null && m.enabled();
    }

    /**
     * Draws the selection box vanilla would have, in our colour. Called in
     * place of GuiIngame's drawSelectionBox, in its GL state.
     */
    public static void draw(World world, PlayerEntity player, HitResult hit, float partialTicks) {
        BlockHighlight m = instance;
        if (m == null) return;
        BlockPos pos = hit.getPos();
        Block block = world.getBlockState(pos).getBlock();
        if (block.getMaterial() == Material.AIR || !world.getWorldBorder().contains(pos)) return;
        block.updateShape(world, pos);
        double x = player.prevX + (player.x - player.prevX) * partialTicks;
        double y = player.prevY + (player.y - player.prevY) * partialTicks;
        double z = player.prevZ + (player.z - player.prevZ) * partialTicks;
        net.minecraft.util.math.Box box = block.getOutlineShape(world, pos)
                .grown(0.0020000000949949026D, 0.0020000000949949026D, 0.0020000000949949026D)
                .moved(-x, -y, -z);

        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture();
        GlStateManager.depthMask(false);
        if (m.throughWalls.get()) GlStateManager.disableDepthTest();

        if (m.fill.get() && (m.fillColor.argb() >>> 24) > 0) {
            Tesselator tessellator = Tesselator.getInstance();
            BufferBuilder wr = tessellator.getBuffer();
            GlStateManager.color4f(((m.fillColor.argb() >> 16) & 0xFF) / 255f,
                    ((m.fillColor.argb() >> 8) & 0xFF) / 255f,
                    (m.fillColor.argb() & 0xFF) / 255f,
                    (m.fillColor.argb() >>> 24) / 255f);
            wr.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION);
            // bottom / top
            wr.vertex(box.minX, box.minY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.minY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.minY, box.maxZ).nextVertex();
            wr.vertex(box.minX, box.minY, box.maxZ).nextVertex();
            wr.vertex(box.minX, box.maxY, box.maxZ).nextVertex();
            wr.vertex(box.maxX, box.maxY, box.maxZ).nextVertex();
            wr.vertex(box.maxX, box.maxY, box.minZ).nextVertex();
            wr.vertex(box.minX, box.maxY, box.minZ).nextVertex();
            // sides
            wr.vertex(box.minX, box.minY, box.minZ).nextVertex();
            wr.vertex(box.minX, box.maxY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.maxY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.minY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.minY, box.maxZ).nextVertex();
            wr.vertex(box.maxX, box.maxY, box.maxZ).nextVertex();
            wr.vertex(box.minX, box.maxY, box.maxZ).nextVertex();
            wr.vertex(box.minX, box.minY, box.maxZ).nextVertex();
            wr.vertex(box.minX, box.minY, box.minZ).nextVertex();
            wr.vertex(box.minX, box.minY, box.maxZ).nextVertex();
            wr.vertex(box.minX, box.maxY, box.maxZ).nextVertex();
            wr.vertex(box.minX, box.maxY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.minY, box.maxZ).nextVertex();
            wr.vertex(box.maxX, box.minY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.maxY, box.minZ).nextVertex();
            wr.vertex(box.maxX, box.maxY, box.maxZ).nextVertex();
            tessellator.end();
        }

        int argb = m.outlineColor.argb();
        GL11.glLineWidth(2.0f * m.width.get() / 100f);
        GlStateManager.color4f(((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f,
                (argb & 0xFF) / 255f, (argb >>> 24) / 255f);
        net.minecraft.client.render.world.WorldRenderer.renderOutlineShape(box);

        if (m.throughWalls.get()) GlStateManager.enableDepthTest();
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
    }
}
