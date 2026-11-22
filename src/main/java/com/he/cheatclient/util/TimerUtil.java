package com.he.cheatclient.util;

import java.util.concurrent.ThreadLocalRandom;

public final class TimerUtil {
    private long last = System.currentTimeMillis();

    public boolean hasElapsed(long millis) {
        long now = System.currentTimeMillis();
        if (now - last >= millis) {
            last = now;
            return true;
        }
        return false;
    }

    public void reset() {
        last = System.currentTimeMillis();
    }

    /** Spreads a base interval by +/- spread (0.15 = +/-15%). */
    public static long jitter(double baseMillis, double spread) {
        double factor = 1.0 + (Math.random() * 2.0 - 1.0) * spread;
        return (long) Math.max(0.0, baseMillis * factor);
    }

    /** Bounded extra delay; spread zero keeps the requested interval. */
    public static long humanDelay(double baseMillis, double spread) {
        double factor = 1.0 + ThreadLocalRandom.current().nextDouble() * spread;
        return Math.max(1L, Math.round(baseMillis * factor));
    }
}
