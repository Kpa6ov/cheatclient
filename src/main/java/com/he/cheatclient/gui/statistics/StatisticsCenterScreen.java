package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.HudEditScreen;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.ThemeScreen;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.he.cheatclient.gui.statistics.CenterShellLayout.*;
import static org.lwjgl.glfw.GLFW.*;

/** Local, read-only view over the active account's snapshot. No collection or widget activation here. */
public final class StatisticsCenterScreen extends Screen implements CenterUi.Host {
    private static final String[] NAV = {"Обзор", "Сражения", "Противники", "Аналитика", "Настройки"};
    private static final String[] ICON = {"\ue871", "\uea30", "\ue7ef", "\ue8e5", "\ue429"};
    private static final String[] PERIOD_LABELS = {"7 дней", "30 дней", "Всё время"};
    private static final int[] PERIODS = {7, 30, 0};
    private static final int MENU_ROWS = 8;
    private static final int OFFSCREEN = -1_000_000;

    private enum Layer { PAGE, SERVER, CHART, HISTORY, EXPORT }
    private record Hit(Rect bounds, Runnable action) {}

    private final Screen parent;
    private final Clock clock;
    private DeepLink pendingFight;
    private record DeepLink(String account, String server, String id) {}
    private final CenterShellSelection selection = new CenterShellSelection();
    private final CenterShellState state = new CenterShellState();
    private final CenterAnalytics analytics = new CenterAnalytics();
    private final CenterHistory history = new CenterHistory();
    private final CenterExport export = new CenterExport();
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, CenterShellField> fields = new HashMap<>();
    private final float[] hover = new float[11], active = new float[5];
    private CenterShellField focus;
    private CenterShellLayout layout;
    private CenterData.View view;
    private CenterUi canvas;
    private Layer drawn;
    private int tab, cursor, first, grab = -1;
    private boolean serverMenu, receiving, selecting, doubled, focusVisible;
    private Click press;
    private String hint = "";
    private long opened, changed, lastFrame;
    private double elapsed;

    public StatisticsCenterScreen(Screen parent) { this(parent, null); }

    /** Revalidates the linked row against the live account and server before opening it. */
    public StatisticsCenterScreen(Screen parent, String account, String server, String id) {
        this(parent);
        this.pendingFight = new DeepLink(account, server, id);
        this.tab = 1;
        this.active[0] = 0;
        this.active[1] = 1;
        this.selection.period(0);
    }

