package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.crosshair.CrosshairImage;
import com.he.cheatclient.gui.crosshair.CrosshairSettings;
import com.he.cheatclient.gui.crosshair.CrosshairStore;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

import static com.he.cheatclient.gui.CrosshairEditorFiles.*;
import static com.he.cheatclient.gui.CrosshairEditorLayout.*;
import static com.he.cheatclient.gui.UiFont.*;

/** Native editor for the current snapshot; opening this screen never enables the module. */
public final class CrosshairEditorScreen extends Screen {
    private enum Modal { NONE, SAVE, DELETE, COLOR, OVERWRITE }
    private static final String[] CHANNELS = {"Красный", "Зелёный", "Синий"};
    private static final String UP = "\ue2c6", DOWN = "\ue2c4", TRASH = "\ue872";
    private final Screen parent;
    private final CrosshairStore store = CrosshairStore.get();
    private final Map<String, Anim> transitions = new HashMap<>();
    private CrosshairEditorLayout ui;
    private CrosshairSettings snapshot;
    private List<Row> rows = List.of();
    private List<String> names = List.of();
    private String selected;
    private int tab, zoom = 4, bg, sim, mx, my, first, cursor, revision;
    private long pulse;
    private boolean expanded, menu, busy, error, selecting;
    private String notice = "", hint = "", warning = "";
    private Row dragging, focusedRange;
    private Modal modal = Modal.NONE;
    private CrosshairEditorField input;
    private String colorKey, colorLabel;
    private int color, channel = -1;
    private Path overwrite;

    public CrosshairEditorScreen(Screen parent) {
        super(Text.literal("Crosshair Editor"));
        this.parent = parent;
    }

