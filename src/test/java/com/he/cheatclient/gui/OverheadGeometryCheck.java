package com.he.cheatclient.gui;

public final class OverheadGeometryCheck {
    public static void main(String... args) {
        int cases = 0;
        for (int width : new int[]{240, 480, 632, 960, 980}) for (float scale : new float[]{0.7f, 1f, 1.5f})
            for (int center : new int[]{-3, 5, width / 2, width - 5, width + 3})
                for (int itemHeight : new int[]{0, 16, 45}) for (int plateHeight : new int[]{0, 17}) {
                    int itemWidth = itemHeight == 0 ? 0 : 106;
                    int plateWidth = plateHeight == 0 ? 0 : 165;
                    var b = OverheadHud.place(center, 95, 2, width - 2,
                            itemWidth, plateWidth, itemHeight, plateHeight, scale);
                    int gap = itemHeight == 0 || plateHeight == 0 ? 0 : Math.round(4 * scale);
                    if (b.height() != gap + itemHeight + plateHeight || b.itemBottom() != 95 - plateHeight - gap)
                        throw new AssertionError("incorrect vertical stack");
                    int half = b.width() / 2;
                    if (b.centerX() - half < 2 || b.centerX() - half + b.width() > width - 2)
                        throw new AssertionError("common center did not fit");
                    cases++;
                }
        // A close below-name scoreboard may project beyond the fixed pixel reserve.
        if (OverheadHud.aboveVanilla(200, 169.39f) != 165) throw new AssertionError("close scoreboard overlap");
        if (OverheadHud.aboveVanilla(200, 194f) != 174) throw new AssertionError("far vanilla minimum gap");
        System.out.println("OverheadGeometryCheck PASS: " + cases + " combinations + vanilla scoreboard clearance");
    }
}
