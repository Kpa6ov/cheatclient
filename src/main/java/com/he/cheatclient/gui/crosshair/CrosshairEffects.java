package com.he.cheatclient.gui.crosshair;

import java.lang.ref.WeakReference;

/** No world ownership. Main-thread state for the live HUD; preview frames never touch it. */
public final class CrosshairEffects {
    private static final long CONFIRM_NS = 1_000_000_000L;
    private WeakReference<Object> owner;
    private WeakReference<Object> pending;
    private long attemptedAt;
    private long confirmedAt;
    private boolean confirmed;
    private double motion;
    private long lastFrame;

    public void reset() {
        owner = pending = null;
        confirmed = false;
        motion = 0;
        lastFrame = 0;
    }

    private void select(Object player) {
        if (owner == null || owner.get() != player) {
            reset();
            owner = new WeakReference<>(player);
        }
    }

    public void attempt(Object player, Object victim, long now) {
        select(player);
        pending = victim == null || victim == player ? null : new WeakReference<>(victim);
        attemptedAt = now;
    }

    public void confirm(Object player, Object victim, boolean ownDirectDamage, long now) {
        select(player);
        if (!ownDirectDamage || victim == null || pending == null || pending.get() != victim) return;
        pending = null;
        if (now - attemptedAt < 0 || now - attemptedAt > CONFIRM_NS) return;
        confirmed = true;
        confirmedAt = now;
    }

    public double hitAge(Object player, boolean enabled, long now) {
        select(player);
        if (!enabled) {
            pending = null;
            confirmed = false;
        }
        return confirmed && now >= confirmedAt ? (now - confirmedAt) / 1e6 : -1;
    }

    /** 4 px at normal running speed, smooth return at rest. No input state is read or written. */
    public double movement(Object player, double horizontalSpeed, double speed, long now) {
        select(player);
        double goal = clamp(horizontalSpeed / .16);
        double dt = Math.clamp((now - lastFrame) / 1e6, 0, 50);
        motion = lastFrame == 0 ? goal : motion + (goal - motion) * -Math.expm1(-dt * speed / 90);
        lastFrame = now;
        return motion;
    }

    static double clamp(double value) {
        return Double.isFinite(value) ? Math.clamp(value, 0, 1) : 0;
    }

    static int color(CrosshairSettings s, CrosshairFrame frame) {
        if (frame.friend() && s.flag("friend")) return s.color("fc");
        if (frame.target() && s.flag("target")) return s.color("tc");
        return switch (s.integer("mode")) {
            case 1 -> frame.accent() | 0xff000000;
            case 2 -> rainbow(frame.timeMs());
            default -> s.color("color");
        };
    }

    // CSS HSL(hue, 95%, 67%), not Java's HSB.
    private static int rainbow(double nowMs) {
        double hue = (nowMs * .044 % 360 + 360) % 360 / 30;
        return 0xff000000 | component(hue) << 16 | component(hue + 8) << 8 | component(hue + 4);
    }

    private static int component(double hue) {
        double k = hue % 12;
        return (int) Math.round(255 * (.67 - .95 * .33 * Math.clamp(Math.min(k - 3, 9 - k), -1, 1)));
    }

    static double fade(CrosshairSettings s, CrosshairFrame f) {
        return s.flag("hit") && f.hitAgeMs() >= 0 ? clamp(1 - f.hitAgeMs() * s.number("speed") / 380) : 0;
    }

    static double gap(CrosshairSettings s, CrosshairFrame frame) {
        return switch (s.integer("shape")) {
            case 1, 5, 7 -> s.number("gap") + (s.flag("dynamic") ? 4 * clamp(frame.motion()) : 0);
            default -> 0;
        };
    }

    public static double radius(CrosshairSettings s) {
        return Math.max(18, s.number("size") + s.number("gap") + 5);
    }

    /** GuiRenderer's projection uses framebuffer / scale, not ceil(framebuffer / scale). */
    public static double center(int pixels, int scale) {
        return pixels / (2.0 * Math.max(1, scale));
    }
}