    @Override protected void init() {
        release();
        if (snapshot == null) selected = store.selected();
        refresh();
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void close() { client.setScreen(parent); }
    @Override public void removed() {
        revision++;
        busy = false;
        release();
        store.clearBackground();
        super.removed();
    }

    private void refresh() {
        focusedRange = null;
        snapshot = store.current();
        names = store.presets();
        if (selected == null || !names.contains(selected)) selected = store.selected();
        reflow();
    }

    private void reflow() {
        rows = rows(snapshot, tab);
        ui = new CrosshairEditorLayout(width, height, Theme.uiScale, rows);
    }

    private void edit(String key, Object value) {
        CrosshairSettings changed = snapshot.with(key, value);
        if (changed == snapshot) return;
        store.setCurrent(changed);
        snapshot = store.current();
        if (dragging == null && focusedRange == null) reflow();
        note("", false);
    }

    private void loaded(String name, String message) {
        tab = sim = 0;
        pulse = 0;
        selected = name;
        refresh();
        note(message, false);
    }

    private void note(String value, boolean failed) {
        notice = value;
        error = failed;
    }

    private boolean deletable() { return selected != null && names.indexOf(selected) >= 4; }
    private boolean blocked() { return modal != Modal.NONE || menu || busy; }
    private boolean hot(Box b) { return !blocked() && b.contains(mx, my); }
    private Box presetBox() { return ui.presets(selected != null && selected.length() > 9); }
    private Box view() { return expanded ? ui.big : ui.stage; }
    private boolean canTest() { return snapshot.flag("charge") || snapshot.flag("hit"); }
    private int dp(int px) { return ui.g.dp(px); }
    private int radius(int r) { return ui.g.radius(Theme.preset == Theme.Preset.MONO ? Math.min(2, r) : r); }
    private static int ink(int c) {
        int luminance = (c >> 16 & 255) * 30 + (c >> 8 & 255) * 59 + (c & 255) * 11;
        return luminance > 13800 ? 0xff141322 : 0xffffffff;
    }
    private static String hex(int c) { return String.format(Locale.ROOT, "#%06X", c & 0xffffff); }

    private float transition(String key, boolean active) {
        Anim anim = transitions.computeIfAbsent(key, k -> new Anim(active ? 1 : 0, 145));
        anim.target(active ? 1 : 0);
        return anim.value();
    }

    private void surface(DrawContext c, Box b, int r, int fill, int edge) {
        if (fill != 0) Theme.rounded(c, b.x(), b.y(), b.w(), b.h(), radius(r), fill);
        if (edge != 0) Theme.border(c, b.x(), b.y(), b.w(), b.h(), radius(r), edge);
    }

    private void text(DrawContext c, UiFont f, Box b, String value, int color, int align) {
        String clipped = f.trim(textRenderer, value, b.w());
        if (!clipped.equals(value) && b.contains(mx, my) && (modal == Modal.NONE || ui.dialog.contains(mx, my)))
            hint = value;
        int baseline = f.baselineInBox(b.y(), b.h());
        if (align < 0) f.drawBaseline(c, textRenderer, clipped, b.x(), baseline, color);
        else if (align > 0) f.drawRightBaseline(c, textRenderer, clipped, b.right(), baseline, color);
        else f.drawCenteredBaseline(c, textRenderer, clipped, b.cx(), baseline, color);
    }

    private void icon(DrawContext c, String glyph, int x, int y, int size, int color) {
        UiFont font = size > 22 ? CROSS_LOGO : CROSS_ICON;
        font.drawCenteredY(c, textRenderer, glyph, x, y, color);
    }

    private void action(DrawContext c, Box b, String label, String glyph, int foreground) {
        int spacing = glyph.isEmpty() ? 0 : dp(25);
        int w = Math.min(NAME_BOLD.width(textRenderer, label), b.w() - spacing - dp(4));
        int left = b.cx() - (w + spacing) / 2;
        if (spacing != 0) icon(c, glyph, left + dp(8), b.cy(), 18, foreground);
        text(c, NAME_BOLD, new Box(left + spacing, b.y(), w + 1, b.h()), label, foreground, -1);
    }

    private void button(DrawContext c, Box b, String label, String glyph, boolean primary) {
        float hover = transition("button:" + label, b.contains(mx, my) && (modal != Modal.NONE || !blocked()));
        int fill = primary ? Theme.mix(Theme.ACCENT, 0xffffffff, .09f * hover) : Theme.SURFACE_ALT;
        surface(c, b, 9, fill, primary ? 0 : Theme.mix(Theme.SLIDER_BG, Theme.ACCENT, hover));
        action(c, b, label, glyph, primary ? ink(fill) : Theme.TEXT);
    }

    @Override public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        mx = mouseX;
        my = mouseY;
        hint = "";
        if (snapshot != store.current()) {
            selected = store.selected();
            refresh();
        }
        float old = UiFont.scale();
        UiFont.setScale(ui.g.u);
        try {
            c.fill(0, 0, width, height, Theme.alpha(Theme.BACKGROUND, 255));
            if (expanded) {
                stage(c);
                return;
            }
            header(c);
            for (Box b : List.of(ui.shapes, ui.center, ui.settings))
                surface(c, b, 17, Theme.SURFACE, Theme.BORDER);
            shapes(c);
            preview(c);
            settings(c);
            footer(c);
            if (menu) drawMenu(c);
            if (modal != Modal.NONE) dialog(c);
            else if (!menu && !hint.isEmpty() && !busy) tooltip(c);
        } finally { UiFont.setScale(old); }
    }

    private void header(DrawContext c) {
        Box logo = ui.box(0, 0, 47, 47);
        surface(c, logo, 13, Theme.alpha(Theme.ACCENT, 36), 0);
        icon(c, "\ue55c", logo.cx(), logo.cy(), 27, Theme.ACCENT);
        text(c, CROSS_TITLE, ui.box(57, 0, 360, 29), "Crosshair Editor", Theme.TEXT, -1);
        text(c, NAME, ui.box(57, 28, 230, 19), "CheatClient   /   Render", Theme.TEXT_DIM, -1);
        Box b = presetBox();
        surface(c, b, 9, Theme.SURFACE_ALT, hot(b) || menu ? Theme.ACCENT : Theme.SLIDER_BG);
        text(c, NAME_BOLD, new Box(b.x() + dp(15), b.y(), b.w() - dp(38), b.h()),
                selected == null ? "Текущий" : selected, Theme.TEXT, -1);
        icon(c, menu ? "\ue5ce" : "\ue5cf", b.right() - dp(12), b.cy(), 16, Theme.TEXT);
        button(c, ui.reset, "", "\ue166", false);
        if (hot(ui.reset)) hint = "Сбросить настройки";
        button(c, ui.save, "Сохранить", "\ue161", true);
    }

