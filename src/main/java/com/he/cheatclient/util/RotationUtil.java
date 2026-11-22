package com.he.cheatclient.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public final class RotationUtil {
    private RotationUtil() {
    }

    public static float[] angles(Vec3d from, Vec3d to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, horizontal));
        return new float[]{yaw, MathHelper.clamp(pitch, -90.0f, 90.0f)};
    }

    public static float smooth(float current, float target, float factor) {
        float delta = MathHelper.wrapDegrees(target - current);
        return current + delta * MathHelper.clamp(factor, 0.0f, 1.0f);
    }

    /**
     * Degrees per mouse pixel for the current sensitivity. Vulcan's Aim H/Q/U
     * checks reject rotations that are not whole multiples of this value.
     */
    public static float gcd() {
        double sensitivity = MinecraftClient.getInstance().options.getMouseSensitivity().getValue();
        double f = sensitivity * 0.6 + 0.2;
        return (float) (f * f * f * 8.0 * 0.15);
    }

    public static float snapDelta(float delta, float gcd) {
        if (gcd <= 0.0f) {
            return delta;
        }
        return Math.round(delta / gcd) * gcd;
    }

    /** Same, but never rounds a real correction down to zero, which would stall the aim. */
    public static float snapStep(float delta, float gcd) {
        if (gcd <= 0.0f || delta == 0.0f) {
            return delta;
        }
        float snapped = Math.round(delta / gcd) * gcd;
        return snapped == 0.0f ? Math.copySign(gcd, delta) : snapped;
    }
}
