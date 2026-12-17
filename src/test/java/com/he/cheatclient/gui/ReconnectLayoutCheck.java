package com.he.cheatclient.gui;

/** Geometric checks on the actual disconnect-screen placement, before pixel checks in Fabric. */
public final class ReconnectLayoutCheck {
    private ReconnectLayoutCheck() {}

    public static void run() {
        int count = 0;
        for (int[] viewport : new int[][]{{320, 240}, {640, 480}, {854, 480}, {960, 540},
                {1264, 681}, {1366, 768}, {1920, 1080}, {2560, 1440}, {3840, 2160}}) {
            for (int scale = 1; scale <= 4; scale++) {
                int w = Math.ceilDiv(viewport[0], scale), h = Math.ceilDiv(viewport[1], scale);
                if (w < 320 || h < 240) continue;
                for (int actions = 1; actions <= 3; actions++) {
                    for (int lines = 0; lines <= 512; lines++) {
                        var layout = AutoReconnectButton.layout(w, h, 9, lines * 9, actions);
                        int left = layout.autoX(), right = layout.manualX(), width = layout.buttonWidth();
                        int bottom = layout.actionsY() + actions * 24 - 4;
                        check(layout.titleY() >= 0 && layout.titleY() + 9 <= layout.reasonY());
                        check(layout.reasonHeight() >= Math.min(18, lines * 9));
                        check(layout.reasonY() + layout.reasonHeight() <= layout.actionsY());
                        check(bottom + 6 <= layout.autoY() && bottom + 6 <= layout.manualY());
                        check(left >= 4 && right >= 4 && width >= 120 && left + width <= w - 4 && right + width <= w - 4);
                        check(layout.autoY() + 20 <= h - 4 && layout.manualY() + 20 <= h - 4);
                        check(left + width + 6 <= right || layout.autoY() + 26 <= layout.manualY());
                        count++;
                    }
                }
            }
        }
        var normal = AutoReconnectButton.layout(480, 270, 9, 9, 1);
        check(normal.autoX() == 165 && normal.autoY() == 180 && normal.manualY() == 206);
        var small = AutoReconnectButton.layout(320, 240, 9, 1800, 1);
        check(small.reasonHeight() < 1800 && small.autoY() == small.manualY());
        System.out.println("ReconnectLayout: " + count + " disconnect layouts, GUI 1-4, 0-512 lines, 1-3 native actions");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("disconnect text, actions or retry controls overlap");
    }
}
