import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where a JFR recording's CPU samples and allocations went, grouped so the
 * Dusk+ stack (Dusk+ itself, OneConfig, Kotlin, Compose) stands out from
 * Minecraft and DuskClient. For gametest.yml's perf mode.
 *
 *   java tools/perf/JfrHot.java <file.jfr> [thread: a name, id:<java thread id>, or * for all] [rows]
 *
 * Pick Minecraft's render thread by id: it is the JVM's main thread, renamed,
 * and JFR can keep the name it had when it first saw it ("main").
 *
 * Mixin handlers merged into Minecraft classes keep their mod id in the
 * method name (handler$abc000$polyplus$onRender), so those count as the mod.
 */
public class JfrHot {
    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        String thread = args.length > 1 ? args[1] : "Render thread";
        int rows = args.length > 2 ? Integer.parseInt(args[2]) : 25;

        int samples = 0, plusSamples = 0;
        Map<String, Integer> self = new HashMap<>();
        Map<String, Integer> groups = new HashMap<>();
        Map<String, Integer> plusOuter = new HashMap<>();
        Map<String, Integer> plusInner = new HashMap<>();
        long allocTotal = 0, allocPlus = 0;
        Map<String, Long> allocOuter = new HashMap<>();
        Map<String, Long> allocType = new HashMap<>();

        try (RecordingFile rf = new RecordingFile(file)) {
            while (rf.hasMoreEvents()) {
                RecordedEvent e = rf.readEvent();
                String type = e.getEventType().getName();
                boolean cpu = type.equals("jdk.ExecutionSample");
                boolean alloc = type.equals("jdk.ObjectAllocationSample");
                if (!cpu && !alloc) continue;
                RecordedThread t = e.getThread(cpu ? "sampledThread" : "eventThread");
                if (!wanted(t, thread)) continue;
                RecordedStackTrace st = e.getStackTrace();
                if (st == null || st.getFrames().isEmpty()) continue;
                List<RecordedFrame> frames = st.getFrames();
                String outer = null, inner = null;
                Set<String> seen = new LinkedHashSet<>();
                for (RecordedFrame f : frames) {
                    String g = group(f);
                    seen.add(g);
                    if (isPlus(g)) {
                        if (inner == null) inner = name(f);
                        outer = name(f);
                    }
                }
                if (cpu) {
                    samples++;
                    self.merge(name(frames.get(0)), 1, Integer::sum);
                    for (String g : seen) groups.merge(g, 1, Integer::sum);
                    if (outer != null) {
                        plusSamples++;
                        plusOuter.merge(outer, 1, Integer::sum);
                        plusInner.merge(inner, 1, Integer::sum);
                    }
                } else {
                    long w = e.getLong("weight");
                    allocTotal += w;
                    if (outer != null) {
                        allocPlus += w;
                        allocOuter.merge(outer, w, Long::sum);
                        allocType.merge(e.getClass("objectClass").getName(), w, Long::sum);
                    }
                }
            }
        }

        System.out.printf("== %s, thread: %s%n", file.getFileName(), thread);
        System.out.printf("CPU samples: %d, with the Dusk+ stack on them: %d (%.1f%%)%n",
                samples, plusSamples, pct(plusSamples, samples));
        System.out.println("-- share of samples by code on the stack (a sample counts once per group)");
        print(groups, samples, rows);
        System.out.println("-- hottest methods (self)");
        print(self, samples, rows);
        System.out.println("-- Dusk+ stack, outermost frame (the hook Minecraft called)");
        print(plusOuter, samples, rows);
        System.out.println("-- Dusk+ stack, innermost frame (where its time went)");
        print(plusInner, samples, rows);
        System.out.printf("Allocation (sampled weight): %.1f MB, under the Dusk+ stack: %.1f MB (%.1f%%)%n",
                allocTotal / 1048576.0, allocPlus / 1048576.0, pct(allocPlus, allocTotal));
        System.out.println("-- Dusk+ allocation by outermost frame (MB)");
        printBytes(allocOuter, rows);
        System.out.println("-- Dusk+ allocation by type (MB)");
        printBytes(allocType, rows);
    }

    static boolean wanted(RecordedThread t, String which) {
        if ("*".equals(which)) return true;
        if (t == null) return false;
        if (which.startsWith("id:")) return t.getJavaThreadId() == Long.parseLong(which.substring(3));
        return which.equals(t.getJavaName());
    }

    static boolean isPlus(String g) {
        return g.equals("Dusk+") || g.equals("OneConfig") || g.equals("Kotlin") || g.equals("Compose");
    }

    static String group(RecordedFrame f) {
        RecordedMethod m = f.getMethod();
        if (m == null) return "?";
        String c = m.getType().getName().replace('/', '.');
        String n = m.getName();
        if (c.startsWith("org.polyfrost.polyplus") || n.contains("$polyplus$")) return "Dusk+";
        if (c.startsWith("org.polyfrost.") || c.startsWith("dev.deftu.") || n.contains("$oneconfig")) return "OneConfig";
        if (c.startsWith("kotlin.") || c.startsWith("kotlinx.")) return "Kotlin";
        if (c.startsWith("androidx.") || c.startsWith("org.jetbrains.skiko") || c.startsWith("org.jetbrains.skia")
                || c.startsWith("org.jetbrains.compose") || n.contains("$polycompose$")) return "Compose";
        if (c.startsWith("dev.dusk.") || n.contains("$duskclient$")) return "DuskClient";
        if (c.startsWith("net.fabricmc.fabric") || n.contains("$fabric-")) return "Fabric API";
        if (c.startsWith("net.fabricmc.") || c.startsWith("org.spongepowered.") || c.startsWith("com.llamalad7.")) return "Fabric Loader/Mixin";
        if (c.startsWith("net.minecraft.") || c.startsWith("com.mojang.")) return "Minecraft";
        if (c.startsWith("org.lwjgl.")) return "LWJGL";
        if (c.startsWith("java.") || c.startsWith("jdk.") || c.startsWith("sun.")) return "JDK";
        return "other: " + c.replaceAll("^((?:[^.]+\\.){1,2}).*$", "$1");
    }

    static String name(RecordedFrame f) {
        RecordedMethod m = f.getMethod();
        if (m == null) return "?";
        String c = m.getType().getName().replace('/', '.');
        return c.substring(c.lastIndexOf('.') + 1) + "." + m.getName();
    }

    static double pct(long a, long b) {
        return b == 0 ? 0 : 100.0 * a / b;
    }

    static void print(Map<String, Integer> m, int total, int rows) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(m.entrySet());
        list.sort((a, b) -> b.getValue() - a.getValue());
        for (var e : list.subList(0, Math.min(rows, list.size()))) {
            System.out.printf("%6.1f%% %6d  %s%n", pct(e.getValue(), total), e.getValue(), e.getKey());
        }
    }

    static void printBytes(Map<String, Long> m, int rows) {
        List<Map.Entry<String, Long>> list = new ArrayList<>(m.entrySet());
        list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        for (var e : list.subList(0, Math.min(rows, list.size()))) {
            System.out.printf("%8.1f  %s%n", e.getValue() / 1048576.0, e.getKey());
        }
    }
}
