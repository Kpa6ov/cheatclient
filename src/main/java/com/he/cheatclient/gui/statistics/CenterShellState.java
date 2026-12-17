package com.he.cheatclient.gui.statistics;

import java.util.Arrays;

/** Input state is instance-local: returning from a details dialog must not move the page below it. */
final class CenterShellState {
    private final int[] heights = new int[5];
    private final double[] offsets = new double[5], targets = new double[5];
    private boolean down, closing;
    private static double clamp(double value, int max) {
        return Math.clamp(value, 0, Math.max(0, max));
    }

    int height(int tab) { return heights[tab]; }
    void height(int tab, int value) { heights[tab] = Math.max(0, value); }
    int top(int tab) { return (int) Math.round(offsets[tab]); }
    void reveal(int tab, int offset) { offsets[tab] = targets[tab] = Math.max(0, offset); }
    void reset() {
        Arrays.fill(heights, 0);
        Arrays.fill(offsets, 0);
        Arrays.fill(targets, 0);
    }
    void move(int tab, int viewport, double amount) {
        if (Double.isFinite(amount)) targets[tab] = clamp(targets[tab] + amount, heights[tab] - viewport);
    }
    int advance(int tab, int viewport, double elapsedMs) {
        int max = heights[tab] - viewport;
        targets[tab] = clamp(targets[tab], max);
        offsets[tab] = clamp(offsets[tab], max);
        double delta = targets[tab] - offsets[tab];
        if (Math.abs(delta) < .25) offsets[tab] = targets[tab];
        else offsets[tab] += delta * (1 - Math.exp(-Math.clamp(elapsedMs, 0, 50) / 39.0));
        return top(tab);
    }
    // A held Escape must not close multiple levels or the parent screen.
    boolean press() {
        if (down) return false;
        down = true;
        return true;
    }
    void closeOnRelease() { closing = true; }
    boolean closing() { return closing; }
    boolean release() {
        boolean close = closing;
        down = closing = false;
        return close;
    }
}