    StatisticsCenterScreen(Screen parent, Clock clock) {
        super(Text.literal("Statistics Center"));
        this.parent = parent;
        this.clock = clock;
        active[0] = 1;
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void close() { client.setScreen(parent); }

    @Override protected void init() {
        finishDrag();
        hits.clear();
        if (opened == 0) {
            opened = System.nanoTime();
            if (InputUtil.isKeyPressed(client.getWindow(), GLFW_KEY_ESCAPE)) state.press();
        }
    }

    @Override public void removed() {
        finishDrag();
        blurField();
        fields.clear();
        hits.clear();
        state.release();
        serverMenu = false;
        export.reset();
        analytics.close();
        opened = 0;
        super.removed();
    }

    private Layer layer() {
        if (export.active()) return Layer.EXPORT;
        if (history.hasModal()) return Layer.HISTORY;
        if (analytics.active()) return Layer.CHART;
        return serverMenu ? Layer.SERVER : Layer.PAGE;
    }

    private void refresh() {
        var change = selection.refresh(CenterData.source(), clock == null ? Clock.systemDefaultZone() : clock);
        if (change == CenterShellSelection.Change.ACCOUNT) {
            resetFilterState();
            export.reset();
            analytics.close();
            serverMenu = false;
        }
        view = selection.view();
        if (pendingFight != null) {
            var target = pendingFight;
            pendingFight = null;
            if (view.snapshot().available() && view.snapshot().accountId().equals(target.account())) {
                for (var fight : view.fights()) {
                    if (fight.id().equals(target.id()) && fight.server().equals(target.server())) {
                        history.openFight(fight);
                        break;
                    }
                }
            }
        }
        if (serverMenu) {
            cursor = Math.min(cursor, selection.servers().size() - 1);
            first = clampFirst(first);
        }
    }

    private void resetFilterState() {
        finishDrag();
        blurField();
        fields.clear();
        history.reset();
        state.reset();
        hits.clear();
    }

    private void finishDrag() {
        selecting = false;
        grab = -1;
        export.release();
    }

    private void blurField() {
        if (focus != null) focus.setFocused(false);
        focus = null;
        selecting = false;
    }

    private static float ease(long start, long now, float ms) {
        float t = Math.clamp((now - start) / (ms * 1_000_000f), 0f, 1f);
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }
    private float transition(float[] values, int index, boolean on, double ms) {
        float amount = (float) Math.min(1, elapsed / ms);
        return values[index] = Math.clamp(values[index] + (on ? amount : -amount), 0f, 1f);
    }

    private CenterUi canvas(DrawContext c, int mx, int my, Rect r, boolean enabled) {
        receiving = enabled;
        return canvas = new CenterUi(c, this, r.x(), r.y(), r.w(), r.h(),
                enabled ? layout.dx(mx) : OFFSCREEN, enabled ? layout.dy(my) : OFFSCREEN,
                layout.scale(), layout.ox(), layout.oy());
    }

    @Override public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        refresh();
        long now = System.nanoTime();
        elapsed = lastFrame == 0 ? 0 : Math.clamp((now - lastFrame) / 1e6, 0, 50);
        lastFrame = now;
        float open = ease(opened, now, 150);
        var fit = CenterShellLayout.fit(width, height, client.getWindow().getScaleFactor(), Theme.uiScale);
        layout = fit.offset(Math.round((1 - open) * 6 * fit.scale()));
        hits.clear();
        focusVisible = false;
        hint = "";
        drawn = layer();
        float old = UiFont.scale();
        UiFont.setScale(layout.scale());
        try {
            c.fill(0, 0, width, height, Theme.alpha(Theme.BACKGROUND, 250));
            Rect panel = new Rect(0, 0, layout.w(), layout.h());
            if (layout.scale() * client.getWindow().getScaleFactor() < .7999f) {
                if (drawn == Layer.PAGE)
                    closeButton(canvas(c, mouseX, mouseY, panel, true));
                blurField();
                UiFont.setScale(Math.min(1, width / 140f));
                UiFont.NAME.drawCenteredY(c, textRenderer, "Увеличьте окно", width/2, height/2, Theme.TEXT);
                return;
            }
            CenterUi shell = canvas(c, mouseX, mouseY, panel, drawn == Layer.PAGE);
            chrome(shell);
            int top = state.advance(tab, layout.bodyH(), elapsed);
            int slide = Math.round((1 - ease(changed, now, 180)) * 4);
            Rect r = layout.body();
            CenterUi page = canvas(c, mouseX, mouseY, new Rect(r.x(), r.y()-top+slide, r.w(), r.h()),
                    drawn == Layer.PAGE && layout.logical(r).contains(mouseX, mouseY));
            // Clipping restricts hits too. Keep rendering and registration active even when the
            // pointer is outside the viewport: the next press may arrive without a mouse-move frame.
            receiving = drawn == Layer.PAGE;
            page.pushClip(r.x(), r.y(), r.w(), r.h());
            try {
                switch (tab) {
                    case 0, 3 -> analytics.render(page, view, tab);
                    case 1, 2 -> history.render(page, view, tab);
                    case 4 -> export.render(page, view, tab);
                }
            } finally { page.popClip(); }
            scrollbar(shell);
            if (drawn != Layer.PAGE) {
                CenterUi overlay = canvas(c, mouseX, mouseY, panel, true);
                switch (drawn) {
                    case SERVER -> servers(overlay);
                    case CHART -> analytics.renderDialog(overlay);
                    case HISTORY -> history.renderModal(overlay, view);
                    case EXPORT -> export.renderDialog(overlay);
                    default -> { }
                }
            }
            if (!focusVisible) blurField();
            if (!hint.isEmpty()) drawTooltip(canvas);
            if (open < 1) c.fill(0, 0, width, height, Theme.alpha(Theme.BACKGROUND, (int) (156 * (1-open))));
        } finally {
            canvas = null;
            receiving = false;
            UiFont.setScale(old);
        }
    }

    private static int opaque(int color) { return Theme.alpha(color, 255); }

    private void icon(CenterUi ui, String glyph, int x, int y, int color) {
        UiFont.CROSS_ICON.drawCenteredY(ui.context(), textRenderer, glyph, ui.x(x), ui.y(y), color);
    }

