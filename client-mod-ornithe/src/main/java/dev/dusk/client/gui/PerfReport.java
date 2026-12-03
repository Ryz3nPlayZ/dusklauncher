package dev.dusk.client.gui;

import dev.dusk.client.perf.Perf;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;


/**
 * The Performance page's numbers as plain rows, for Dusk+ to draw (1.8.9 has no
 * Dusk-drawn Performance screen, so the formatting helpers live here). Each row starts with its kind:
 * <ul>
 * <li>{"msg", text}</li>
 * <li>{"head", fps, stats, where, level}</li>
 * <li>{"card", title, String[] lines, level, double[] graph, graph max, graph label}</li>
 * <li>{"text", text}</li>
 * <li>{"part", name, group, where, ms, pct, fps, level, bar 0..1}</li>
 * <li>{"group", label, pct, bar 0..1, "dusk" or ""}</li>
 * <li>{"thread", name, group, pct, bar 0..1, level}</li>
 * <li>{"note", text}</li>
 * </ul>
 * Levels are "ok", "info", "warn", "bad" or "" (plain).
 */
final class PerfReport {
    private static final int MAX_THREADS = 80;

    private PerfReport() {}

    static List<Object[]> build(String tab, boolean live) {
        List<Object[]> out = new ArrayList<>();
        switch (tab) {
            case "CLIENT" -> client(out, live);
            case "THREADS" -> threads(out);
            default -> overview(out, live);
        }
        return out;
    }

    private static void empty(List<Object[]> out, boolean live) {
        out.add(new Object[]{"msg", live ? "Measuring... numbers appear after the first second."
                : "No play recorded yet. Close the menu and play for a few seconds in a world, then come back."});
    }

    private static void overview(List<Object[]> out, boolean live) {
        Perf.View v = live ? Perf.live() : Perf.play();
        Perf.Sys s = Perf.sys();
        if (v == null || s == null) {
            empty(out, live);
            return;
        }
        String cap = capNote(v.fps());
        String where = live ? "Last second, this menu included." : "Average of the last " + v.seconds() + " s of play.";
        out.add(new Object[]{"head", Math.round(v.fps()) + "",
                "avg " + ms(v.avgMs()) + " ms   1% low " + Math.round(v.lowFps()) + " fps   worst " + ms(v.maxMs()) + " ms",
                where + (cap == null ? "" : "  " + cap), cap == null ? "" : "warn"});

        double dusk = v.duskMs(), perFrame = v.fps() > 0 ? dusk / v.fps() : 0;
        double share = v.avgMs() > 0 ? perFrame / v.avgMs() : 0;
        card(out, "DUSK CLIENT", List.of(ms(perFrame) + " ms of each " + ms(v.avgMs()) + " ms frame (" + pct(share) + ")",
                        "About +" + Math.round(Perf.fpsGain(dusk, v.fps())) + " fps with every part off",
                        "See CLIENT for each module"),
                share > 0.15 ? "warn" : "ok", Perf.history(1), 0.25, "ms / frame");

        card(out, "FRAME RATE", List.of(Math.round(v.fps()) + " fps, 1% low " + Math.round(v.lowFps()),
                        "Frame time avg " + ms(v.avgMs()) + " ms, worst " + ms(v.maxMs()) + " ms",
                        v.gpuWaitMs() >= 0.05 ? "Held " + ms(v.gpuWaitMs()) + " ms a frame for the GPU (Low Input Lag)"
                                : "Graph: the last minute, live"),
                "info", Perf.history(0), 60, "fps");

        List<String> cpu = new ArrayList<>();
        cpu.add(s.processCpu() < 0 ? "Minecraft: n/a" : "Minecraft " + pct(s.processCpu()) + " of " + s.cores()
                + " cores (~" + String.format(Locale.ROOT, "%.1f", s.processCpu() * s.cores()) + " busy)");
        cpu.add((s.mainBusy() < 0 ? "" : "Main thread busy " + pct(s.mainBusy()) + "   ")
                + (s.systemCpu() < 0 ? "" : "Whole PC " + pct(s.systemCpu())));
        cpu.add(s.gpu() > 0 ? "GPU busy " + Math.round(Math.min(100, s.gpu())) + "%" : "GPU: not measured on 1.8.9");
        card(out, "CPU", cpu, s.processCpu() > 0.8 ? "warn" : "info", Perf.history(2), 1, "% all cores");

        double used = s.heapUsed(), max = Math.max(1, s.heapMax());
        List<String> mem = new ArrayList<>();
        mem.add("Heap " + gb(used) + " / " + gb(max) + " GB (" + pct(used / max) + ")");
        mem.add((s.allocMbPerSec() < 0 ? "" : "Allocating " + Math.round(s.allocMbPerSec()) + " MB/s   ")
                + "Other " + Math.round(s.nonHeap() / 1048576.0) + " MB");
        mem.add("GC " + String.format(Locale.ROOT, "%.1f", s.gcPerSec()) + "/s, " + ms(s.gcMsPerSec()) + " ms/s paused");
        card(out, "MEMORY", mem, used / max > 0.85 ? "bad" : "info", Perf.history(3), max, "of max heap");

        out.add(new Object[]{"note", "Times are the main thread's: ticks, the HUD and the world pass, which is what holds the frame "
                + "rate back. GPU work (motion blur, shaders, skies) costs more than its CPU time shows, so turning "
                + "those off can gain more than the estimate. The fps estimates only hold while the frame rate isn't capped."});
    }