    private void shapes(DrawContext c) {
        text(c, TITLE_BOLD, ui.box(19, 88, 186, 25), "Форма прицела", Theme.TEXT, -1);
        int shape = snapshot.integer("shape");
        for (int i = 0; i < 8; i++) {
            Box b = ui.shape(i);
            float active = transition("shape" + i, shape == i || hot(b));
            int fill = Theme.mix(Theme.SURFACE_ALT, Theme.mix(Theme.SURFACE, Theme.ACCENT, .12f), active);
            surface(c, b, 9, fill, Theme.alpha(Theme.ACCENT, Math.round(255 * active)));
            int color = Theme.mix(Theme.mix(Theme.TEXT, Theme.TEXT_DIM, .24f), Theme.ACCENT, active);
            CrosshairPreview.thumbnail(c, b, i, ui.g, color);
            text(c, NAME_BOLD, new Box(b.x(), b.cy() + dp(12), b.w(), dp(20)), SHAPES[i], color, 0);
        }
        boolean active = shape == 8 || hot(ui.upload);
        surface(c, ui.upload, 9, active ? Theme.alpha(Theme.ACCENT, 24) : 0, active ? Theme.ACCENT : Theme.SLIDER_BG);
        action(c, ui.upload, "Загрузить PNG", UP, Theme.ACCENT);
        if (hot(ui.upload)) hint = "PNG до 2 МБ и 2048 × 2048. Можно перетащить файл в окно";
    }

    private void preview(DrawContext c) {
        text(c, TITLE_BOLD, ui.box(257, 87, 206, 25), "Предпросмотр", Theme.TEXT, -1);
        int live = Theme.categoryColor(0xff84e4ba);
        Box badge = ui.box(677, 87, 184, 25);
        String label = "В реальном времени";
        text(c, TAB_BOLD, badge, label, live, 1);
        Theme.circle(c, badge.right() - TAB_BOLD.width(textRenderer, label) - dp(10), badge.cy(), dp(3), live);
        stage(c);
        text(c, OVERHEAD, ui.bottomBox(253, 600, 96, 30), "Фон", Theme.TEXT, -1);
        text(c, NAME_BOLD, ui.backgroundName(), bg == 5 ? "Сменить фото" : BACKGROUNDS[bg],
                bg == 5 && hot(ui.backgroundName()) ? Theme.ACCENT : Theme.TEXT_DIM, 1);
        CrosshairImage custom = store.background();
        for (int i = 0; i < 6; i++) {
            Box b = ui.world(i);
            if (i == 5 && custom == null) {
                surface(c, b, 9, Theme.SURFACE_ALT, hot(b) ? Theme.ACCENT : 0);
                text(c, TAB_BOLD, b, "+ Свой", Theme.TEXT, 0);
                if (hot(b)) hint = "Свой фон: PNG или JPEG до 15 МБ";
                continue;
            }
            CrosshairPreview.backdrop(c, b, i, custom);
            Theme.gradient(c, b.x(), b.y() + b.h()/4, b.w(), b.h() - b.h()/4, radius(7), 0xff070811, 0, 224, false);
            CrosshairPreview.corners(c, b, radius(9), Theme.alpha(Theme.SURFACE, 255));
            int edge = i == bg ? Theme.ACCENT : hot(b) ? Theme.TEXT_DIM : Theme.SLIDER_BG;
            surface(c, b, 9, 0, edge);
            if (i == bg && dp(2) >= 2) surface(c, b.inset(1), 8, 0, edge);
            text(c, TAB_BOLD, new Box(b.x(), b.bottom() - dp(25), b.w(), dp(20)), BACKGROUNDS[i], 0xffffffff, 0);
        }
    }

    private void stage(DrawContext c) {
        Box view = view();
        CrosshairImage custom = store.background();
        if (bg == 5 && custom == null) bg = 0;
        CrosshairPreview.backdrop(c, view, bg, custom);
        CrosshairPreview.aim(c, view, zoom, snapshot, store.image(snapshot), sim, pulse);
        CrosshairPreview.corners(c, view, radius(11), Theme.alpha(expanded ? Theme.BACKGROUND : Theme.SURFACE, 255));
        Box expand = ui.expand(view);
        surface(c, expand, 9, hot(expand) ? 0xff414255 : 0xc910121d, 0);
        icon(c, expanded ? "\ue5d1" : "\ue5d0", expand.cx(), expand.cy(), 22, 0xffffffff);
        if (hot(expand)) hint = "Развернуть или свернуть (Esc)";
        surface(c, ui.zoomBar(view), 10, 0xe810121d, 0);
        for (int i = 0; i < 4; i++) {
            Box b = ui.zoom(view, i);
            boolean on = zoom == 1 << i || hot(b);
            if (on) surface(c, b, 7, 0xff414255, 0);
            text(c, NAME_BOLD, b, (1 << i) + "×", on ? 0xffffffff : 0xffc6c7d7, 0);
        }
    }

