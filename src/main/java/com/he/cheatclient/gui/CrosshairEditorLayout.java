package com.he.cheatclient.gui;

import com.he.cheatclient.gui.crosshair.CrosshairSettings;

import java.util.ArrayList;
import java.util.List;

/** Shared drawing/input coordinates, measured from the top left of the supplied 1210px main element. */
final class CrosshairEditorLayout {
    static final int WIDTH = 1210, HEIGHT = 760, MENU_ROWS = 12;
    static final String[] SHAPES = {"Classic", "Cross", "Dot", "Circle", "Circle Dot", "T-Shape", "Diamond", "Brackets", "PNG"};
    static final String[] BACKGROUNDS = {"Закат", "Трава", "Камень", "Снег", "Ночь", "Свой"};
    static final String[] TABS = {"Форма", "Цвет", "Эффекты"};
    static final String[] MODES = {"Свой", "Тема", "RGB"};
    static final String[] SIMULATION = {"Нет", "Цель", "Друг"};

    record Box(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        int cx() { return x + w / 2; }
        int cy() { return y + h / 2; }
        boolean contains(double mx, double my) {
            return mx >= x && mx < right() && my >= y && my < bottom();
        }
        Box inset(int pad) { return new Box(x + pad, y + pad, w - 2*pad, h - 2*pad); }
        Box padX(int pad) { return new Box(x + pad, y, w - 2*pad, h); }
        int at(double ratio) { return x + (int) Math.round(Math.clamp(ratio, 0, 1) * (w - 1)); }
        double ratio(double mx) { return Math.clamp((mx - x) / Math.max(1, w - 1), 0, 1); }
    }

    final GuiMetrics g;
    final int shrink;
    private final int modalOffset;
    final Box panel, shapes, center, settings, upload, stage, big, reset, save, tabs, accent;
    final Box dialog, field, cancel, submit, chooser, hex, apply, dismiss;

    CrosshairEditorLayout(int width, int height, float scale, List<Row> fields) {
        float fit = Math.min(1f, Math.min((width - 8f) / WIDTH, (height - 8f) / HEIGHT));
        g = GuiMetrics.of(Math.min(fit, fit * scale));
        // The HTML grid follows the controls down to a 344px minimum stage. Only use
        // intrinsic sizing when the full 1210×774 page fits, including its body padding.
        // On smaller GUIs keep all actions visible at a single stable ClickGUI scale.
        boolean desktop = width >= WIDTH + 48 && height >= 820 && g.u == 1;
        Row last = fields.getLast();
        shrink = desktop ? Math.clamp(689 - last.y() - last.height(), 0, 117) : 0;
        int top = (height - g.dp(HEIGHT)) / 2;
        int mainY = desktop ? Math.max(24, Math.ceilDiv(height - 774 + shrink, 2)) : top;
        modalOffset = top - mainY;
        panel = new Box((width - g.dp(WIDTH))/2, mainY, g.dp(WIDTH), g.dp(HEIGHT - shrink));
        shapes = box(0, 69, 224, 637 - shrink);
        center = box(238, 69, 642, 637 - shrink);
        settings = box(894, 69, 316, 637 - shrink);
        upload = bottomBox(19, 643, 186, 44);
        stage = box(253, 128, 612, 461 - shrink);
        big = new Box(0, 0, width, height).inset(Math.round(Math.min(width, height) * .03f));
        reset = box(1030, 5, 46, 38);
        save = box(1086, 5, 124, 38);
        tabs = box(913, 129, 278, 38);
        accent = bottomBox(3, 726, 107, 29);
        dialog = modalBox(420, 286, 370, 188);
        field = modalBox(443, 345, 324, 38);
        cancel = modalBox(443, 414, 104, 38);
        submit = modalBox(557, 414, 210, 38);
        chooser = modalBox(420, 208, 370, 344);
        hex = modalBox(494, 262, 273, 38);
        dismiss = modalBox(443, 492, 104, 38);
        apply = modalBox(557, 492, 210, 38);
    }

