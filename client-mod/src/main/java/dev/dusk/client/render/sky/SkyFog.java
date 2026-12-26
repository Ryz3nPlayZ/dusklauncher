package dev.dusk.client.render.sky;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.function.UnaryOperator;
import javax.imageio.ImageIO;

/**
 * Fog colour taken from the custom sky itself: whatever the layers paint just
 * above the horizon in the direction you look, blended over vanilla's fog as
 * they are over vanilla's sky. No Minecraft types, so every version shares it.
 *
 * Check: {@code java -ea SkyFog.java}
 */
public final class SkyFog {
    private static final int TILE = 16, WIDTH = TILE * 3, HEIGHT = TILE * 2;

    private static final float[] FACES = cube();

    private SkyFog() {}

    /** A layer as last drawn; {@code toCube} turns a world direction into the layer's cube. */
    public record Drawn(int[] sheet, int blend, float alpha, UnaryOperator<float[]> toCube) {}

    /**
     * The vanilla fog colour (ARGB) with what these layers show around the
     * horizon, where the camera looks, blended over it.
     */
    public static int color(List<Drawn> drawn, int vanilla, float yaw) {
        if (drawn.isEmpty()) return vanilla;
        float[] sum = new float[3];
        // a spread of samples, so turning changes the colour gradually
        for (int step = -2; step <= 2; step++) {
            double rad = Math.toRadians(yaw + step * 18);
            float[] fog = {(vanilla >> 16 & 255) / 255f, (vanilla >> 8 & 255) / 255f, (vanilla & 255) / 255f};
            for (Drawn d : drawn) {
                float[] dir = d.toCube().apply(new float[] {(float) -Math.sin(rad), 0.08f, (float) Math.cos(rad)});
                blend(fog, sample(d.sheet(), FACES, dir[0], dir[1], dir[2]), d.blend(), d.alpha());
            }
            for (int c = 0; c < 3; c++) sum[c] += fog[c] / 5;
        }
        return vanilla & 0xFF000000 | Math.round(sum[0] * 255) << 16 | Math.round(sum[1] * 255) << 8 | Math.round(sum[2] * 255);
    }

    /** v turned about the axis, as glRotate turns it. */
    public static float[] rotate(float[] v, float x, float y, float z, float degrees) {
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        if (len == 0) return v;
        x /= len;
        y /= len;
        z /= len;
        float cos = (float) Math.cos(Math.toRadians(degrees)), sin = (float) Math.sin(Math.toRadians(degrees));
        float along = (x * v[0] + y * v[1] + z * v[2]) * (1 - cos);
        return new float[] {
                v[0] * cos + (y * v[2] - z * v[1]) * sin + x * along,
                v[1] * cos + (z * v[0] - x * v[2]) * sin + y * along,
                v[2] * cos + (x * v[1] - y * v[0]) * sin + z * along};
    }

    /** The sky cube as the engines draw it (OptiFine's face turns): 24 corners of x, y, z, u, v. */
    private static float[] cube() {
        float[][] corners = {{-1, -1, -1, 0, 0}, {-1, -1, 1, 0, .5f}, {1, -1, 1, 1 / 3f, .5f}, {1, -1, -1, 1 / 3f, 0}};
        float[] out = new float[120];
        int n = 0;
        for (int side = 0; side < 6; side++) {
            for (float[] c : corners) {
                float[] p = {c[0], c[1], c[2]};
                p = switch (side) {
                    case 0 -> rotate(rotate(p, 1, 0, 0, -90), 0, 0, 1, -90);
                    case 1 -> rotate(rotate(p, 1, 0, 0, 90), 0, 0, 1, -90);
                    case 2 -> rotate(p, 0, 0, 1, 90);
                    case 3 -> rotate(p, 0, 0, 1, 180);
                    case 4 -> rotate(p, 0, 0, 1, -90);
                    default -> p;
                };
                p = rotate(p, 1, 0, 0, 90);
                out[n++] = p[0];
                out[n++] = p[1];
                out[n++] = p[2];
                out[n++] = side % 3 / 3f + c[3];
                out[n++] = side / 3 / 2f + c[4];
            }
        }
        return out;
    }