    /** Same graph scale and label as the Dusk screen's cards. */
    private static void card(List<Object[]> out, String title, List<String> lines, String level, double[] graph, double minMax, String unit) {
        double max = minMax;
        for (double g : graph) max = Math.max(max, g);
        if (unit.equals("fps")) max = Math.ceil(max * 1.1 / 30) * 30;
        String label = unit.equals("% all cores") || unit.equals("of max heap") ? "100% " + unit
                : (unit.equals("fps") ? Math.round(max) + "" : ms(max)) + " " + unit;
        out.add(new Object[]{"card", title, lines.stream().filter(l -> !l.isEmpty()).toArray(String[]::new), level, graph, max, label});
    }

    private static void client(List<Object[]> out, boolean live) {
        Perf.View v = live ? Perf.live() : Perf.play();
        if (v == null) {
            empty(out, live);
            return;
        }
        double fps = v.fps(), frame = v.avgMs();
        double total = v.duskMs(), totalFrame = fps > 0 ? total / fps : 0;
        out.add(new Object[]{"text", "Dusk " + ms(totalFrame) + " ms per frame (" + pct(frame > 0 ? totalFrame / frame : 0)
                + " of " + ms(frame) + " ms)   ~+" + Math.round(Perf.fpsGain(total, fps)) + " fps without any of it"});
        double worst = 0;
        for (Perf.Row r : v.rows()) worst = Math.max(worst, r.total());
        for (Perf.Row r : v.rows()) {
            double perFrame = fps > 0 ? r.total() / fps : 0, share = frame > 0 ? perFrame / frame : 0;
            String level = share >= 0.05 ? "bad" : share >= 0.01 ? "warn" : "";
            long gain = Math.round(Perf.fpsGain(r.total(), fps));
            out.add(new Object[]{"part", r.section().name, r.section().group(), where(r), ms(perFrame), pct(share),
                    gain > 0 ? "+" + gain : "<1", level, worst > 0 ? r.total() / worst : 0.0});
        }
        if (v.rows().isEmpty()) out.add(new Object[]{"msg", "Nothing measurable: no module took any time."});
        out.add(new Object[]{"note", "Each row is main-thread time. FPS is about what you'd gain turning that part off on its own. "
                + "Parts with no row cost nothing measurable, or work inside the game's own code where they can't be timed."});
    }

    private static void threads(List<Object[]> out) {
        List<Perf.ThreadRow> rows = Perf.threads();
        if (rows.isEmpty()) {
            out.add(new Object[]{"msg", "Measuring threads... (they're timed only while this page is open)"});
            return;
        }
        Map<Perf.Group, double[]> groups = new EnumMap<>(Perf.Group.class);
        for (Perf.ThreadRow r : rows) {
            double[] g = groups.computeIfAbsent(r.group(), k -> new double[2]);
            g[0] += r.cpu();
            g[1]++;
        }
        out.add(new Object[]{"text", "CPU per thread, live. 100% is one full core."});
        for (Map.Entry<Perf.Group, double[]> e : groups.entrySet()) {
            int n = (int) e.getValue()[1];
            out.add(new Object[]{"group", e.getKey().label + "  ·  " + n + (n == 1 ? " thread" : " threads"),
                    pct(e.getValue()[0]), Math.min(1, e.getValue()[0]), e.getKey() == Perf.Group.DUSK ? "dusk" : ""});
        }
        int shown = 0, idle = 0;
        for (Perf.ThreadRow r : rows) {
            if (r.cpu() < 0.001 || shown >= MAX_THREADS) {
                idle++;
                continue;
            }
            shown++;
            boolean dusk = r.group() == Perf.Group.DUSK;
            out.add(new Object[]{"thread", r.name(), r.group().label, pct(r.cpu()), Math.min(1, r.cpu()),
                    r.cpu() >= 0.5 ? "warn" : dusk ? "info" : ""});
        }
        if (idle > 0) out.add(new Object[]{"msg", idle + " more " + (idle == 1 ? "thread" : "threads") + " idle"});
    }

    private static final String[] SLOT_NAMES = {"tick", "HUD", "world", "other"};

    static String where(Perf.Row r) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Perf.SLOTS; i++) {
            if (r.ms()[i] <= 0.0005) continue;
            if (b.length() > 0) b.append(", ");
            b.append(SLOT_NAMES[i]);
        }
        return b.toString();
    }

    static String capNote(double fps) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.vsync) return "VSync is on, so fps may be held to your monitor.";
        int limit = mc.options.fpsLimit;
        if (limit < 260 && fps >= limit * 0.9) return "Capped at " + limit + " fps, so turning things off won't raise it.";
        return null;
    }

    static String ms(double v) {
        if (v <= 0) return "0";
        if (v < 0.01) return "<0.01";
        return String.format(Locale.ROOT, v < 10 ? "%.2f" : "%.1f", v);
    }

    static String pct(double f) {
        double p = f * 100;
        if (p > 0 && p < 0.1) return "<0.1%";
        return String.format(Locale.ROOT, p < 10 ? "%.1f%%" : "%.0f%%", p);
    }

    static String gb(double bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1073741824.0);
    }
}
