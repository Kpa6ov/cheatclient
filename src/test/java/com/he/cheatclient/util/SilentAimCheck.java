package com.he.cheatclient.util;

import com.he.cheatclient.module.combat.KillAura;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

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
        checkLifecycle();
        System.out.println("Silent aim and lifecycle checks passed.");
    }

    /** Public foreground callbacks, no client, connection, OS input or outgoing packet. */
    private static void checkLifecycle() {
        new KillAura();
        Screen menu = new Screen(null, null, Text.literal("test menu")) {};
        long before = SilentAim.rewritten;
        for (int i = 0; i < 2; i++) {
            SilentAim.follow(45, 15, 0, 0, 0.15f);
            SilentAim.sentValid = true;
            KillAura.screenOpening(null);
            assert SilentAim.active && SilentAim.sentValid : "closing a screen is not a pause";
            KillAura.screenOpening(menu);
            assert !SilentAim.active && !SilentAim.sentValid && SilentAim.lastStepUnits == 0 : "menu";
            KillAura.screenOpening(null);
            assert !SilentAim.active : "closing the menu must not replay aim";
            SilentAim.follow(45, 15, 0, 0, 0.15f);
            SilentAim.sentValid = true;
            KillAura.worldChanged();
            assert !SilentAim.active && !SilentAim.sentValid && SilentAim.lastStepUnits == 0 : "world switch";
            KillAura.worldChanged();
            assert !SilentAim.active && SilentAim.rewritten == before : "reset does not send anything";
        }
    }

    private static float errorAfterApproach(float targetPitch, float gcd) {
        SilentAim.clear();
        for (int i = 0; i < 20; i++) {
            SilentAim.follow(0.0f, targetPitch, 0.0f, 0.0f, gcd);
        }
        return Math.abs(targetPitch - SilentAim.pitch);
    }
}