    private void segments(DrawContext c, Box group, String[] labels, int selectedIndex) {
        surface(c, group, 9, Theme.BACKGROUND, 0);
        for (int i = 0; i < labels.length; i++) {
            Box b = ui.segment(group, i);
            float on = transition("segment:" + labels[i], selectedIndex == i);
            int alpha = Math.max(hot(b) ? 96 : 0, Math.round(255 * on));
            if (alpha > 0) surface(c, b, 6, Theme.alpha(Theme.SLIDER_BG, alpha), 0);
            text(c, NAME_BOLD, b, labels[i], Theme.mix(Theme.TEXT_DIM, Theme.TEXT, hot(b) ? 1 : on), 0);
        }
    }

    private void track(DrawContext c, Box rail, double ratio, int tint) {
        int h = Math.max(1, dp(4)), y = rail.cy() - h / 2;
        int x = rail.at(ratio), pad = dp(6);
        Theme.pill(c, rail.x() - pad, y, rail.w() + 2 * pad, h, Theme.SLIDER_BG);
        // Clip a fixed-size fill: moving the handle must not allocate a texture for each possible width.
        if (x > rail.x() - pad) {
            c.enableScissor(rail.x() - pad, y, x, y + h);
            try { Theme.pill(c, rail.x() - pad, y, rail.w() + 2 * pad, h, tint); }
            finally { c.disableScissor(); }
        }
        Theme.knob(c, x, rail.cy(), dp(20), tint);
    }

    private void settings(DrawContext c) {
        text(c, TITLE_BOLD, ui.box(913, 88, 158, 25), "Настройки", Theme.TEXT, -1);
        text(c, NAME_BOLD, ui.box(1073, 88, 118, 25), SHAPES[snapshot.integer("shape")], Theme.TEXT_DIM, 1);
        segments(c, ui.tabs, TABS, tab);
        for (Row row : rows) {
            Box b = row.box(ui);
            String key = row.key();
            int y = row.y();
            int label = hot(b) ? Theme.ACCENT : Theme.TEXT;
            switch (row.kind()) {
                case RANGE -> {
                    double v = snapshot.number(key);
                    text(c, NAME, ui.box(913, y, 208, 25), row.label(), label, -1);
                    Box out = ui.box(1133, y, 58, 25);
                    surface(c, out, 6, Theme.SURFACE_ALT, row == focusedRange ? Theme.ACCENT : 0);
                    text(c, NAME, out, row.format(v), Theme.TEXT, 0);
                    track(c, row.track(ui), (v - row.min()) / (row.max() - row.min()), Theme.ACCENT);
                }
                case TOGGLE -> {
                    float on = transition("toggle:" + key, snapshot.flag(key));
                    text(c, NAME, ui.box(913, y, 234, 19), row.label(), label, -1);
                    Box pill = ui.box(1157, y, 34, 19);
                    Theme.pill(c, pill.x(), pill.y(), pill.w(), pill.h(), Theme.mix(Theme.SLIDER_BG, Theme.ACCENT, on));
                    int d = dp(13), pad = (pill.h() - d)/2;
                    float left = pill.x() + pad + on * (pill.w() - 2*pad - d);
                    Theme.circle(c, left + d/2f, pill.y() + pill.h()/2f, d/2f,
                            Theme.mix(Theme.TEXT_DIM, ink(Theme.ACCENT), on));
                }
                case COLOR -> {
                    text(c, NAME, ui.box(913, y, 162, 29), row.label(), label, -1);
                    int value = snapshot.color(key);
                    surface(c, ui.box(1081, y, 110, 29), 7, 0, hot(b) ? Theme.ACCENT : Theme.SLIDER_BG);
                    surface(c, ui.box(1090, y + 5, 19, 19), 5, value, 0x36ffffff);
                    text(c, NAME, ui.box(1117, y, 68, 29), snapshot.text(key).toUpperCase(Locale.ROOT), Theme.TEXT, -1);
                }
                case RULE -> c.fill(b.x(), b.y(), b.right(), b.y() + 1, Theme.BORDER);
                case FILE -> text(c, NAME, b, snapshot.text("file"), Theme.TEXT_DIM, -1);
                case MODES -> segments(c, b, MODES, snapshot.integer("mode"));
                case SIMULATION -> {
                    text(c, NAME, ui.box(913, y - 28, 278, 20), row.label(), Theme.TEXT_DIM, -1);
                    segments(c, b, SIMULATION, sim);
                }
                case TEST -> {
                    if (canTest()) button(c, b, row.label(), "", false);
                    else {
                        surface(c, b, 9, Theme.SURFACE_ALT, Theme.BORDER);
                        text(c, NAME_BOLD, b, row.label(), Theme.TEXT_DIM, 0);
                        if (hot(b)) hint = "Включите маркер попадания или заряд атаки";
                    }
                }
            }
        }
    }

