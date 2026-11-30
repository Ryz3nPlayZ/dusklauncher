package dev.dusk.client.render;

import dev.dusk.client.modules.render.ColorSaturation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.pipeline.RenderTarget;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;

/**
 * Color Saturation's grade on 1.8.9: copies the finished world into a texture
 * and draws it back through color_grade.fsh, at the end of the world pass
 * (before the hand and the HUD). Same GL plumbing as MotionBlurRenderer.
 */
public final class ColorGradeRenderer {
    private static final Logger LOG = LogManager.getLogger("Dusk Client");

    private static int program, texture, width, height;
    private static boolean broken;
    private static Field shaderPackLoaded;
    private static Boolean optifinePresent;

    private ColorGradeRenderer() {}

    public static void render() {
        Minecraft mc = Minecraft.getInstance();
        if (!ColorSaturation.active() || broken || !GLX.usePostProcess || mc.options.anaglyph || mc.world == null) return;
        if (optifineShadersOn()) return;
        if (!ensureTexture(mc)) return;
        if (program == 0) program = program();
        if (program == 0) return;

        int savedProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_TEXTURE_BIT | GL11.GL_VIEWPORT_BIT | GL11.GL_TRANSFORM_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glColorMask(true, true, true, true);
            GL11.glViewport(0, 0, width, height);

            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);

            GL20.glUseProgram(program);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "MainSampler"), 0);
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "saturation"), ColorSaturation.saturation());
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "contrast"), ColorSaturation.contrast());
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "brightness"), ColorSaturation.brightness());
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "hue"), ColorSaturation.hue());
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex2f(-1, -1);
            GL11.glVertex2f(1, -1);
            GL11.glVertex2f(1, 1);
            GL11.glVertex2f(-1, 1);
            GL11.glEnd();
        } finally {
            GL20.glUseProgram(savedProgram);
            GL11.glPopAttrib();
        }
    }

    /** Frees the copy texture (the module turned off). */
    public static void release() {
        if (texture != 0) GL11.glDeleteTextures(texture);
        texture = width = height = 0;
    }

    private static boolean ensureTexture(Minecraft mc) {
        int w, h;
        RenderTarget fb = mc.getRenderTarget();
        if (GLX.useFbo() && fb != null) {
            w = fb.viewWidth;
            h = fb.viewHeight;
        } else {
            w = mc.width;
            h = mc.height;
        }
        if (w <= 0 || h <= 0) return false;
        if (w == width && h == height && texture != 0) return true;
        release();
        width = w;
        height = h;
        int saved = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, saved);
        return true;
    }

    private static int program() {
        try {
            int vs = shader(GL20.GL_VERTEX_SHADER, "blit.vsh");
            int fs = shader(GL20.GL_FRAGMENT_SHADER, "color_grade.fsh");
            int p = GL20.glCreateProgram();
            GL20.glAttachShader(p, vs);
            GL20.glAttachShader(p, fs);
            GL20.glLinkProgram(p);
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(p, 4096));
            }
            return p;
        } catch (Exception e) {
            LOG.error("Color Saturation: the colour grade shader failed, so the grade is off", e);
            broken = true;
            return 0;
        }
    }

    private static int shader(int type, String name) throws Exception {
        InputStream in = ColorGradeRenderer.class.getResourceAsStream("/assets/duskclient/shaders/" + name);
        if (in == null) throw new IllegalStateException("missing " + name);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
        }
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, new String(out.toByteArray(), "UTF-8"));
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(s, 4096);
            GL20.glDeleteShader(s);
            throw new IllegalStateException(name + ": " + log);
        }
        return s;
    }

    /** OptiFine's shader packs own the final image; the grade stays off under one. */
    private static boolean optifineShadersOn() {
        if (optifinePresent == null) {
            try {
                shaderPackLoaded = Class.forName("shadersmod.client.Shaders").getField("shaderPackLoaded");
                optifinePresent = Boolean.TRUE;
            } catch (Throwable t) {
                optifinePresent = Boolean.FALSE;
            }
        }
        if (!optifinePresent) return false;
        try {
            return shaderPackLoaded.getBoolean(null);
        } catch (Throwable t) {
            return false;
        }
    }
}