    Box box(int x, int y, int w, int h) {
        return new Box(panel.x + g.dp(x), panel.y + g.dp(y), g.dp(x + w) - g.dp(x), g.dp(y + h) - g.dp(y));
    }
    Box bottomBox(int x, int y, int w, int h) { return box(x, y - shrink, w, h); }
    Box modalBox(int x, int y, int w, int h) {
        Box spot = box(x, y, w, h);
        return new Box(spot.x, spot.y + modalOffset, spot.w, spot.h);
    }
    Box shape(int i) {
        int row = i / 2;
        int a = Math.round(row * (510 - shrink) / 4f);
        int b = Math.round((row + 1) * (510 - shrink) / 4f);
        return box(19 + 97 * (i % 2), 129 + a, 89, b - a - 8);
    }
    Box world(int i) {
        int a = Math.round(i * 620 / 6f), b = Math.round((i + 1) * 620 / 6f);
        return bottomBox(253 + a, 634, b - a - 8, 57);
    }
    Box presets(boolean wide) { return wide ? box(840, 5, 180, 38) : box(913, 5, 107, 38); }
    Box menu(int size) { return box(666, 49, 354, 12 + 32 * Math.min(size, MENU_ROWS)); }
    Box menuRow(int index) { return box(672, 55 + index * 32, 336, 32); }
    Box backgroundName() { return bottomBox(705, 600, 160, 30); }
    Box action(int index, boolean deletable) {
        int shift = deletable ? 145 : 0;
        return switch (index) {
            case 0 -> bottomBox(1023 - shift, 721, 90, 38);
            case 1 -> bottomBox(1117 - shift, 721, 90, 38);
            default -> bottomBox(1065, 721, 142, 38);
        };
    }
    Box expand(Box view) {
        return new Box(view.right() - g.dp(46), view.y + g.dp(12), g.dp(34), g.dp(34));
    }
    Box zoomBar(Box view) {
        return new Box(view.cx() - g.dp(80), view.bottom() - g.dp(51), g.dp(160), g.dp(38));
    }
    Box zoom(Box view, int i) {
        Box bar = zoomBar(view);
        int start = g.dp(4 + i * 38);
        return new Box(bar.x + start, bar.y + g.dp(4), g.dp(4 + (i + 1) * 38) - start, g.dp(30));
    }
    Box segment(Box group, int i) {
        int gap = g.dp(2), inset = g.dp(4), available = group.w - inset * 2 + gap;
        return new Box(group.x + inset + available * i / 3, group.y + inset,
                available * (i + 1) / 3 - available * i / 3 - gap, group.h - inset * 2);
    }
    Box channel(int i) { return modalBox(443, 324 + i * 44, 324, 38); }

    // The full-screen game reticle sits at framebufferPixels / 2. At 1× match that
    // pixel phase (whole/half) without moving preview chrome or any hit target.
    static double previewCenter(double logicalCenter, int zoom, int framebufferPixels, int guiScale) {
        if (zoom != 1 || framebufferPixels <= 0 || guiScale <= 0) return logicalCenter;
        double phase = (framebufferPixels & 1) * .5;
        return (Math.rint(logicalCenter * guiScale - phase) + phase) / guiScale;
    }

    enum Kind { RANGE, TOGGLE, COLOR, RULE, FILE, MODES, SIMULATION, TEST }
    record Row(Kind kind, String key, String label, int y, double min, double max, double step, String unit) {
        Box box(CrosshairEditorLayout l) { return l.box(913, y, 278, height()); }
        int height() {
            return switch (kind) {
                case RANGE -> 50;
                case RULE -> 1;
                case MODES, SIMULATION, TEST -> 38;
                case TOGGLE -> 19;
                case COLOR, FILE -> 29;
            };
        }
        Box track(CrosshairEditorLayout l) { return l.box(913, y + 28, 278, 22).padX(l.g.dp(6)); }
        double valueAt(CrosshairEditorLayout l, double mx) {
            double ticks = Math.round(track(l).ratio(mx) * (max - min) / step);
            return Math.round((min + step * ticks) * 10) / 10.0;
        }
        // A 400-step slider can be wider than the physical input grid. Arrow keys reach every step.
        double stepFrom(double value, int direction) {
            return Math.clamp(Math.round((value + direction * step) * 10) / 10.0, min, max);
        }
        String format(double value) {
            return (value == (int) value ? Integer.toString((int) value) : Double.toString(value)) + unit;
        }
    }

