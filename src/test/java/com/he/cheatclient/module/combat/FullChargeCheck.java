package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import org.lwjgl.glfw.GLFW;

/** The real charge policy, including adjacent floats that round to the same displayed percentage. */
public final class FullChargeCheck {
    private static void require(boolean value, String what) {
        if (!value) throw new AssertionError(what);
    }

    private static float vanillaSample(int ticks, double speed) {
        return Math.min(1f, ticks / (float) (20d / speed));
    }

    public static void main(String[] args) {
        FullCharge module = new FullCharge();
        require(module.category == Category.COMBAT && module.name.equals("FullCharge"), "metadata");
        require(!module.isEnabled() && module.bind.get() == GLFW.GLFW_KEY_UNKNOWN, "off and unbound");
        require(module.charge.get() == 100d && module.charge.min == 1d && module.charge.max == 100d
                && module.charge.step == 1d, "percentage slider");
        require(module.weaponOnly.get() && !module.showIndicator.get() && !module.wantsSwing(), "defaults");
        require(!module.shouldBlock(null), "no client while off");
        module.setEnabled(true);
        require(!module.shouldBlock(null), "no client while on");
        module.showIndicator.set(true);
        module.renderIndicator(null, null); // Returning to menus must not try to draw.
        module.charge.set(0d);
        require(module.charge.get() == 1d, "clamp below 1%");
        module.charge.set(101d);
        require(module.charge.get() == 100d, "clamp above 100%");
        int samples = 0;
        for (int p = 1; p <= 100; p++) {
            module.charge.set((double) p);
            float threshold = p / 100f;
            require(!module.ready(Math.nextDown(threshold)), "allowed below " + p);
            require(module.ready(threshold), "blocked at " + p);
            require(module.ready(Math.nextUp(threshold)), "blocked above " + p);
            for (double speed : new double[]{0.6, 0.8, 1, 1.1, 1.6, 2, 4}) {
                for (int ticks = 0; ticks <= 40; ticks++) {
                    float sample = vanillaSample(ticks, speed);
                    require(module.ready(sample) == (Float.compare(sample, threshold) >= 0),
                            "speed " + speed + ", ticks " + ticks + ", threshold " + p);
                    samples++;
                }
            }
        }
        module.charge.set(100d);
        require(!module.ready(vanillaSample(12, 1.6)), "no extra half tick at 96%");
        require(module.ready(vanillaSample(13, 1.6)), "full at 13 ticks");
        require(!module.ready(vanillaSample(13, 0.8)), "switch to slower stack must not reuse readiness");
        require(module.ready(vanillaSample(13, 4)), "switch to faster stack");
        for (int flags = 0; flags < 8; flags++) {
            module.charge.set(50d);
            module.weaponOnly.set((flags & 1) != 0);
            module.showIndicator.set((flags & 2) != 0);
            module.swingAnimation.set((flags & 4) != 0);
            FullCharge copy = new FullCharge();
            for (String key : new String[]{"Charge", "Weapon Only", "Show Indicator", "Swing Animation"}) {
                copy.settings.get(key).fromJson(module.settings.get(key).toJson());
            }
            require(copy.charge.get() == 50d && copy.weaponOnly.get().equals(module.weaponOnly.get())
                    && copy.showIndicator.get().equals(module.showIndicator.get())
                    && copy.wantsSwing() == module.wantsSwing(), "settings JSON " + flags);
            require(!copy.ready(.49999f) && copy.ready(.5f), "restored 50% threshold");
        }
        module.setEnabled(false);
        require(!module.isEnabled() && !module.shouldBlock(null), "disabled");
        System.out.println("FullChargeCheck PASS: 100 exact/adjacent thresholds, " + samples
                + " cooldown samples, speed changes, eight settings combinations, no client");
    }
}
