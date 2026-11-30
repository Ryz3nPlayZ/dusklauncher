package dev.dusk.client.gametest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;

/**
 * For PerfGameTest: when the game finished loading its resources (the point
 * the vanilla loading screen starts to fade). Gametests only start once the
 * loading overlay is gone, so the gap between the two is what a mod's own
 * startup screen holds on top. Does nothing unless the benchmark runs.
 */
public final class PerfClock implements ClientModInitializer {
    static volatile long gameLoadedMs = -1;

    @Override
    public void onInitializeClient() {
        if (System.getProperty("dusk.perf.out") == null) return;
        Method finished;
        try {
            finished = Minecraft.class.getMethod("isGameLoadFinished");
        } catch (NoSuchMethodException e) {
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (gameLoadedMs >= 0) return;
            try {
                if (Boolean.TRUE.equals(finished.invoke(client))) {
                    gameLoadedMs = ManagementFactory.getRuntimeMXBean().getUptime();
                }
            } catch (ReflectiveOperationException e) {
                gameLoadedMs = -2;
            }
        });
    }
}
