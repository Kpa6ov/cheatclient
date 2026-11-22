package com.he.cheatclient.gui;

/** Assertion-based check: no test framework is on the classpath. */
public final class ThemeColorCheck {
    public static void main(String[] args) {
        int[] colors = {0xFF6BD98A, 0xFFE05A5A, 0xFFA78BFA, 0xFF123456, 0xFFFFFFFF, 0xFF000000};
        for (int color : colors) {
            float[] hsb = Theme.rgbToHsb(color);
            int roundTrip = Theme.hsbToRgb(hsb[0], hsb[1], hsb[2]);
            assert (roundTrip & 0xFFFFFF) == (color & 0xFFFFFF) : "HSB round trip failed for " + Integer.toHexString(color);
        }
        assert Theme.alpha(0xFF6BD98A, 0x40) == 0x406BD98A : "alpha";
        assert (Theme.mix(0xFF000000, 0xFFFFFFFF, 0.5f) & 0xFFFFFF) == 0x808080 : "mix";
        for (Theme.Preset preset : Theme.Preset.values()) {
            Theme.setPreset(preset);
            assert (Theme.TEXT >>> 24) == 0xFF : "transparent text in " + preset;
            assert (Theme.TEXT_DIM >>> 24) == 0xFF : "transparent dim text in " + preset;
            assert (Theme.BORDER >>> 24) == 0xFF : "transparent border in " + preset;
            assert (Theme.ACCENT >>> 24) == 0xFF : "transparent accent in " + preset;
        }
        Theme.setAccent(0x123456);
        assert Theme.ACCENT == 0xFF123456 : "custom accent";
        Theme.setPreset(Theme.Preset.MINT);
        System.out.println("Theme color checks passed.");
    }
}
