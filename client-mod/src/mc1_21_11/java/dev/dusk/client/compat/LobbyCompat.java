package dev.dusk.client.compat;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.CubeMapTexture;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The lobby's world backdrop on 1.21.8+: vanilla's panorama capture writes the
 * six faces, and a cube-map texture read from those files replaces the title
 * panorama's while the lobby is up.
 */
public final class LobbyCompat {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("duskclient", "lobby/world_panorama");
    /** the faces in the order vanilla's cube map stacks them */
    private static final int[] ORDER = {1, 3, 5, 4, 0, 2};
    /** set around our own capture so the mixin shrinks it */
    public static volatile boolean capturing;
    /** the lobby is drawing the world backdrop this frame: the cube map swaps its texture */
    public static volatile boolean showing;
    private static volatile boolean loaded;
    private static long loadedStamp;

    private LobbyCompat() {}

    public static boolean backdropSupported() {
        return true;
    }

    public static void capture(Minecraft mc, Path dir) {
        capturing = true;
        try {
            mc.grabPanoramixScreenshot(dir.toFile());
        } finally {
            capturing = false;
        }
    }

    /** newest face's mtime, or 0 when any face is missing */
    public static long stamp(Path dir) {
        long newest = 0;
        for (int i = 0; i < 6; i++) {
            Path f = dir.resolve("screenshots/panorama_" + i + ".png");
            try {
                if (!Files.isRegularFile(f)) return 0;
                newest = Math.max(newest, Files.getLastModifiedTime(f).toMillis());
            } catch (IOException e) {
                return 0;
            }
        }
        return newest;
    }

    /** (Re)loads the texture when the files changed; true once it holds a capture. */
    public static boolean refresh(Minecraft mc, Path dir) {
        long s = stamp(dir);
        if (s == 0) return loaded;
        if (loaded && s == loadedStamp) return true;
        // a capture still being written: the faces land within a second of each other
        if (System.currentTimeMillis() - s < 1500) return loaded;
        try {
            mc.getTextureManager().registerAndLoad(ID, new FileCube(dir));
            loaded = true;
            loadedStamp = s;
        } catch (Throwable t) {
            loaded = false;
        }
        return loaded;
    }

    public static boolean ready() {
        return loaded;
    }

    private static final class FileCube extends CubeMapTexture {
        private final Path dir;

        FileCube(Path dir) {
            super(ID);
            this.dir = dir;
        }

        @Override
        public TextureContents loadContents(ResourceManager resources) throws IOException {
            NativeImage out = null;
            int w = 0, h = 0;
            try {
                for (int k = 0; k < 6; k++) {
                    try (InputStream in = Files.newInputStream(dir.resolve("screenshots/panorama_" + ORDER[k] + ".png"));
                         NativeImage face = NativeImage.read(in)) {
                        if (out == null) {
                            w = face.getWidth();
                            h = face.getHeight();
                            out = new NativeImage(w, h * 6, false);
                        } else if (face.getWidth() != w || face.getHeight() != h) {
                            throw new IOException("Lobby panorama faces differ in size");
                        }
                        face.copyRect(out, 0, 0, 0, k * h, w, h, false, true);
                    }
                }
            } catch (IOException | RuntimeException e) {
                if (out != null) out.close();
                throw e;
            }
            return new TextureContents(out, new TextureMetadataSection(true, false, MipmapStrategy.MEAN, 0.0F));
        }
    }
}
