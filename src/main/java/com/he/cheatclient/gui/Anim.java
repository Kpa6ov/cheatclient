package com.he.cheatclient.gui;

/** Time-based 0..1 transition with easeOutCubic; safe for per-frame use. */
final class Anim {
    private final float durationMs;
    private float from;
    private float to;
    private float value;
    private long startNanos;

    Anim(float initial, float durationMs) {
        this.durationMs = Math.max(1f, durationMs);
        snap(initial);
    }

    void snap(float target) {
        float v = clamp(target);
        from = v;
        to = v;
        value = v;
        startNanos = System.nanoTime();
    }

    void target(float target) {
        float v = clamp(target);
        if (Math.abs(v - to) < 0.0001f) {
            return;
        }
        from = value;
        to = v;
        startNanos = System.nanoTime();
    }

    float value() {
        float t = Math.min(1f, (System.nanoTime() - startNanos) / (durationMs * 1_000_000f));
        float eased = 1f - (1f - t) * (1f - t) * (1f - t);
        value = from + (to - from) * eased;
        return value;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
