package dev.dusk.client.render;

import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * The minimap's terrain: one 256×256 texture that wraps around the world
 * (block x,z lands on texel x&255, z&255), filled a few chunks per tick with
 * the vanilla map colours and shading (FilledMapItem's height and water-depth
 * rules, written fresh). Underground and in the Nether each column starts at
 * the player's head instead of the top of the world.
 */
public final class MinimapTiles {
    public static final int SIZE = 256;
    private static final int CHUNKS = SIZE / 16;
    /** Chunks out from the player that are kept baked; 15 across still fits the 16-chunk texture without two sharing a slot. */
    private static final int MAX_RADIUS = 7;
    private static final int BAKES_PER_TICK = 6, REFRESHES_PER_TICK = 2;
    private static final long NONE = Long.MIN_VALUE;
    /** Generation of a slot cleared because its chunk wasn't loaded yet. */
    private static final int STALE = Integer.MIN_VALUE;

    /** Chunk offsets nearest first, packed dx<<16 | dz&0xFFFF; RING_END[r] = how many lie within radius r. */
    private static final int[] ORDER;
    private static final int[] RING_END = new int[MAX_RADIUS + 1];

    static {
        int side = MAX_RADIUS * 2 + 1;
        Integer[] all = new Integer[side * side];
        int n = 0;
        for (int dx = -MAX_RADIUS; dx <= MAX_RADIUS; dx++)
            for (int dz = -MAX_RADIUS; dz <= MAX_RADIUS; dz++) all[n++] = dx << 16 | dz & 0xFFFF;
        Arrays.sort(all, (a, b) -> Integer.compare(ring(a), ring(b)) != 0 ? Integer.compare(ring(a), ring(b))
                : Integer.compare(dist2(a), dist2(b)));
        ORDER = new int[n];
        for (int i = 0; i < n; i++) {
            ORDER[i] = all[i];
            RING_END[ring(all[i])] = i + 1;
        }
    }

    private static int ring(int packed) { return Math.max(Math.abs(packed >> 16), Math.abs((short) packed)); }
    private static int dist2(int packed) { int x = packed >> 16, z = (short) packed; return x * x + z * z; }

    private final long[] owner = new long[CHUNKS * CHUNKS];
    private final int[] gen = new int[CHUNKS * CHUNKS];
    private final int[] pixels = new int[16 * 16];
    private final int[] northHeights = new int[16];
    private final IntBuffer upload = BufferUtils.createIntBuffer(16 * 16);
    private int texture = -1;
    private int sweep, slice = -1;
    private World world;

    // the last column() result, kept in fields so baking allocates nothing
    private int colY, colDepth;
    private MapColor colColor;
    private boolean colWall;

    public int texture() { return texture; }

    public void close() {
        if (texture != -1) TextureUtil.deleteTextures(texture);
        texture = -1;
        world = null;
    }

    public void tick(World world, Entity player, int rangeBlocks) {
        if (texture == -1) create();
        if (world != this.world) {
            this.world = world;
            Arrays.fill(owner, NONE);
        }
        int pcx = MathHelper.floor(player.x) >> 4, pcz = MathHelper.floor(player.z) >> 4;
        int want = sliceY(world, player);
        // a jump or a one-block step shouldn't re-bake the whole cave map
        if (want < 0 || slice < 0 || player.onGround || Math.abs(want - slice) > 1) slice = want;
        int count = RING_END[Math.min(MAX_RADIUS, rangeBlocks / 32 + 2)];

        int budget = BAKES_PER_TICK;
        for (int i = 0; i < count; i++) {
            int cx = pcx + (ORDER[i] >> 16), cz = pcz + (short) ORDER[i];
            int slot = (cx & (CHUNKS - 1)) * CHUNKS + (cz & (CHUNKS - 1));
            long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
            boolean placed = owner[slot] == key;
            if (placed && gen[slot] == slice) continue;
            WorldChunk chunk = world.getChunkAt(cx, cz);
            if (!chunk.isEmpty() && budget > 0) {
                bake(world, chunk, slice);
                owner[slot] = key;
                gen[slot] = slice;
                budget--;
            } else if (!placed) {
                // a different chunk's terrain sits in this slot: blank it until this one bakes
                Arrays.fill(pixels, 0);
                send(cx, cz);
                owner[slot] = key;
                gen[slot] = STALE;
            }
        }

        // block changes show up through a slow re-bake of what's already on the map
        for (int k = 0; k < REFRESHES_PER_TICK; k++) {
            sweep = (sweep + 1) % count;
            int cx = pcx + (ORDER[sweep] >> 16), cz = pcz + (short) ORDER[sweep];
            int slot = (cx & (CHUNKS - 1)) * CHUNKS + (cz & (CHUNKS - 1));
            if (owner[slot] != ((long) cx << 32 | cz & 0xFFFFFFFFL) || gen[slot] != slice) continue;
            WorldChunk chunk = world.getChunkAt(cx, cz);
            if (!chunk.isEmpty()) bake(world, chunk, slice);
        }
    }

