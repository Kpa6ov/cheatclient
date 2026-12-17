package com.he.cheatclient.gui;

/** One row of navigation. Only inline pages can be selected or persisted;
 * Statistics and Gallery are links whose parent retains its original page. */
final class ClickGuiTabBar {
    enum Tab { MODULES, ACCOUNTS, CONFIGS, HUD }
    enum Entry {
        MODULES("Модули", Tab.MODULES), ACCOUNTS("Аккаунты", Tab.ACCOUNTS),
        CONFIGS("Конфиги", Tab.CONFIGS), STATISTICS("Статистика", null),
        GALLERY("Галерея", null), HUD("HUD", Tab.HUD);
        final String label;
        final Tab page;
        Entry(String label, Tab page) { this.label = label; this.page = page; }
    }

    private static final Entry[] ORDER = Entry.values();
    static final int COUNT = ORDER.length;
    static Entry entry(int i) { return ORDER[i]; }

    private final int[] left = new int[COUNT], widths = new int[COUNT];
    private int y, height, end, right;

    /** All positions are in logical GUI pixels, using the same rounded metrics as the font. */
    void layout(int start, int right, int y, int height, int requestedPad, int requestedGap,
                int[] measured) {
        this.y = y;
        this.height = height;
        this.right = Math.max(start, right);
        int room = this.right - start, text = 0;
        for (int i = 0; i < COUNT; i++) text += measured[i];
        // Prioritize legible labels over decoration in a constrained viewport.
        int gap = Math.min(requestedGap, Math.max(0, room - text) / (COUNT - 1));
        int pad = Math.min(requestedPad, Math.max(0, room - text - (COUNT - 1) * gap) / (2 * COUNT));
        int x = start;
        int hud = COUNT - 1;
        int rest = room - Math.min(room, measured[hud]);
        int weight = text - measured[hud];
        for (int i = 0; i < COUNT; i++) {
            int w = measured[i] + 2 * pad;
            if (text > room) {
                // In an unusually small viewport reserve HUD, share remaining text space.
                if (i == hud) w = Math.min(room, measured[i]);
                else {
                    w = weight == 0 ? 0 : (int)((long)rest * measured[i] / weight);
                    rest -= w;
                    weight -= measured[i];
                }
            }
            left[i] = x;
            widths[i] = w;
            x += w;
            if (i + 1 < COUNT) x += gap;
        }
        end = x;
    }

    int x(int i) { return left[i]; }
    int width(int i) { return widths[i]; }
    int y() { return y; }
    int height() { return height; }
    int hintRoom(int gap) { return Math.max(0, right - end - gap); }
    boolean contains(int i, double px, double py) {
        return px >= x(i) && px < x(i) + width(i) && py >= y && py < y + height;
    }
}