    private void footer(DrawContext c) {
        surface(c, ui.accent, 7, 0, hot(ui.accent) ? Theme.ACCENT : Theme.SLIDER_BG);
        surface(c, ui.bottomBox(12, 731, 19, 19), 5, Theme.ACCENT, 0x36ffffff);
        text(c, NAME, ui.bottomBox(39, 726, 69, 29), "Цвет темы", Theme.TEXT, -1);
        if (hot(ui.accent)) hint = "Изменить цвет темы всего клиента";
        boolean delete = deletable();
        String[] labels = {"Импорт", "Экспорт", "Удалить пресет"};
        for (int i = 0; i < (delete ? 3 : 2); i++) {
            Box b = ui.action(i, delete);
            action(c, b, labels[i], i == 0 ? UP : i == 1 ? DOWN : TRASH, hot(b) ? Theme.ACCENT : Theme.TEXT_DIM);
        }
        String fault = store.error();
        String note = !error && !busy && fault != null && !fault.isBlank() ? fault : notice;
        if (!note.isEmpty()) text(c, NAME, ui.bottomBox(126, 721, delete ? 731 : 876, 38), note,
                fault != null || error ? Theme.WARNING : Theme.TEXT_DIM, -1);
    }

    private void tooltip(DrawContext c) {
        int w = Math.min(width - 4, NAME.width(textRenderer, hint) + dp(22)), h = dp(30);
        Box b = new Box(Math.clamp(mx - w/2, 2, width - w - 2), my + dp(42) < height ? my + dp(11) : my - dp(39), w, h);
        surface(c, b, 7, Theme.alpha(Theme.HEADER, 255), Theme.SLIDER_BG);
        text(c, NAME, b.padX(dp(8)), hint, Theme.TEXT, 0);
    }

    private void drawMenu(DrawContext c) {
        Box b = ui.menu(names.size());
        Theme.shadow(c, b.x(), b.y(), b.w(), b.h(), radius(10));
        surface(c, b, 10, Theme.alpha(Theme.SURFACE, 255), Theme.SLIDER_BG);
        for (int i = first; i < Math.min(names.size(), first + MENU_ROWS); i++) {
            Box row = ui.menuRow(i - first);
            boolean on = names.get(i).equals(selected);
            if (row.contains(mx, my) || cursor == i) surface(c, row, 6, Theme.SLIDER_BG, 0);
            text(c, NAME, row.padX(dp(10)), names.get(i), on ? Theme.ACCENT : Theme.TEXT, -1);
        }
        if (names.size() > MENU_ROWS) {
            int thumb = Math.max(dp(15), b.h() * MENU_ROWS / names.size());
            int at = (b.h() - thumb - dp(12)) * first / (names.size() - MENU_ROWS);
            Theme.pill(c, b.right() - dp(8), b.y() + dp(6) + at, dp(3), thumb, Theme.TEXT_DIM);
        }
        if (!hint.isEmpty() && b.contains(mx, my)) tooltip(c);
    }