    /** -1 for the surface; otherwise the head-height Y the map is cut at (Nether, or no sky above you). */
    private static int sliceY(World world, Entity player) {
        int x = MathHelper.floor(player.x), y = MathHelper.floor(player.y) + 1, z = MathHelper.floor(player.z);
        if (world.dimension.hasNoSky()) return Math.max(1, Math.min(255, y));
        if (y < 0 || y > 255) return -1;
        WorldChunk chunk = world.getChunkAt(x >> 4, z >> 4);
        if (chunk.isEmpty()) return -1;
        WorldChunkSection section = chunk.getSections()[y >> 4];
        return section != null && section.getSkyLight(x & 15, y & 15, z & 15) == 0 ? y : -1;
    }

    private void bake(World world, WorldChunk chunk, int slice) {
        WorldChunk north = world.getChunkAt(chunk.chunkX, chunk.chunkZ - 1);
        for (int x = 0; x < 16; x++) {
            if (north.isEmpty()) column(chunk, x, 0, slice);
            else column(north, x, 15, slice);
            northHeights[x] = colY;
        }
        int baseX = chunk.chunkX << 4, baseZ = chunk.chunkZ << 4;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                column(chunk, x, z, slice);
                int odd = (baseX + x + baseZ + z) & 1;
                int pixel;
                if (colColor == MapColor.AIR) {
                    pixel = 0;
                } else if (colWall) {
                    pixel = colColor.getColor(3);
                } else if (colColor == MapColor.WATER) {
                    double d = colDepth * 0.1 + odd * 0.2;
                    pixel = colColor.getColor(d < 0.5 ? 2 : d > 0.9 ? 0 : 1);
                } else {
                    double d = (colY - northHeights[x]) + (odd - 0.5) * 0.4;
                    pixel = colColor.getColor(d > 0.6 ? 2 : d < -0.6 ? 0 : 1);
                }
                pixels[z * 16 + x] = pixel;
                northHeights[x] = colY;
            }
        }
        send(chunk.chunkX, chunk.chunkZ);
    }

    /** Fills colY/colColor/colDepth/colWall for one column, the way a vanilla map reads it. */
    private void column(WorldChunk chunk, int x, int z, int slice) {
        WorldChunkSection[] sections = chunk.getSections();
        colDepth = 0;
        colWall = false;
        int y;
        if (slice < 0) {
            y = Math.min(255, chunk.getHeight(x, z));
        } else {
            y = slice;
            MapColor at = colorAt(sections, x, y, z);
            if (at != MapColor.AIR) {
                colWall = true;
                colY = y;
                colColor = at;
                return;
            }
        }
        MapColor color = colorAt(sections, x, y, z);
        while (color == MapColor.AIR && y > 0) color = colorAt(sections, x, --y, z);
        colY = y;
        colColor = color;
        if (y > 0 && isLiquid(sections, x, y, z)) {
            int below = y;
            do {
                colDepth++;
                below--;
            } while (below > 0 && isLiquid(sections, x, below, z));
        }
    }

    private static MapColor colorAt(WorldChunkSection[] sections, int x, int y, int z) {
        WorldChunkSection s = sections[y >> 4];
        if (s == null) return MapColor.AIR;
        BlockState state = s.getBlockState(x, y & 15, z);
        Block block = state.getBlock();
        MapColor c = block.getMapColor(state);
        return c == null ? MapColor.AIR : c;
    }

    private static boolean isLiquid(WorldChunkSection[] sections, int x, int y, int z) {
        WorldChunkSection s = sections[y >> 4];
        return s != null && s.getBlock(x, y & 15, z).getMaterial().isLiquid();
    }

    private void create() {
        texture = TextureUtil.genTextures();
        TextureUtil.prepare(texture, SIZE, SIZE);
        GlStateManager.bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        IntBuffer blank = BufferUtils.createIntBuffer(SIZE * SIZE);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, SIZE, SIZE, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, blank);
    }

    private void send(int cx, int cz) {
        upload.clear();
        upload.put(pixels).flip();
        GlStateManager.bindTexture(texture);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, (cx & (CHUNKS - 1)) * 16, (cz & (CHUNKS - 1)) * 16, 16, 16,
                GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, upload);
    }
}