    /** One conditional field list controls layout, hit testing and rendering. */
    static List<Row> rows(CrosshairSettings s, int tab) {
        Fields f = new Fields();
        int t = s.integer("shape");
        boolean png = t == 8, split = t == 1 || t == 5 || t == 7;
        boolean circle = t == 3 || t == 4;
        if (tab == 0) {
            if (png) {
                f.add(Kind.FILE, "file", "", 38);
                f.slider("scale", "Масштаб", 1, 400, 1, "%");
                f.toggle("keep", "Сохранять пропорции");
                f.slider("x", "Смещение X", -64, 64, 1, " px");
                f.slider("y", "Смещение Y", -64, 64, 1, " px");
            } else {
                f.slider("size", t == 2 ? "Диаметр" : circle ? "Радиус" : "Длина", 1, 40, 1, " px");
                if (t != 2) f.slider("width", "Толщина", .5, 8, .5, " px");
                if (split) f.slider("gap", "Отступ", 0, 20, 1, " px");
            }
            if (t != 2 && !circle) f.slider("angle", "Поворот", 0, 360, 1, "°");
            f.slider("alpha", "Непрозрачность", 0, 100, 1, "%");
            if (!png && t != 2) {
                f.rule();
                if (t != 4) f.toggle("dot", "Точка в центре");
                if (s.flag("dot") || t == 4) f.slider("ds", "Диаметр точки", 1, 10, 1, " px");
                if (!circle) f.toggle("round", "Скругление");
                f.toggle("outline", "Обводка");
            }
        } else if (tab == 1) {
            if (png) f.toggle("tint", "Перекрасить PNG");
            if (!png || s.flag("tint")) {
                f.add(Kind.MODES, "mode", "", 55);
                if (s.integer("mode") == 0) f.color("color", "Цвет прицела");
                f.rule();
            }
            if (!png) {
                f.toggle("outline", "Обводка");
                if (s.flag("outline")) {
                    f.color("oc", "Цвет обводки");
                    f.slider("ow", "Толщина", .5, 4, .5, " px");
                }
            }
            f.toggle("shadow", "Мягкая тень");
        } else {
            if (!png || s.flag("tint")) {
                f.toggle("target", "Наведение на цель");
                if (s.flag("target")) f.color("tc", "Цель");
                f.toggle("friend", "Наведение на друга");
                if (s.flag("friend")) f.color("fc", "Друг");
            }
            if (split) f.toggle("dynamic", "Динамический отступ");
            f.toggle("hit", "Маркер попадания");
            f.toggle("charge", "Заряд атаки");
            f.slider("speed", "Скорость", .5, 3, .1, "×");
            f.rule();
            f.y += 25;
            f.add(Kind.SIMULATION, "sim", "Симуляция наведения", 50);
            f.add(Kind.TEST, "test", "Проверить удар", 38);
        }
        return List.copyOf(f.rows);
    }

    private static final class Fields {
        private final List<Row> rows = new ArrayList<>();
        private int y = 184;

        private void add(Kind kind, String key, String label, int advance) {
            rows.add(new Row(kind, key, label, y, 0, 0, 0, ""));
            y += advance;
        }
        private void slider(String key, String label, double min, double max, double step, String unit) {
            rows.add(new Row(Kind.RANGE, key, label, y, min, max, step, unit));
            y += 66;
        }
        private void toggle(String key, String label) { add(Kind.TOGGLE, key, label, 36); }
        private void color(String key, String label) { add(Kind.COLOR, key, label, 46); }
        private void rule() { add(Kind.RULE, "", "", 18); }
    }
}
