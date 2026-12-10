package com.he.cheatclient.util;

/**
 * Checks that the spoofed pitch lands within half a mouse unit of the target.
 * Without the snap in SilentAim.stepAxis a target like 12.44 stopped at 12.30,
 * exactly the 0.15 difference Vulcan reports as Aim (Q).
 */
public final class SilentAimCheck {
    public static void main(String[] args) {
        float gcd = 0.15f;
        assert errorAfterApproach(12.44f, gcd) <= gcd * 0.5f + 1.0E-4f : "pitch snap on the way down";
        assert errorAfterApproach(-37.62f, gcd) <= gcd * 0.5f + 1.0E-4f : "pitch snap while looking up";
        assert errorAfterApproach(0.0f, gcd) <= gcd * 0.5f + 1.0E-4f : "already on target";
        System.out.println("Silent aim checks passed.");
    }

    private static float errorAfterApproach(float targetPitch, float gcd) {
        SilentAim.clear();
        for (int i = 0; i < 20; i++) {
            SilentAim.follow(0.0f, targetPitch, 0.0f, 0.0f, gcd);
        }
        return Math.abs(targetPitch - SilentAim.pitch);
    }
}