    private void chrome(CenterUi ui) {
        boolean compact = layout.compact();
        int w = layout.w(), h = layout.h();
        int bg = opaque(Theme.BACKGROUND);
        ui.box(0, 0, w, h, 20, opaque(Theme.SLIDER_BG));
        ui.box(1, 1, w-2, h-2, 19, bg);
        int side = Theme.mix(bg, 0xff000000, .095f);
        if (compact) {
            ui.pushClip(1, 1, w-2, 64);
            try { ui.box(1, 1, w-2, h-2, 19, side); }
            finally { ui.popClip(); }
            ui.line(1, 65, w-2, 65, Theme.BORDER);
        } else {
            ui.pushClip(1, 1, 214, h-2);
            try { ui.box(1, 1, w-2, h-2, 19, side); }
            finally { ui.popClip(); }
            ui.line(215, 1, 215, h-2, Theme.BORDER);
            ui.text(28, 91, "С Т А Т И С Т И К А", 165, 10, Theme.TEXT_DIM);
        }

        int x = compact ? 15 : 21, y = compact ? 13 : 24;
        ui.box(x, y, 40, 40, 10, Theme.mix(opaque(Theme.SURFACE), Theme.ACCENT, .13f));
        UiFont.CROSS_LOGO.drawCenteredY(ui.context(), textRenderer, "\ue26b", ui.x(x+20), ui.y(y+20), Theme.ACCENT);
        ui.text(x+50, y+5, "CheatClient", compact ? 98 : 135, compact ? 16 : 18, Theme.TEXT);
        ui.text(x+50, y+25, "Statistics Center", compact ? 98 : 135, 11, Theme.TEXT_DIM);
        for (int i = 0; i < NAV.length; i++) {
            int target = i;
            nav(ui, i, layout.nav(i), NAV[i], ICON[i], () -> tab(target));
        }
        nav(ui, 5, layout.export(), "Экспорт", "\ue2c4", () -> exportFight(null));
        if (!compact) {
            ui.box(16, h-130, 184, 36, 8, opaque(Theme.SURFACE));
            ui.box(26, h-116, 6, 6, 3, Theme.ACCENT);
            ui.text(38, h-117, view.snapshot().available() ? "Локальные данные" : "Нет источника данных",
                    150, 11, Theme.TEXT_DIM);
            ui.line(16, h-75, 199, h-75, Theme.BORDER);
        }
        profile(ui, layout.profile());
        closeButton(ui);

        int left = layout.bodyX(), top = layout.bodyY();
        ui.text(left, top-69, tab == 0 ? "Общая статистика" : NAV[tab], 660, 23, Theme.TEXT);
        String subtitle = tab == 4 ? "Параметры статистики и виджетов" : selection.dates();
        ui.text(left, top-37, subtitle, 700, 12, Theme.TEXT_DIM);
        if (tab != 4) filters(ui);
    }

    private void closeButton(CenterUi ui) {
        Rect r = layout.closeButton();
        boolean hot = ui.hover(r.x(), r.y(), r.w(), r.h());
        float intensity = transition(hover, 10, hot, 120);
        if (intensity > 0) ui.box(r.x(), r.y(), r.w(), r.h(), 7, Theme.alpha(Theme.TEXT, Math.round(12 * intensity)));
        icon(ui, "\ue5cd", r.cx(), r.cy(), Theme.mix(Theme.TEXT_DIM, Theme.TEXT, intensity));
        ui.hit(r.x(), r.y(), r.w(), r.h(), this::close);
        if (hot) tooltip("Закрыть");
    }

    private void profile(CenterUi ui, Rect r) {
        CenterData.Snapshot snapshot = view.snapshot();
        String name = snapshot.accountName().isBlank() ? "Нет профиля" : snapshot.accountName();
        // Only use the current local head if its account identity agrees with the snapshot.
        if (client.player != null && client.player.getUuidAsString().equals(snapshot.accountId())
                && client.player.getName().getString().equals(snapshot.accountName())) {
            PlayerSkinDrawer.draw(ui.context(), client.player.getSkin(), ui.x(r.x()), ui.y(r.y()),
                    ui.x(r.x()+36) - ui.x(r.x()));
        } else {
            ui.box(r.x(), r.y(), 36, 36, 6, Theme.mix(opaque(Theme.SURFACE), Theme.ACCENT, .13f));
            icon(ui, "\ue7fd", r.x()+18, r.cy(), Theme.ACCENT);
        }
        ui.text(r.x()+46, r.y()+4, name, r.w()-46, 13, Theme.TEXT);
        ui.text(r.x()+46, r.y()+23, "Профиль игрока", r.w()-46, 11, Theme.TEXT_DIM);
        if (ui.hover(r.x(), r.y(), r.w(), r.h()) && ui.textWidth(name, 13) > r.w()-46) tooltip(name);
    }