    /** The 3×2 sky sheet shrunk to 16×16 a face, which is all a fog colour needs. */
    public static int[] shrink(InputStream in) throws IOException {
        BufferedImage image = ImageIO.read(in);
        if (image == null) return null;
        int[] out = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                // colour weighted by alpha, so clear pixels don't darken the average
                long a = 0, r = 0, g = 0, b = 0;
                for (int j = 0; j < 4; j++) {
                    for (int i = 0; i < 4; i++) {
                        int p = image.getRGB((int) ((x + (i + 0.5) / 4) / WIDTH * image.getWidth()),
                                (int) ((y + (j + 0.5) / 4) / HEIGHT * image.getHeight()));
                        int pa = p >>> 24;
                        a += pa;
                        r += (long) pa * (p >> 16 & 255);
                        g += (long) pa * (p >> 8 & 255);
                        b += (long) pa * (p & 255);
                    }
                }
                if (a > 0) out[y * WIDTH + x] = (int) (a / 16) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
            }
        }
        return out;
    }

    /**
     * The colour (r, g, b, a in 0..1) the sky cube shows in direction d.
     * {@code faces} is the cube as drawn: 24 corners of x, y, z, u, v.
     */
    static float[] sample(int[] sheet, float[] faces, float dx, float dy, float dz) {
        for (int f = 0; f < 6; f++) {
            int c = f * 20; // corners 0, 1 and 3 give the face's origin and both edges
            float e1x = faces[c + 5] - faces[c], e1y = faces[c + 6] - faces[c + 1], e1z = faces[c + 7] - faces[c + 2];
            float e2x = faces[c + 15] - faces[c], e2y = faces[c + 16] - faces[c + 1], e2z = faces[c + 17] - faces[c + 2];
            float mx = faces[c] + (e1x + e2x) / 2, my = faces[c + 1] + (e1y + e2y) / 2, mz = faces[c + 2] + (e1z + e2z) / 2;
            float facing = dx * mx + dy * my + dz * mz;
            float half = mx * mx + my * my + mz * mz;
            if (facing <= 0) continue;
            float t = half / facing;
            float px = dx * t - faces[c], py = dy * t - faces[c + 1], pz = dz * t - faces[c + 2];
            float s1 = (px * e1x + py * e1y + pz * e1z) / (e1x * e1x + e1y * e1y + e1z * e1z);
            float s2 = (px * e2x + py * e2y + pz * e2z) / (e2x * e2x + e2y * e2y + e2z * e2z);
            if (s1 < -1e-4f || s1 > 1.0001f || s2 < -1e-4f || s2 > 1.0001f) continue;
            float u = faces[c + 3] + s1 * (faces[c + 8] - faces[c + 3]) + s2 * (faces[c + 18] - faces[c + 3]);
            float v = faces[c + 4] + s1 * (faces[c + 9] - faces[c + 4]) + s2 * (faces[c + 19] - faces[c + 4]);
            int left = Math.round(Math.min(faces[c + 3], faces[c + 13]) * WIDTH);
            int top = Math.round(Math.min(faces[c + 4], faces[c + 14]) * HEIGHT);
            return bilinear(sheet, left, top, u * WIDTH - 0.5f, v * HEIGHT - 0.5f);
        }
        return new float[4];
    }

    /** Bilinear, held inside the face's own tile. */
    private static float[] bilinear(int[] sheet, int left, int top, float x, float y) {
        x = Math.max(left, Math.min(left + TILE - 1, x));
        y = Math.max(top, Math.min(top + TILE - 1, y));
        int x0 = (int) x, y0 = (int) y, x1 = Math.min(x0 + 1, left + TILE - 1), y1 = Math.min(y0 + 1, top + TILE - 1);
        float fx = x - x0, fy = y - y0;
        float[] out = new float[4];
        add(out, sheet[y0 * WIDTH + x0], (1 - fx) * (1 - fy));
        add(out, sheet[y0 * WIDTH + x1], fx * (1 - fy));
        add(out, sheet[y1 * WIDTH + x0], (1 - fx) * fy);
        add(out, sheet[y1 * WIDTH + x1], fx * fy);
        return out;
    }

    private static void add(float[] out, int argb, float weight) {
        out[0] += (argb >> 16 & 255) / 255f * weight;
        out[1] += (argb >> 8 & 255) / 255f * weight;
        out[2] += (argb & 255) / 255f * weight;
        out[3] += (argb >>> 24) / 255f * weight;
    }

    /**
     * One layer over the fog, the way its blend draws it over the sky (blend
     * numbers as CustomSkyEngine's). Subtract, dodge, burn and overlay are
     * effects rather than a sky, and leave the fog alone.
     */
    static void blend(float[] fog, float[] tex, int blend, float alpha) {
        float a = tex[3] * alpha;
        for (int i = 0; i < 3; i++) {
            float out = switch (blend) {
                case 0 -> fog[i] + (tex[i] - fog[i]) * a;                  // alpha
                case 1 -> fog[i] + tex[i] * a;                             // add
                case 3 -> fog[i] * (tex[i] * alpha + 1 - a);               // multiply
                case 6 -> fog[i] + tex[i] * alpha * (1 - fog[i]);          // screen
                case 8 -> fog[i] + (tex[i] - fog[i]) * alpha;              // replace
                default -> fog[i];
            };
            fog[i] = Math.max(0, Math.min(1, out));
        }
    }

    public static void main(String[] args) {
        // a face straight ahead (-z): red above the horizon, u to the right, v down
        float[] faces = new float[120];
        float[] ahead = {-1, 1, -1, 0, 0, -1, -1, -1, 0, .5f, 1, -1, -1, 1 / 3f, .5f, 1, 1, -1, 1 / 3f, 0};
        System.arraycopy(ahead, 0, faces, 0, 20);
        int[] sheet = new int[WIDTH * HEIGHT];
        for (int y = 0; y < TILE / 2; y++) for (int x = 0; x < TILE; x++) sheet[y * WIDTH + x] = 0xFFFF0000;
        float[] up = sample(sheet, faces, 0, 0.3f, -1), down = sample(sheet, faces, 0, -0.3f, -1);
        assert up[0] == 1 && up[3] == 1 : "above the horizon is the top half";
        assert down[3] == 0 : "below it is the bottom half";
        float[] fog = {0, 0, 1};
        blend(fog, up, 0, 0.5f);
        assert fog[0] == 0.5f && fog[2] == 0.5f : "half faded in is half way";
        blend(fog, down, 0, 1);
        assert fog[0] == 0.5f : "clear pixels change nothing";
        float[] centres = new float[18];
        for (int i = 0; i < 24; i++) for (int k = 0; k < 3; k++) centres[i / 4 * 3 + k] += FACES[i * 5 + k] / 4;
        for (int i = 0; i < 6; i++) for (int j = 0; j < i; j++) {
            float apart = 0;
            for (int k = 0; k < 3; k++) apart += Math.abs(centres[i * 3 + k] - centres[j * 3 + k]);
            assert apart > 1 : "six different faces";
        }
        System.out.println("SkyFog ok");
    }
}
