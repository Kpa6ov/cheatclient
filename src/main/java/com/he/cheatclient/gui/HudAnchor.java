// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

/**
 * Screen and widget use the same point. All dimensions are already scaled GUI
 * pixels. The saved position is a signed delta, not the clamped display result:
 * shrinking a window temporarily must not destroy the layout for a larger one.
 */
public enum HudAnchor {
    TOP_LEFT("Top Left"), TOP_CENTER("Top Center"), TOP_RIGHT("Top Right"),
    MIDDLE_LEFT("Middle Left"), CENTER("Center"), MIDDLE_RIGHT("Middle Right"),
    BOTTOM_LEFT("Bottom Left"), BOTTOM_CENTER("Bottom Center"), BOTTOM_RIGHT("Bottom Right");

    private static final HudAnchor[] GRID = values();
    static final String SETTING = "HUD Anchor";
    // Only a persistence marker for old layouts, never a tenth choice in the grid.
    static final String LEGACY = "Legacy";
    private final String label;

    HudAnchor(String label) { this.label = label; }

    public String label() { return label; }
    public static HudAnchor at(int index) { return GRID[index]; }

    static String[] modes() {
        String[] result = new String[GRID.length + 1];
        for (HudAnchor point : GRID) result[point.ordinal()] = point.label;
        result[GRID.length] = LEGACY;
        return result;
    }

    static HudAnchor fromLabel(String value) {
        for (HudAnchor point : GRID) if (point.label.equals(value)) return point;
        return null;
    }

    int column() { return ordinal() % 3; }
    int row() { return ordinal() / 3; }

    HudAnchor centered(boolean horizontal, boolean vertical) {
        return at((vertical ? 1 : row()) * 3 + (horizontal ? 1 : column()));
    }

    int baseX(int screen, int width) { return base(column(), screen, width); }
    int baseY(int screen, int height) { return base(row(), screen, height); }

    // Round the two centers exactly like the editor's guide and snap functions.
    private static int base(int point, int screen, int size) {
        return switch (point) {
            case 0 -> 0;
            case 1 -> screen / 2 - size / 2;
            default -> screen - size;
        };
    }

    static int constrain(int coordinate, int screen, int size) {
        return Math.clamp(coordinate, 0, Math.max(0, screen - size));
    }

    // Before anchors, the player used screenCenter + oldOffset + (defaultWidth - width)/2.
    // The bundled Inter Medium at the former default 75% gave a 244 px reference width.
    static int legacyMediaX(int x) { return x + 244 / 2; }
    static int legacyMediaY(int y, int percent) {
        return y + Math.round(75 * Math.clamp(percent, 50, 200) / 100f) / 2;
    }
}
