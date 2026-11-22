package com.he.cheatclient.util;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.MinecraftClient;

/**
 * Freeze diagnostics: one log line when a client tick, frame or Multiacc step is slow.
 * Remove once the stutter source is known; the thresholds are deliberately generous.
 */
public final class StallLogger {
    private static final long TICK_MS = 400;
    private static final long RENDER_MS = 400;
    private static long tickStart;
    private static long renderStart;

    public static void tickStart() {
        tickStart = System.nanoTime();
    }

    public static void tickEnd() {
        report("tick", tickStart, TICK_MS);
    }

    public static void renderStart() {
        renderStart = System.nanoTime();
    }

    public static void renderEnd() {
        report("render", renderStart, RENDER_MS);
    }

    public static void report(String what, long startNanos, long thresholdMs) {
        if (startNanos == 0) {
            return;
        }
        long ms = (System.nanoTime() - startNanos) / 1_000_000L;
        if (ms < thresholdMs) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        String sessions = manager == null
                ? "-"
                : manager.sessions.size() + ", active=" + (manager.active() == null ? "-" : manager.active().name);
        Runtime runtime = Runtime.getRuntime();
        long used = (runtime.totalMemory() - runtime.freeMemory()) >> 20;
        long max = runtime.maxMemory() >> 20;
        CheatClient.LOGGER.warn("[Stall] {} {} ms | fps {} | sessions {} | heap {}/{} MB",
                what, ms, client.getCurrentFps(), sessions, used, max);
    }
}