    private void nav(CenterUi ui, int i, Rect b, String label, String glyph, Runnable callback) {
        boolean hot = ui.hover(b.x(), b.y(), b.w(), b.h());
        float intensity = transition(hover, i, hot, 120);
        float selected = i < 5 ? transition(active, i, tab == i, 150) : 0;
        int color = Theme.mix(Theme.mix(Theme.TEXT_DIM, Theme.TEXT, .4f + .6f*intensity), Theme.ACCENT, selected);
        if (intensity > 0) ui.box(b.x(), b.y(), b.w(), b.h(), 9, Theme.alpha(Theme.TEXT, Math.round(8 * intensity)));
        if (selected > 0) ui.box(b.x(), b.y(), b.w(), b.h(), 9, Theme.alpha(Theme.ACCENT, Math.round(40 * selected)));
        int gap = layout.compact() ? 32 : 43;
        icon(ui, glyph, b.x() + (layout.compact() ? 16 : 22), b.cy(), color);
        ui.text(b.x()+gap, b.cy()-5, label, b.w()-gap-5, layout.compact() ? 12 : 14, color);
        ui.hit(b.x(), b.y(), b.w(), b.h(), callback);
    }

    private void filters(CenterUi ui) {
        Rect b = layout.segment();
        ui.box(b.x(), b.y(), b.w(), b.h(), 10, Theme.BORDER);
        ui.box(b.x()+1, b.y()+1, b.w()-2, b.h()-2, 9, Theme.mix(opaque(Theme.BACKGROUND), 0xff000000, .24f));
        for (int i = 0; i < PERIODS.length; i++) {
            int period = PERIODS[i];
            Rect p = layout.period(i);
            boolean on = selection.period() == period;
            float amount = transition(hover, 6+i, ui.hover(p.x(), p.y(), p.w(), p.h()), 120);
            if (on) ui.box(p.x(), p.y(), p.w(), p.h(), 7, Theme.alpha(Theme.ACCENT, 40));
            ui.center(p.x()+1, p.cy()-4, PERIOD_LABELS[i], p.w()-2, 12,
                    on ? Theme.ACCENT : Theme.mix(Theme.TEXT_DIM, Theme.TEXT, amount));
            ui.hit(p.x(), p.y(), p.w(), p.h(), () -> changePeriod(period));
        }
        Rect s = layout.server();
        boolean hot = ui.hover(s.x(), s.y(), s.w(), s.h());
        float amount = transition(hover, 9, hot || serverMenu, 120);
        ui.box(s.x(), s.y(), s.w(), s.h(), 9, Theme.mix(opaque(Theme.SLIDER_BG), Theme.ACCENT, amount));
        ui.box(s.x()+1, s.y()+1, s.w()-2, s.h()-2, 8, opaque(Theme.SURFACE_ALT));
        String title = serverLabel(selection.server());
        ui.text(s.x()+12, s.cy()-5, title, s.w()-38, 13, Theme.TEXT);
        icon(ui, serverMenu ? "\ue5ce" : "\ue5cf", s.right()-15, s.cy(), Theme.TEXT_DIM);
        if (hot && ui.textWidth(title, 13) > s.w()-38) tooltip(title);
        ui.hit(s.x(), s.y(), s.w(), s.h(), () -> {
            serverMenu = true;
            cursor = Math.max(0, selection.servers().indexOf(selection.server()));
            first = clampFirst(cursor - MENU_ROWS/2);
        });
    }

    private static String serverLabel(String key) { return key.isEmpty() ? "Все серверы" : key; }

    private int clampFirst(int candidate) {
        return Math.clamp(candidate, 0, Math.max(0, selection.servers().size() - MENU_ROWS));
    }

