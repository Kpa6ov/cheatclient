// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

/** Headless regression checks: deliberately no Minecraft, GL, or configuration files. */
public final class HudAnchorCheck {
    private HudAnchorCheck() {}

    public static void main(String[] args) {
        int[][] screens = {{632,341}, {960,540}, {980,600}, {633,343}, {320,240}};
        int[][] cards = {{244,100}, {244,66}, {156,224}};
        int[] scales = {50,75,100,125,150,200};
        assert HudAnchor.values().length == 9;
        assert HudAnchor.fromLabel(HudAnchor.LEGACY) == null;
        assert HudAnchor.fromLabel("corrupt") == null;
        assert HudAnchor.TOP_CENTER.baseX(632,244) == 194;
        assert HudAnchor.TOP_CENTER.baseY(341,100) + 10 == 10;
        int cases = 0;
        for (int i = 0; i < 9; i++) {
            HudAnchor point = HudAnchor.at(i);
            assert HudAnchor.fromLabel(point.label()) == point;
            assert HudAnchor.modes()[i].equals(point.label());
            assert point.centered(true,true) == HudAnchor.CENTER;
            assert point.centered(true,false) == HudAnchor.at(i / 3 * 3 + 1);
            assert point.centered(false,true) == HudAnchor.at(3 + i % 3);
            for (int[] screen : screens) for (int[] card : cards) for (int scale : scales) {
                int w = Math.round(card[0] * scale / 100f);
                int h = Math.round(card[1] * scale / 100f);
                checkAxis(point.baseX(screen[0], w), i % 3, screen[0], w);
                checkAxis(point.baseY(screen[1], h), i / 3, screen[1], h);
                cases++;
            }
        }
        // Old MediaPlayer: -122 was its centered default, not an arbitrary offset.
        assert HudAnchor.legacyMediaX(-122) == 0;
        assert HudAnchor.legacyMediaX(-42) == 80;
        assert HudAnchor.legacyMediaY(-120,75) == -92;
        assert HudAnchor.legacyMediaY(-120,100) == -83;
        for (int oldWidth = 100; oldWidth <= 750; oldWidth++) {
            int oldLeft = 480 - 82 + Math.round((244 - oldWidth) / 2f);
            int center = oldLeft + oldWidth / 2;
            assert center == 480 + HudAnchor.legacyMediaX(-82);
        }
        System.out.println("HudAnchorCheck OK: " + cases + " screen/card/scale/anchor combinations");
    }

    /** Reuse the real package-private anchor transform for animated widget bounds. */
    public static void checkFrame(int screenWidth, int screenHeight, int width, int height) {
        for (HudAnchor point : HudAnchor.values()) {
            checkAxis(point.baseX(screenWidth, width), point.column(), screenWidth, width);
            checkAxis(point.baseY(screenHeight, height), point.row(), screenHeight, height);
        }
    }

    private static void checkAxis(int base, int point, int screen, int size) {
        // Zero offset aligns the two matching points, to within 1/2 GUI pixel.
        assert Math.abs(base + size * point * 0.5 - screen * point * 0.5) <= 0.5;
        int end = Math.max(0, screen - size);
        assert HudAnchor.constrain(base - 8192, screen, size) == 0;
        assert HudAnchor.constrain(base + 8192, screen, size) == end;
        if (screen < size) {
            assert HudAnchor.constrain(base, screen, size) == 0;
            return;
        }
        // A drag converts the new screen position back to a signed anchor offset.
        for (int desired : new int[]{0, end/3, end/2, end}) {
            int delta = desired - base;
            assert HudAnchor.constrain(base + delta, screen, size) == desired;
        }
        if (end >= 24) {
            int delta = point == 2 ? -10 : 10;
            assert HudAnchor.constrain(base + delta, screen, size) == base + delta;
        }
    }
}
