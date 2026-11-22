package com.he.cheatclient.gui;

/**
 * Layout in design pixels of the 980x600 mockup. Every value is derived from
 * one scale factor; there are no per-metric minimums, so chrome, rows and text
 * shrink together instead of mixing 50/55/70% in one window.
 */
final class GuiMetrics {
    final float u;
    final int pad;
    final int titleH;
    final int tabsH;
    final int statusH;
    final int sideW;
    final int cardPad;
    final int headH;
    final int rowH;
    final int rowGap;
    final int sectionH;
    final int navH;
    final int searchH;
    final int tabH;
    final int gap;

    private GuiMetrics(float scale) {
        u = scale;
        pad = dp(12);
        titleH = dp(46);
        tabsH = dp(40);
        statusH = dp(28);
        sideW = dp(214);
        cardPad = dp(8);
        headH = dp(20);
        rowH = dp(20);
        rowGap = dp(6);
        sectionH = dp(24);
        navH = dp(32);
        searchH = dp(28);
        tabH = dp(24);
        gap = dp(6);
    }

    static GuiMetrics of(float scale) {
        return new GuiMetrics(Math.max(0.01f, Math.min(1f, scale)));
    }

    /** One design pixel in logical GUI pixels. */
    int dp(float designPx) {
        return Math.max(0, Math.round(designPx * u));
    }

    int radius(int designRadius) {
        return Math.max(1, dp(designRadius));
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