    private void servers(CenterUi ui) {
        Rect b = layout.menu();
        List<String> options = selection.servers();
        int rows = Math.min(MENU_ROWS, options.size());
        ui.box(b.x(), b.y(), b.w(), 8 + rows*34, 10, opaque(Theme.SLIDER_BG));
        ui.box(b.x()+1, b.y()+1, b.w()-2, 6 + rows*34, 9, opaque(Theme.SURFACE));
        for (int j = 0; j < rows; j++) {
            int index = first+j, y = b.y()+4+34*j;
            String value = options.get(index), label = serverLabel(value);
            boolean hot = ui.hover(b.x()+4, y, b.w()-8, 34);
            int color = selection.server().equals(value) ? Theme.ACCENT : Theme.TEXT;
            if (hot || index == cursor) ui.box(b.x()+4, y, b.w()-8, 34, 7,
                    Theme.alpha(Theme.ACCENT, hot ? 42 : 22));
            ui.text(b.x()+13, y+12, label, b.w()-31, 13, color);
            if (hot && ui.textWidth(label, 13) > b.w()-31) tooltip(label);
            ui.hit(b.x()+4, y, b.w()-8, 34, () -> chooseServer(value));
        }
        if (rows < options.size()) {
            int size = Math.max(10, (b.h()-8)*rows / options.size());
            int top = (b.h()-8-size) * first / (options.size()-rows);
            ui.box(b.right()-5, b.y()+4+top, 3, size, 1, Theme.ACCENT);
        }
    }

    private void scrollbar(CenterUi ui) {
        Rect b = layout.thumb(state.height(tab), state.top(tab));
        if (b.h() <= 0) return;
        Rect hit = new Rect(b.x()-4, b.y(), b.w()+8, b.h());
        boolean hot = ui.hover(hit.x(), hit.y(), hit.w(), hit.h());
        ui.box(b.x(), b.y(), b.w(), b.h(), 2, hot || grab >= 0 ? Theme.ACCENT : Theme.TEXT_DIM);
        ui.hit(hit.x(), hit.y(), hit.w(), hit.h(), () -> grab = (int) Math.round(layout.dy(press.y())) - b.y());
    }

    private void drawTooltip(CenterUi ui) {
        int w = Math.min(layout.w()-24, ui.textWidth(hint, 12)+24);
        int x = Math.clamp(ui.mx()+12, 8, layout.w()-w-8);
        int y = Math.clamp(ui.my()+36 <= layout.h() ? ui.my()+10 : ui.my()-35, 4, layout.h()-34);
        ui.box(x, y, w, 30, 8, Theme.BORDER);
        ui.box(x+1, y+1, w-2, 28, 7, opaque(Theme.SURFACE));
        ui.text(x+12, y+10, hint, w-24, 12, Theme.TEXT);
    }

    private void changePeriod(int period) {
        if (selection.period() == period) return;
        selection.period(period);
        resetFilterState();
    }
    private void chooseServer(String value) {
        serverMenu = false;
        if (selection.server().equals(value)) return;
        selection.server(value);
        resetFilterState();
    }

    @Override public void tab(int next) {
        if (next < 0 || next >= NAV.length || next == tab) return;
        finishDrag();
        blurField();
        tab = next;
        changed = System.nanoTime();
        hits.clear();
    }
    @Override public void openFight(CenterData.Fight fight) { history.openFight(fight); }
    @Override public void exportFight(CenterData.Fight fight) { export.open(view, fight); }
    @Override public void openHud() { client.setScreen(new HudEditScreen(this)); }
    @Override public void openTheme() { client.setScreen(new ThemeScreen(this)); }
    @Override public void contentHeight(int value) { state.height(tab, value); }
    @Override public void tooltip(String text) { if (receiving && text != null) hint = text; }

