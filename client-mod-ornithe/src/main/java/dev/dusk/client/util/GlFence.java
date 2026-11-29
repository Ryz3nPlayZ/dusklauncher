package dev.dusk.client.util;

import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GLContext;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * GL sync fences that work on both LWJGL 2 and Pylon. On this instance Pylon
 * stands in for LWJGL 2, and its fences are LWJGL 3 style {@code long}
 * handles where LWJGL 2 has {@code GLSync} objects, so a direct call compiled
 * against LWJGL 2 fails to link. The calls are looked up by name once and a
 * fence is passed around as a plain Object (a boxed long or a GLSync).
 */
public final class GlFence {
    /** GL_SYNC_GPU_COMMANDS_COMPLETE, the same in GL 3.2 and ARB_sync. */
    public static final int GPU_COMMANDS_COMPLETE = 0x9117;
    public static final int FLUSH_COMMANDS_BIT = 0x1;
    /** glClientWaitSync results. */
    public static final int ALREADY_SIGNALED = 0x911A, CONDITION_SATISFIED = 0x911C;

    private static boolean looked;
    private static MethodHandle fence, waitSync, delete;

    private GlFence() {}

    /** True once fences can be made on the current context. Main thread only. */
    public static boolean supported() {
        if (!looked) {
            looked = true;
            try {
                ContextCapabilities caps = GLContext.getCapabilities();
                Class<?> owner = caps == null ? null
                        : caps.OpenGL32 ? Class.forName("org.lwjgl.opengl.GL32")
                        : caps.GL_ARB_sync ? Class.forName("org.lwjgl.opengl.ARBSync") : null;
                if (owner != null) {
                    MethodHandles.Lookup l = MethodHandles.publicLookup();
                    fence = l.unreflect(find(owner, "glFenceSync", 2)).asType(MethodType.methodType(Object.class, int.class, int.class));
                    waitSync = l.unreflect(find(owner, "glClientWaitSync", 3)).asType(MethodType.methodType(int.class, Object.class, int.class, long.class));
                    delete = l.unreflect(find(owner, "glDeleteSync", 1)).asType(MethodType.methodType(void.class, Object.class));
                    org.apache.logging.log4j.LogManager.getLogger("Dusk Client").info("GL fences through {} ({} handles)",
                            owner.getSimpleName(), find(owner, "glFenceSync", 2).getReturnType().getSimpleName());
                }
            } catch (Throwable t) {
                fence = waitSync = delete = null;
                org.apache.logging.log4j.LogManager.getLogger("Dusk Client").info("No GL fences here: {}", t.toString());
            }
        }
        return delete != null;
    }

    private static Method find(Class<?> owner, String name, int params) throws NoSuchMethodException {
        for (Method m : owner.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == params) return m;
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }

    /** A fence after everything submitted so far, or null if fences aren't available. */
    public static Object fence() {
        if (!supported()) return null;
        try {
            return fence.invoke(GPU_COMMANDS_COMPLETE, 0);
        } catch (Throwable t) {
            return null;
        }
    }

    /** glClientWaitSync; 0 when it can't wait. */
    public static int clientWait(Object sync, int flags, long timeoutNanos) {
        if (sync == null || !supported()) return 0;
        try {
            return (int) waitSync.invoke(sync, flags, timeoutNanos);
        } catch (Throwable t) {
            return 0;
        }
    }

    public static boolean signaled(Object sync) {
        int r = clientWait(sync, 0, 0L);
        return r == ALREADY_SIGNALED || r == CONDITION_SATISFIED;
    }

    public static void delete(Object sync) {
        if (sync == null || !supported()) return;
        try {
            delete.invoke(sync);
        } catch (Throwable ignored) {
        }
    }
}