    private void dialog(DrawContext c) {
        c.fill(0, 0, width, height, 0xc905060b);
        boolean palette = modal == Modal.COLOR;
        Box panel = palette ? ui.chooser : ui.dialog;
        surface(c, panel, 16, Theme.alpha(Theme.SURFACE, 255), Theme.SLIDER_BG);
        String title = switch (modal) {
            case COLOR -> colorLabel;
            case SAVE -> "Сохранить пресет";
            case DELETE -> "Удалить пресет?";
            default -> "Заменить существующий файл?";
        };
        text(c, TITLE_BOLD, ui.modalBox(443, palette ? 226 : 304, 324, 25), title, Theme.TEXT, -1);
        if (input != null) {
            Box box = palette ? ui.hex : ui.field;
            surface(c, box, 9, Theme.SURFACE_ALT, input.isFocused() ? Theme.ACCENT : Theme.SLIDER_BG);
            input.paint(c, box.padX(dp(11)));
        } else {
            String name = modal == Modal.DELETE ? selected : overwrite.getFileName().toString();
            text(c, NAME, ui.field, name, Theme.TEXT, -1);
        }
        if (palette) {
            surface(c, ui.modalBox(443, 262, 40, 38), 8, color, Theme.SLIDER_BG);
            for (int i = 0; i < 3; i++) {
                int value = (color >> (16 - 8*i)) & 255;
                Box line = ui.channel(i);
                text(c, NAME, line, CHANNELS[i], Theme.TEXT, -1);
                text(c, NAME, line, Integer.toString(value), Theme.TEXT_DIM, 1);
                track(c, rgbTrack(i), value / 255.0, Theme.ACCENT);
            }
        }
        String info = warning;
        if (info.isEmpty() && palette && colorKey.equals("theme")) info = "Изменит цвет темы во всём клиенте";
        text(c, NAME, ui.modalBox(443, palette ? 456 : 386, 324, 23), info, warning.isEmpty() ? Theme.TEXT_DIM : Theme.WARNING, -1);
        button(c, palette ? ui.dismiss : ui.cancel, "Отмена", "", false);
        button(c, palette ? ui.apply : ui.submit, switch (modal) {
            case SAVE -> "Сохранить";
            case DELETE -> "Удалить";
            case COLOR -> "Применить";
            default -> "Заменить";
        }, "", true);
    }

    private static int parse(String value) {
        String digits = value.startsWith("#") ? value.substring(1) : value;
        return digits.matches("[\\da-fA-F]{6}") ? 0xff000000 | Integer.parseInt(digits, 16) : 0;
    }

    private void open(Modal kind) {
        release();
        modal = kind;
        warning = "";
        input = null;
        if (kind == Modal.SAVE || kind == Modal.COLOR) {
            boolean paint = kind == Modal.COLOR;
            input = new CrosshairEditorField(textRenderer, paint ? "#RRGGBB" : "Название", paint ? 7 : 36,
                    value -> {
                        warning = "";
                        if (paint && parse(value) != 0) color = parse(value);
                    }, reason -> warning = reason);
            if (paint) {
                input.setText(hex(color));
                input.setCursor(0, false);
                input.setCursor(7, true);
            }
        }
    }

    private void pickColor(String key, String title, int value) {
        color = value;
        colorKey = key;
        colorLabel = title;
        open(Modal.COLOR);
    }

    private void submit() {
        try {
            switch (modal) {
                case SAVE -> {
                    String name = CrosshairStore.trimName(input.getText());
                    if (name.isBlank()) { warning = "Введите название"; return; }
                    store.save(name);
                    selected = name;
                    refresh();
                    note("Пресет сохранён", false);
                }
                case DELETE -> {
                    store.delete(selected);
                    store.select("Default");
                    loaded("Default", "Пресет удалён");
                }
                case COLOR -> {
                    int value = parse(input.getText());
                    if (value == 0) { warning = "Введите цвет в формате #RRGGBB"; return; }
                    if (colorKey.equals("theme")) {
                        Theme.setAccent(value);
                        if (CheatClient.CONFIG != null) CheatClient.CONFIG.save();
                    } else edit(colorKey, hex(value));
                }
                case OVERWRITE -> load(EXPORT, overwrite);
                default -> { return; }
            }
            open(Modal.NONE);
        } catch (IllegalArgumentException ex) { warning = ex.getMessage(); }
    }

    private Box rgbTrack(int i) {
        Box b = ui.channel(i);
        return new Box(b.x() + dp(92), b.y(), b.w() - dp(138), b.h());
    }

    private void drag(double mx) {
        if (channel >= 0) {
            int v = (int) Math.round(255 * rgbTrack(channel).ratio(mx));
            int shift = 16 - 8 * channel;
            color = (color & ~(255 << shift)) | v << shift;
            input.setText(hex(color));
        } else if (dragging != null) {
            edit(dragging.key(), dragging.valueAt(ui, mx));
        }
    }

    private void release() {
        selecting = false;
        channel = -1;
        dragging = null;
    }

