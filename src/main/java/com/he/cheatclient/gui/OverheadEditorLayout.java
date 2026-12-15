package com.he.cheatclient.gui;

import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Single source for the editor's visible and clickable bounds, in logical screen pixels. */
final class OverheadEditorLayout {
    private static final int LIST_TOP = 66, ROW_HEIGHT = 26;

    record Box(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        int cx() { return x + w / 2; }
        int cy() { return y + h / 2; }
        boolean contains(double mx, double my) {
            return mx >= x && mx < right() && my >= y && my < bottom();
        }
    }

    final GuiMetrics g;
    final boolean stacked;
    final int rows;
    final Box panel, done, scene, high, names, style, armor, offhand, enchants, ping, prefix;
    final Box scale, opacity, defaults, list, clear;
    private final int rightX, rightY;

    OverheadEditorLayout(int width, int height, float zoom, float opening) {
        stacked = width < height * 1.30f;
        int w = stacked ? 368 : 724, h = stacked ? 718 : 444;
        float fit = Math.min(1f, Math.min((width - 8f) / w, (height - 8f) / h));
        g = GuiMetrics.of(Math.min(fit, fit * zoom));
        panel = new Box((width - g.dp(w)) / 2, (height - g.dp(h)) / 2 + g.dp(4 * (1 - opening)),
                g.dp(w), g.dp(h));
        done = box(w - 98, 10, 82, 26);
        scene = box(16, 58, 336, 136);
        high = box(16, 230, 198, 24);
        names = box(226, 230, 126, 24);
        style = box(222, 262, 130, 24);
        armor = box(16, 292, 92, 24);
        offhand = box(116, 292, 112, 24);
        enchants = box(236, 292, 116, 24);
        ping = box(16, 322, 158, 24);
        prefix = box(184, 322, 168, 24);
        scale = box(158, 356, 148, 24);
        opacity = box(158, 390, 148, 24);

        rightX = stacked ? 16 : 372;
        rightY = stacked ? 436 : 58;
        rows = stacked ? 6 : 10;
        defaults = column(218, 0, 118, 24);
        list = column(0, LIST_TOP, 336, rows * ROW_HEIGHT);
        clear = column(228, 80 + rows * ROW_HEIGHT, 108, 24);
    }

    Box box(int x, int y, int w, int h) {
        return new Box(panel.x + g.dp(x), panel.y + g.dp(y), g.dp(x + w) - g.dp(x), g.dp(y + h) - g.dp(y));
    }

    Box column(int x, int y, int w, int h) { return box(rightX + x, rightY + y, w, h); }
    Box weapon(int i) { return box(16 + 85 * i, 200, 81, 24); }
    Box tab(int i) { return column(68 * i, 32, 64, 24); }

    // Both rows select the same category; only the right row includes armor.
    boolean selects(int i, double mx, double my) {
        return tab(i).contains(mx, my) || (i > 0 && weapon(i - 1).contains(mx, my));
    }

    // Round at the same origin as the viewport. An exactly full list must not scroll by one pixel.
    private int rowY(int i) { return panel.y + g.dp(rightY + LIST_TOP + ROW_HEIGHT * i); }

    Box row(int i, int offset) {
        int top = rowY(i);
        return new Box(list.x, top - offset, list.w - g.dp(8), rowY(i + 1) - top);
    }

    int limit(int size) { return Math.max(0, rowY(size) - list.bottom()); }
    int first(int offset) { return Math.max(0, (int) (offset / (ROW_HEIGHT * g.u)) - 1); }

    int hit(int size, int offset, double mx, double my) {
        if (list.contains(mx, my)) {
            for (int i = first(offset); i < size; i++) {
                Box b = row(i, offset);
                if (b.y >= list.bottom()) break;
                if (b.contains(mx, my)) return i;
            }
        }
        return -1;
    }

    static void drag(NumberSetting setting, Box track, double mx) {
        double f = Math.clamp((mx - track.x) / Math.max(1, track.w - 1), 0.0, 1.0);
        double value = f * (setting.max - setting.min);
        if (setting.step > 0) value = Math.round(value / setting.step) * setting.step;
        setting.set(setting.min + value);
    }

    // The catalogue supplies the rows. A legacy profile can select existing rows,
    // but must never add incompatible IDs or count duplicate selections twice.
    static List<String> selected(List<String> options, List<String> saved) {
        var checked = new HashSet<>(saved);
        return options.stream().filter(checked::contains).toList();
    }

    static void toggle(StringListSetting setting, String id) {
        // Edit the full profile, not the visible subset: other worlds may need hidden IDs.
        var changed = new ArrayList<>(setting.get());
        if (!changed.removeIf(id::equals)) changed.add(id);
        setting.set(changed);
    }
}
