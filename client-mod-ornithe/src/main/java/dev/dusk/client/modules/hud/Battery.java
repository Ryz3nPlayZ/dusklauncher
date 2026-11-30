package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The laptop's battery percentage, from macOS's {@code pmset -g batt}. It is
 * asked at most every 30 s on a background thread; elsewhere, or on a Mac
 * with no battery, the element hides itself.
 */
public class Battery extends TextHud {
    private static final long POLL_MS = 30_000;
    private static final Pattern PERCENT = Pattern.compile("(\\d+)%");
    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    /** The last reading, or -1 before the first or when there is no battery. */
    private volatile int percent = -1;
    private volatile boolean polling;
    private long polledAt = Long.MIN_VALUE / 2;

    public Battery() {
        super("battery", "Battery", "Your laptop's battery level (macOS).");
        setPosition(5, 148);
    }

    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        if (!MAC || polling || now - polledAt < POLL_MS) return;
        polledAt = now;
        polling = true;
        Thread t = new Thread(this::poll, "Dusk battery probe");
        t.setDaemon(true);
        t.start();
    }

    private void poll() {
        int found = -1;
        try {
            Process p = new ProcessBuilder("pmset", "-g", "batt").redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) {
                    Matcher m = PERCENT.matcher(line);
                    if (line.contains("InternalBattery") && m.find()) found = Integer.parseInt(m.group(1));
                }
            }
            p.waitFor();
        } catch (Exception ignored) {
            // no pmset or no battery: stay hidden
        } finally {
            percent = found;
            polling = false;
        }
    }

    @Override
    protected String text(HudContext ctx) {
        int p = percent;
        return p < 0 ? null : "Battery: " + p + "%";
    }

    @Override
    protected String sample() { return "Battery: 85%"; }
}