    private void clickModal(Click click, boolean doubled) {
        boolean paint = modal == Modal.COLOR;
        double x = click.x(), y = click.y();
        if ((paint ? ui.dismiss : ui.cancel).contains(x, y)) open(Modal.NONE);
        else if ((paint ? ui.apply : ui.submit).contains(x, y)) submit();
        else if (input != null) {
            Box b = paint ? ui.hex : ui.field;
            input.setFocused(b.contains(x, y));
            if (input.isFocused()) {
                selecting = true;
                input.point(b.padX(dp(11)), ui.g.u, click, false, doubled);
            } else if (paint) {
                for (int i = 0; i < 3; i++) {
                    if (rgbTrack(i).padX(-dp(6)).contains(x, y)) {
                        channel = i;
                        drag(x);
                        break;
                    }
                }
            }
        }
    }

    private void clickSettings(double x, double y) {
        for (int i = 0; i < TABS.length; i++) {
            if (ui.segment(ui.tabs, i).contains(x, y)) {
                tab = i;
                reflow();
                return;
            }
        }
        for (Row row : rows) {
            Box b = row.box(ui);
            if (!b.contains(x, y)) continue;
            String key = row.key();
            switch (row.kind()) {
                case RANGE -> {
                    if (row.track(ui).padX(-dp(6)).contains(x, y)) {
                        dragging = focusedRange = row;
                        drag(x);
                    }
                }
                case TOGGLE -> edit(key, !snapshot.flag(key));
                case COLOR -> pickColor(key, row.label(), snapshot.color(key));
                case MODES, SIMULATION -> {
                    for (int i = 0; i < 3; i++) {
                        if (ui.segment(b, i).contains(x, y)) {
                            if (row.kind() == Kind.MODES) edit("mode", i);
                            else sim = i;
                            return;
                        }
                    }
                }
                case TEST -> { if (canTest()) pulse = System.nanoTime(); }
                default -> {}
            }
            return;
        }
    }

    private void select(String name) {
        menu = false;
        try {
            store.select(name);
            loaded(name, "");
        } catch (IllegalArgumentException ex) { note(ex.getMessage(), true); }
    }

