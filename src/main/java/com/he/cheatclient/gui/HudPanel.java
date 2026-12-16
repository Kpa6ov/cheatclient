// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

/** Session-only placement. No module settings or widget history belong to the panel. */
final class HudPanel {
    static final int WIDTH = 152, ROW = 18, INSET = 3;
    static final int LIST_TOP = 49, LIST_RESERVED = 151;
    // Keep room for the group command even without a selection: going back must not change the scroll.
    static final int MIN_HEIGHT = LIST_RESERVED + ROW, MAX_HEIGHT = LIST_RESERVED + 17 * ROW;
    private static final int TAB_WIDTH = 56, TAB_HEIGHT = ROW - 1, SNAP = 10;

    // Fractions of the available travel keep either dock attached across resize/GUI scale.
    private double horizontal, vertical;

    record Frame(int x, int y, int w, int h, boolean collapsed) {
        boolean contains(double px, double py) {
            int margin = collapsed ? 0 : INSET;
            return px >= x + margin && px < x + w - margin && py >= y + margin && py < y + h - margin;
        }

        boolean grip(double px, double py) {
            return !collapsed && contains(px, py) && px < x + 57 && py < y + 27;
        }

        int rows() { return Math.max(0, (h - LIST_RESERVED) / ROW); }
    }

    record Grab(double dx, double dy) {}

    Frame frame(int width, int height, boolean collapsed) {
        int w = Math.min(WIDTH, width), h = Math.min(MAX_HEIGHT, height);
        int x = (int)Math.round((width - w) * horizontal);
        int y = (int)Math.round((height - h) * vertical);
        if (!collapsed && w == WIDTH && h >= MIN_HEIGHT) return new Frame(x, y, w, h, false);

        // Even a transient tiny resize must leave the entire restore button in view.
        int tw = Math.min(TAB_WIDTH, w), th = Math.min(TAB_HEIGHT, h);
        int pad = Math.min(4, (w - tw) / 2);
        int tx = x + pad + (int)Math.round((w - tw - 2 * pad) * horizontal);
        return new Frame(tx, y + Math.min(4, h - th), tw, th, true);
    }

    Grab grab(Frame frame, double px, double py) {
        return frame.grip(px, py) ? new Grab(px - frame.x, py - frame.y) : null;
    }

    void move(Grab grab, double px, double py, int width, int height) {
        int travel = width - WIDTH;
        if (travel > 0) {
            double x = px - grab.dx;
            int threshold = Math.min(SNAP, travel / 4);
            horizontal = x <= threshold ? 0 : x >= travel - threshold ? 1 : x / travel;
        }
        // A shorter window temporarily has no vertical travel; retain the user's last position.
        if (height > MAX_HEIGHT) vertical = Math.clamp((py - grab.dy) / (height - MAX_HEIGHT), 0.0, 1.0);
    }

    /** GLFW sends repeat presses to whichever screen is current, including a newly restored parent. */
    static final class Escape {
        enum Action { NONE, BLUR, PREVIEW, LIST }
        private boolean down, closing;

        Action press(boolean typing, boolean preview, boolean inspecting) {
            if (down) return Action.NONE;
            down = true;
            if (typing) return Action.BLUR;
            if (preview) return Action.PREVIEW;
            if (inspecting) return Action.LIST;
            closing = true;
            return Action.NONE;
        }

        boolean closing() { return closing; }

        // A child screen can return on key-down. Its repeats belong to the child, not HUD.
        void blockUntilRelease() { down = true; closing = false; }

        boolean release() {
            boolean close = closing;
            down = closing = false;
            return close;
        }
    }
}