    @Override public void hit(int x, int y, int w, int h, Runnable action) {
        if (receiving && w > 0 && h > 0) hits.add(new Hit(layout.logical(new Rect(x, y, w, h)), action));
    }
    @Override public void field(String key, int x, int y, int w, int h, String value, String placeholder,
                                Consumer<String> setter) {
        CenterShellField input = fields.computeIfAbsent(tab + ":" + key,
                k -> new CenterShellField(textRenderer, placeholder));
        if (input == focus && receiving) focusVisible = true;
        input.paint(canvas, new Rect(x, y, w, h), value, placeholder, setter);
        hit(x, y, w, h, () -> {
            focus = input;
            focus.setFocused(true);
            selecting = true;
            focus.point(press, false, doubled);
        });
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0 || layout == null || state.closing() || drawn != layer()) return true;
        var before = view;
        refresh();
        if (drawn != layer() || !selection.canDispatch(before)) return true;
        finishDrag();
        blurField();
        press = click;
        this.doubled = doubled;
        try {
            for (int i = hits.size()-1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (!hit.bounds.contains(click.x(), click.y())) continue;
                hit.action.run();
                if (tab == 4 && drawn == Layer.PAGE && layer() == Layer.PAGE && client.currentScreen == this)
                    export.drag((int) Math.floor(layout.dx(click.x())), (int) Math.floor(layout.dy(click.y())));
                return true;
            }
            if (drawn == Layer.SERVER) serverMenu = false;
            else if (drawn == Layer.CHART) analytics.back();
            return true;
        } finally {
            press = null;
            // Do not dispatch a second press through stale geometry before the next render.
            hits.clear();
        }
    }

    @Override public boolean mouseDragged(Click click, double dx, double dy) {
        if (click.button() != 0 || layout == null || layer() != Layer.PAGE || state.closing()) return true;
        if (selecting && focus != null) focus.point(click, true, false);
        else if (grab >= 0) state.reveal(tab, layout.drag(state.height(tab), layout.dy(click.y()), grab));
        else if (tab == 4)
            export.drag((int) Math.floor(layout.dx(click.x())), (int) Math.floor(layout.dy(click.y())));
        return true;
    }

    @Override public boolean mouseReleased(Click click) {
        if (click.button() == 0) finishDrag();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (layout == null || state.closing() || vertical == 0 || !Double.isFinite(vertical)) return true;
        switch (layer()) {
            case SERVER -> {
                first = clampFirst(first - (int) Math.signum(vertical) * 3);
                cursor = Math.clamp(cursor, first, first + MENU_ROWS-1);
                hits.clear();
            }
            case HISTORY -> history.mouseScrolled(vertical);
            case PAGE -> {
                if (layout.logical(layout.body()).contains(x, y)) {
                    finishDrag();
                    blurField();
                    state.move(tab, layout.bodyH(), -vertical * 54);
                }
            }
            default -> { }
        }
        return true;
    }

    private void escape() {
        if (!state.press()) return;
        finishDrag();
        hits.clear();
        switch (layer()) {
            case EXPORT -> export.back();
            case HISTORY -> history.back();
            case CHART -> analytics.back();
            case SERVER -> serverMenu = false;
            case PAGE -> {
                if (focus != null) blurField();
                else if ((tab != 1 && tab != 2) || !history.back()) state.closeOnRelease();
            }
        }
    }

    private void menuKey(KeyInput input) {
        int count = selection.servers().size();
        if (input.isEnter()) {
            chooseServer(selection.servers().get(cursor));
            return;
        }
        int index = switch (input.key()) {
            case GLFW_KEY_DOWN -> cursor+1;
            case GLFW_KEY_UP -> cursor-1;
            case GLFW_KEY_PAGE_DOWN -> cursor+MENU_ROWS;
            case GLFW_KEY_PAGE_UP -> cursor-MENU_ROWS;
            case GLFW_KEY_HOME -> 0;
            case GLFW_KEY_END -> count-1;
            default -> cursor;
        };
        cursor = Math.clamp(index, 0, count - 1);
        first = clampFirst(Math.clamp(first, cursor-MENU_ROWS+1, cursor));
        hits.clear();
    }

    @Override public boolean keyPressed(KeyInput input) {
        if (input.isEscape()) {
            escape();
            return true;
        }
        if (layout == null || state.closing()) return true;
        if (serverMenu) {
            menuKey(input);
            return true;
        }
        if (layer() != Layer.PAGE) return true;
        if (focus != null) {
            if (input.isEnter() || input.isTab()) blurField();
            else focus.keyPressed(input);
            hits.clear();
            return true;
        }
        if (input.isTab()) tab(Math.floorMod(tab + ((input.modifiers() & GLFW_MOD_SHIFT) == 0 ? 1 : -1), NAV.length));
        switch (input.key()) {
            case GLFW_KEY_PAGE_DOWN -> state.move(tab, layout.bodyH(), layout.bodyH() - 42);
            case GLFW_KEY_PAGE_UP -> state.move(tab, layout.bodyH(), 42 - layout.bodyH());
            case GLFW_KEY_HOME -> state.reveal(tab, 0);
            case GLFW_KEY_END -> state.reveal(tab, state.height(tab) - layout.bodyH());
        }
        return true;
    }

    @Override public boolean keyReleased(KeyInput input) {
        if (input.isEscape() && state.release()) close();
        return true;
    }

    @Override public boolean charTyped(CharInput input) {
        if (layer() == Layer.PAGE && focus != null && !state.closing()) {
            focus.charTyped(input);
            hits.clear();
        }
        return true;
    }
}