    private int clampFirst(int value) { return Math.clamp(value, 0, Math.max(0, names.size() - MENU_ROWS)); }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0 || busy) return true;
        release();
        focusedRange = null;
        double x = click.x(), y = click.y();
        if (modal != Modal.NONE) {
            clickModal(click, doubled);
            return true;
        }
        if (menu) {
            menu = false;
            for (int i = first; i < Math.min(first + MENU_ROWS, names.size()); i++) {
                if (ui.menuRow(i - first).contains(x, y)) { select(names.get(i)); break; }
            }
            return true;
        }
        if (ui.expand(view()).contains(x, y)) {
            expanded = !expanded;
            return true;
        }
        for (int i = 0; i < 4; i++) {
            if (ui.zoom(view(), i).contains(x, y)) { zoom = 1 << i; return true; }
        }
        if (expanded) return true;
        if (presetBox().contains(x, y)) {
            names = store.presets();
            menu = true;
            cursor = selected == null ? 0 : Math.max(0, names.indexOf(selected));
            first = clampFirst(cursor - MENU_ROWS / 2);
        } else if (ui.reset.contains(x, y)) {
            select("Default");
            if (!error) note("Настройки сброшены", false);
        } else if (ui.save.contains(x, y)) open(Modal.SAVE);
        else if (ui.upload.contains(x, y)) choose(PNG);
        else if (ui.settings.contains(x, y)) clickSettings(x, y);
        else if (ui.accent.contains(x, y)) pickColor("theme", "Цвет темы", Theme.ACCENT);
        else if (ui.action(0, deletable()).contains(x, y)) choose(IMPORT);
        else if (ui.action(1, deletable()).contains(x, y)) choose(EXPORT);
        else if (deletable() && ui.action(2, true).contains(x, y)) open(Modal.DELETE);
        else if (bg == 5 && ui.backgroundName().contains(x, y)) choose(BACKGROUND);
        else {
            for (int i = 0; i < 8; i++) {
                if (ui.shape(i).contains(x, y)) {
                    sim = 0;
                    pulse = 0;
                    edit("shape", i);
                    return true;
                }
            }
            for (int i = 0; i < 6; i++) {
                if (ui.world(i).contains(x, y)) {
                    if (i == 5 && store.background() == null) choose(BACKGROUND);
                    else bg = i;
                    return true;
                }
            }
        }
        return true;
    }

    @Override public boolean mouseDragged(Click click, double dx, double dy) {
        if (click.button() == 0) {
            if (selecting && input != null)
                input.point((modal == Modal.COLOR ? ui.hex : ui.field).padX(dp(11)), ui.g.u, click, true, false);
            else drag(click.x());
        }
        return true;
    }
    @Override public boolean mouseReleased(Click click) {
        if (click.button() == 0) release();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (menu && ui.menu(names.size()).contains(x, y)) {
            first = clampFirst(first - (int) Math.signum(vertical) * 3);
            cursor = first;
        }
        return true;
    }

    @Override public boolean keyPressed(KeyInput key) {
        if (key.isEscape()) {
            release();
            if (modal != Modal.NONE) open(Modal.NONE);
            else if (menu) menu = false;
            else if (expanded) expanded = false;
            else close();
            return true;
        }
        if (busy) return true;
        if (modal != Modal.NONE) {
            if (key.isEnter()) submit();
            else if (input != null) {
                if (key.isTab()) input.setFocused(true);
                else input.keyPressed(key);
            }
            return true;
        }
        if (menu) {
            if (key.isEnter()) select(names.get(cursor));
            else {
                if (key.key() == GLFW.GLFW_KEY_UP) cursor = Math.max(0, cursor - 1);
                if (key.key() == GLFW.GLFW_KEY_DOWN) cursor = Math.min(names.size() - 1, cursor + 1);
                first = clampFirst(Math.clamp(first, cursor - MENU_ROWS + 1, cursor));
            }
            return true;
        }
        if (focusedRange != null && !expanded && dragging == null) {
            Row r = focusedRange;
            double v = snapshot.number(r.key());
            switch (key.key()) {
                case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_DOWN -> edit(r.key(), r.stepFrom(v, -1));
                case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_UP -> edit(r.key(), r.stepFrom(v, 1));
                case GLFW.GLFW_KEY_HOME -> edit(r.key(), r.min());
                case GLFW.GLFW_KEY_END -> edit(r.key(), r.max());
                default -> { return super.keyPressed(key); }
            }
            return true;
        }
        return super.keyPressed(key);
    }

    @Override public boolean charTyped(CharInput key) {
        if (input != null && input.isFocused()) input.charTyped(key);
        return true;
    }

    @Override public void onFilesDropped(List<Path> paths) {
        if (blocked() || expanded) return;
        if (paths.size() != 1) { note("Перетащите один файл PNG или JSON", true); return; }
        Path path = paths.getFirst();
        String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".json")) load(IMPORT, path);
        else if (name.endsWith(".png")) load(PNG, path);
        else note("Нужен прицел PNG или пресет JSON", true);
    }

    private <T> void await(CompletableFuture<T> task, Consumer<T> success) {
        release();
        busy = true;
        int ticket = ++revision;
        task.whenComplete((data, failure) -> client.execute(() -> {
            if (ticket != revision || client.currentScreen != this) return;
            busy = false;
            if (failure != null) {
                Throwable cause = failure;
                while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
                note(cause instanceof IllegalArgumentException && cause.getMessage() != null
                        ? cause.getMessage() : "Не удалось обработать файл", true);
                return;
            }
            try { success.accept(data); }
            catch (IllegalArgumentException ex) { note(ex.getMessage(), true); }
        }));
    }

    private void choose(CrosshairEditorFiles operation) {
        note("Выбор файла…", false);
        await(operation.choose(), selection -> {
            if (selection == null) note("", false);
            else if (selection.overwrite()) {
                overwrite = selection.file();
                note("", false);
                open(Modal.OVERWRITE);
            } else load(operation, selection.file());
        });
    }

    private void load(CrosshairEditorFiles operation, Path path) {
        focusedRange = null;
        note("Обработка файла…", false);
        switch (operation) {
            case PNG, IMPORT -> await(operation == PNG ? store.readPng(path) : store.readJson(path), loaded -> {
                store.setCurrent(loaded);
                loaded(null, operation == PNG ? "PNG загружен" : "Импортировано. Сохрани как новый пресет.");
            });
            case BACKGROUND -> await(store.readBackground(path), loaded -> {
                bg = 5;
                note("Фон загружен", false);
            });
            case EXPORT -> await(store.writeJson(path, snapshot), unused -> note("Экспортировано в JSON", false));
        }
    }
}
