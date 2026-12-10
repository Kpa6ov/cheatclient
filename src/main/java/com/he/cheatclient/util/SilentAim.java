package com.he.cheatclient.util;

import net.minecraft.util.math.MathHelper;

/**
 * Server-side look that never touches the camera. The rotation rides inside the
 * regular movement packet, and every step is a whole multiple of the mouse GCD,
 * because Vulcan Aim reads the rotation as "could a mouse have produced this".
 * A fixed step of 35 degrees is exactly what that check rejects.
 */
public final class SilentAim {
    /** Fastest turn per tick, before GCD quantisation. */
    private static final float MAX_STEP = 30.0f;
    /** Attack is withheld while the spoofed look is further than this from the target. */
    public static final double ATTACK_TOLERANCE = 14.0;

    public static volatile float yaw;
    public static volatile float pitch;
    public static volatile boolean active;
    /** Total rotation change applied on the last update, in GCD units. */
    public static volatile float lastStepUnits;
    /** Number of packets rewritten; diagnostics only. */
    public static volatile long rewritten;
    /** Last rotation actually put on the wire, so a repeat can be skipped. */
    public static volatile float sentYaw;
    public static volatile float sentPitch;
    public static volatile boolean sentValid;

    private SilentAim() {
    }

    /** Pull the server-side look toward the target, starting from the real camera. */
    public static void follow(float targetYaw, float targetPitch,
                              float realYaw, float realPitch, float gcd) {
        float unit = Math.max(gcd, 0.001f);
        if (!active) {
            yaw = quantize(realYaw, unit);
            pitch = quantize(realPitch, unit);
        }
        active = true;
        float step = Math.max(unit, Math.round(MAX_STEP / unit) * unit);
        float beforeYaw = yaw;
        float beforePitch = pitch;
        yaw = stepAxis(yaw, targetYaw, step, unit, true);
        pitch = stepAxis(pitch, targetPitch, step, unit, false);
        lastStepUnits = (Math.abs(MathHelper.wrapDegrees(yaw - beforeYaw))
                + Math.abs(pitch - beforePitch)) / unit;
    }

    /** Walk the spoofed look back to the real camera, then stop spoofing. */
    public static void release(float realYaw, float realPitch, float gcd) {
        if (!active) {
            return;
        }
        float unit = Math.max(gcd, 0.001f);
        float step = Math.max(unit, Math.round(MAX_STEP / unit) * unit);
        yaw = stepAxis(yaw, realYaw, step, unit, true);
        pitch = stepAxis(pitch, realPitch, step, unit, false);
        if (Math.abs(MathHelper.wrapDegrees(yaw - realYaw)) < unit * 1.5f
                && Math.abs(pitch - realPitch) < unit * 1.5f) {
            yaw = quantize(realYaw, unit);
            pitch = quantize(realPitch, unit);
            active = false;
            sentValid = false;
        }
    }

    public static void clear() {
        active = false;
        sentValid = false;
        lastStepUnits = 0.0f;
    }

    public static double error(float targetYaw, float targetPitch) {
        return Math.hypot(MathHelper.wrapDegrees(targetYaw - yaw), targetPitch - pitch);
    }

    /**
     * Move one axis by a whole number of GCD units, never overshooting the target.
     * The applied delta is always a multiple of the unit, so consecutive packets
     * differ by values a real mouse can produce.
     */
    private static float stepAxis(float from, float target, float maxStep,
                                  float unit, boolean wrap) {
        float delta = wrap ? MathHelper.wrapDegrees(target - from) : target - from;
        float magnitude = Math.abs(delta);
        if (magnitude < unit * 0.5f) {
            return from;
        }
        float limited = Math.min(magnitude, maxStep);
        float applied = Math.max(unit, Math.round(limited / unit) * unit);
        if (applied > magnitude) {
            applied = Math.max(unit, Math.round(magnitude / unit) * unit);
            if (applied > magnitude) {
                applied = Math.max(unit, (float) Math.floor(magnitude / unit) * unit);
            }
        }
        float next = from + Math.copySign(applied, delta);
        if (!wrap) {
            next = MathHelper.clamp(next, -90.0f, 90.0f);
            // Pitch is the axis Vulcan Aim (Q) measures: stopping one GCD short of
            // the target left pitchDifference=0.15. Once inside one unit, snap onto
            // the target's own grid so only the unavoidable half-unit remains.
            if (Math.abs(target - next) < unit * 1.5f) {
                next = MathHelper.clamp(quantize(target, unit), -90.0f, 90.0f);
            }
        }
        return wrap ? MathHelper.wrapDegrees(next) : next;
    }

    private static float quantize(float value, float unit) {
        return Math.round(value / unit) * unit;
    }
}
