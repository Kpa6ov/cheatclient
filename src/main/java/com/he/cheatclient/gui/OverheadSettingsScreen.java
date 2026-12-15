package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.ItemPanel.Kind;
import com.he.cheatclient.gui.OverheadEditorLayout.Box;
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.render.PlayerESP;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One ClickGUI inspector for the two modules. Live values are always the modules' own settings. */
public final class OverheadSettingsScreen extends Screen {
    private static final Kind[] TABS = {Kind.ARMOR, Kind.SWORD, Kind.BOW, Kind.MACE, Kind.SPEAR};
    private static final String[] LABELS = {"Броня", "Меч", "Лук", "Булава", "Копьё"};
    private final Screen parent;
    private final PlayerESP esp;
    private final Nametags tags;
    private final OverheadPreview preview = new OverheadPreview();
    private final Anim opening = new Anim(0, 150);
    private final Map<String, Anim> transitions = new HashMap<>();
    private OverheadEditorLayout ui;
    private Kind category = Kind.ARMOR;
    private List<String> saved, options = List.of(), selected = List.of();
    private NumberSetting dragging;
    private float scroll, target;
    private long frame, changed;
    private int mx, my;

    public OverheadSettingsScreen(Screen parent, PlayerESP esp, Nametags tags) {
        super(Text.literal("ItemPanel / Nametags"));
        this.parent = parent;
        this.esp = esp;
        this.tags = tags;
    }

    @Override protected void init() {
        dragging = null;
        opening.snap(0);
        opening.target(1);
        frame = System.nanoTime();
        ui = new OverheadEditorLayout(width, height, Theme.uiScale, 0);
        refresh();
    }

    private StringListSetting filter() { return esp.itemFilter(category); }

    private void refresh() {
        // Both snapshots are immutable and replaced on a registry or profile change.
        List<String> available = ItemPanel.available(category);
        List<String> values = filter().get();
        if (options != available || saved != values) {
            options = available;
            saved = values;
            selected = OverheadEditorLayout.selected(options, saved);
        }
        int limit = ui.limit(options.size());
        target = Math.min(target, limit);
        scroll = Math.min(scroll, limit);
    }

    private void resetStyle() {
        esp.itemArmor.set(true);
        esp.itemOffhand.set(true);
        esp.itemEnchantments.set(true);
        esp.itemHudScale.set(100d);
        tags.ping.set(true);
        tags.prefix.set(true);
        tags.plateOpacity.set(82d);
    }

    private void save() {
        if (changed != 0 && CheatClient.CONFIG != null) CheatClient.CONFIG.save();
        changed = 0;
    }

    @Override public void tick() {
        if (changed != 0 && dragging == null && System.nanoTime() - changed > 400_000_000L) save();
    }

    @Override public void removed() {
        save();
        super.removed();
    }

    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }

    @Override public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        mx = mouseX;
        my = mouseY;
        long now = System.nanoTime();
        float ms = Math.clamp((now - frame) / 1e6f, 0f, 50f);
        frame = now;
        float show = opening.value();
        if (show < 1 || ui.panel.y() != (height - ui.panel.h()) / 2)
            ui = new OverheadEditorLayout(width, height, Theme.uiScale, show);
        refresh();
        scroll += (target - scroll) * (1 - (float) Math.exp(-ms / 58f));
        if (Math.abs(scroll - target) < .5f) scroll = target;

        float previous = UiFont.scale();
        UiFont.setScale(ui.g.u);
        try {
            Box p = ui.panel;
            ctx.fill(0, 0, width, height, Theme.alpha(0, Math.round(115 * show)));
            Theme.panel(ctx, p.x(), p.y(), p.w(), p.h(), ui.g.radius(Theme.RADIUS), Theme.BACKGROUND);
            text(ctx, UiFont.TITLE_BOLD, getTitle().getString(), ui.box(16, 0, 232, 46), Theme.TEXT);
            int separator = p.y() + ui.g.titleH;
            ctx.fill(p.x() + 1, separator, p.right() - 1, separator + 1, Theme.BORDER);
            button(ctx, "done", ui.done, "Готово", true);
            drawControls(ctx);
            drawFilters(ctx);
        } finally {
            UiFont.setScale(previous);
        }
    }

    private void drawControls(DrawContext ctx) {
        Box stage = ui.scene;
        Theme.rounded(ctx, stage.x(), stage.y(), stage.w(), stage.h(), ui.g.radius(8), Theme.SURFACE_ALT);
        text(ctx, UiFont.SMALL_BOLD, "Предпросмотр", ui.box(28, 60, 106, 20), Theme.ACCENT);
        text(ctx, UiFont.SMALL, "В примере до 4 строк на предмет", ui.box(146, 60, 202, 20), Theme.TEXT_DIM);
        preview.draw(ctx, textRenderer, stage, ui.g, esp, tags);
        for (int i = 1; i < TABS.length; i++)
            button(ctx, "weapon" + i, ui.weapon(i - 1), LABELS[i], preview.weapon() == TABS[i]);
        check(ctx, ui.high, "Уровни выше ванильных", preview.high);
        check(ctx, ui.names, "Плашка в примере", preview.names);

        text(ctx, UiFont.NAME_BOLD, "Оформление", ui.box(16, 262, 184, 24), Theme.TEXT);
        button(ctx, "style", ui.style, "Сбросить оформление", false);
        check(ctx, ui.armor, "Броня", esp.itemArmor.get());
        check(ctx, ui.offhand, "Вторая рука", esp.itemOffhand.get());
        check(ctx, ui.enchants, "Зачарования", esp.itemEnchantments.get());
        check(ctx, ui.ping, "Пинг", tags.ping.get());
        check(ctx, ui.prefix, "Префикс", tags.prefix.get());
        slider(ctx, ui.scale, "Масштаб HUD", esp.itemHudScale);
        slider(ctx, ui.opacity, "Непрозрачность плашки", tags.plateOpacity);
    }

    private void drawFilters(DrawContext ctx) {
        text(ctx, UiFont.NAME_BOLD, "Выбор зачарований", ui.column(0, 0, 210, 24), Theme.TEXT);
        button(ctx, "default", ui.defaults, "По умолчанию", false);
        for (int i = 0; i < TABS.length; i++)
            button(ctx, "tab" + i, ui.tab(i), LABELS[i], TABS[i] == category);

        Box list = ui.list;
        int offset = Math.round(scroll);
        int limit = ui.limit(options.size());
        int hovered = ui.hit(options.size(), offset, mx, my);
        ctx.enableScissor(list.x(), list.y(), list.right(), list.bottom());
        try {
            for (int i = ui.first(offset); i < options.size(); i++) {
                Box row = ui.row(i, offset);
                if (row.y() >= list.bottom()) break;
                if (row.bottom() <= list.y()) continue;
                String id = options.get(i);
                boolean on = selected.contains(id);
                if (i == hovered)
                    Theme.rounded(ctx, row.x(), row.y(), row.w(), row.h(), ui.g.radius(5), Theme.SURFACE_ALT);
                int start = row.x() + ui.g.dp(6);
                checkbox(ctx, start, row.cy(), on ? 1f : 0f);
                int codeW = ui.g.dp(62);
                String label = ItemPanel.label(id);
                int nameX = start + ui.g.dp(21);
                Box name = new Box(nameX, row.y(), row.right() - nameX - codeW, row.h());
                text(ctx, UiFont.TAB, label, name, on || i == hovered ? Theme.TEXT : Theme.TEXT_DIM);
                UiFont.TAB_BOLD.drawRightBaseline(ctx, textRenderer,
                        UiFont.TAB_BOLD.trim(textRenderer, ItemPanel.code(category, id), codeW - ui.g.dp(12)),
                        row.right() - ui.g.dp(6), UiFont.TAB.baselineInBox(row.y(), row.h()),
                        on ? Theme.ACCENT : Theme.TEXT_DIM);
            }
            if (limit > 0) {
                int thumb = Math.max(ui.g.dp(14), Math.round(list.h() * (float) list.h() / (list.h() + limit)));
                int y = list.y() + Math.round(offset * (float) (list.h() - thumb) / limit);
                Theme.pill(ctx, list.right() - ui.g.dp(4), y, ui.g.dp(4), thumb, Theme.SLIDER_BG);
            }
        } finally { ctx.disableScissor(); }
        String info = hovered >= 0 ? options.get(hovered) : "Выбрано: " + selected.size() + " из " + options.size();
        text(ctx, UiFont.BODY, info, new Box(list.x(), ui.clear.y(), ui.g.dp(220), ui.clear.h()), Theme.TEXT_DIM);
        button(ctx, "clear", ui.clear, "Снять все", false);
    }

    private void text(DrawContext ctx, UiFont font, String value, Box b, int color) {
        // Cap external registry labels before the font's ellipsis pass.
        if (value.length() > 96) value = value.substring(0, 96) + "…";
        font.drawBaseline(ctx, textRenderer, font.trim(textRenderer, value, b.w()), b.x(),
                font.baselineInBox(b.y(), b.h()), color);
    }

    private float transition(String key, boolean active, int duration) {
        Anim anim = transitions.computeIfAbsent(key, k -> new Anim(active ? 1 : 0, duration));
        anim.target(active ? 1 : 0);
        return anim.value();
    }

    private void button(DrawContext ctx, String id, Box b, String label, boolean on) {
        float hot = transition("hover" + id, b.contains(mx, my), 120);
        float selected = transition(id, on, 150);
        int color = Theme.mix(Theme.SURFACE, Theme.ACCENT, selected * .14f + hot * .07f);
        Theme.rounded(ctx, b.x(), b.y(), b.w(), b.h(), ui.g.radius(6), color);
        if (hot > 0 || selected > 0)
            Theme.border(ctx, b.x(), b.y(), b.w(), b.h(), ui.g.radius(6),
                    Theme.alpha(Theme.ACCENT, Math.round(160 * Math.max(hot * .5f, selected))));
        UiFont font = UiFont.BODY;
        font.drawCenteredY(ctx, textRenderer, font.trim(textRenderer, label, b.w() - ui.g.dp(8)), b.cx(), b.cy(),
                Theme.mix(Theme.TEXT, Theme.ACCENT, selected));
    }

    private void check(DrawContext ctx, Box b, String label, boolean value) {
        float hot = transition("hover" + label, b.contains(mx, my), 120);
        float on = transition(label, value, 160);
        checkbox(ctx, b.x(), b.cy(), on);
        int pad = ui.g.dp(21);
        text(ctx, UiFont.BODY, label, new Box(b.x() + pad, b.y(), b.w() - pad, b.h()),
                Theme.mix(Theme.TEXT, Theme.ACCENT, hot));
    }

    private void checkbox(DrawContext ctx, int x, int centerY, float on) {
        int size = ui.g.dp(13), top = centerY - size / 2;
        Theme.rounded(ctx, x, top, size, size, ui.g.radius(3), Theme.mix(Theme.SLIDER_BG, Theme.ACCENT, on));
        if (on > 0) Theme.check(ctx, x, top, size, Theme.alpha(Theme.BACKGROUND, Math.round(255 * on)));
    }

    private void slider(DrawContext ctx, Box line, String label, NumberSetting value) {
        text(ctx, UiFont.BODY, label, new Box(ui.scene.x(), line.y(), ui.g.dp(138), line.h()), Theme.TEXT);
        int size = ui.g.dp(3);
        int x = line.x() + Math.round((line.w() - 1) * value.ratio());
        int y = line.cy() - size / 2;
        Theme.pill(ctx, line.x(), y, line.w(), size, Theme.SLIDER_BG);
        if (x > line.x()) ctx.fill(line.x(), y, x, y + size, Theme.ACCENT);
        Theme.knob(ctx, x, line.cy(), ui.g.dp(9), Theme.ACCENT);
        UiFont.BODY.drawRightBaseline(ctx, textRenderer, Math.round(value.get()) + "%", ui.scene.right(),
                UiFont.BODY.baselineInBox(line.y(), line.h()), Theme.ACCENT);
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0) return super.mouseClicked(click, doubled);
        refresh();
        double x = click.x(), y = click.y();
        if (ui.done.contains(x, y)) { close(); return true; }
        if (ui.high.contains(x, y)) { preview.high = !preview.high; return true; }
        if (ui.names.contains(x, y)) { preview.names = !preview.names; return true; }
        for (int i = 0; i < TABS.length; i++) {
            if (ui.selects(i, x, y)) {
                category = TABS[i];
                preview.select(category);
                target = scroll = 0;
                refresh();
                return true;
            }
        }
        if (ui.armor.contains(x, y)) esp.itemArmor.toggle();
        else if (ui.offhand.contains(x, y)) esp.itemOffhand.toggle();
        else if (ui.enchants.contains(x, y)) esp.itemEnchantments.toggle();
        else if (ui.ping.contains(x, y)) tags.ping.toggle();
        else if (ui.prefix.contains(x, y)) tags.prefix.toggle();
        else if (ui.style.contains(x, y)) resetStyle();
        else if (ui.clear.contains(x, y)) filter().set(List.of());
        else if (ui.defaults.contains(x, y)) {
            filter().set(ItemPanel.defaults(category));
            target = scroll = 0;
        } else if (ui.scale.contains(x, y) || ui.opacity.contains(x, y)) {
            dragging = ui.scale.contains(x, y) ? esp.itemHudScale : tags.plateOpacity;
            drag(x);
        } else {
            int hit = ui.hit(options.size(), Math.round(scroll), x, y);
            if (hit < 0) return super.mouseClicked(click, doubled);
            OverheadEditorLayout.toggle(filter(), options.get(hit));
        }
        refresh();
        changed = System.nanoTime();
        return true;
    }

    private void drag(double x) {
        OverheadEditorLayout.drag(dragging, dragging == esp.itemHudScale ? ui.scale : ui.opacity, x);
        changed = System.nanoTime();
    }

    @Override public boolean mouseDragged(Click click, double dx, double dy) {
        if (dragging == null || click.button() != 0) return super.mouseDragged(click, dx, dy);
        drag(click.x());
        return true;
    }

    @Override public boolean mouseReleased(Click click) {
        if (dragging == null || click.button() != 0) return super.mouseReleased(click);
        dragging = null;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!ui.list.contains(x, y)) return super.mouseScrolled(x, y, horizontal, vertical);
        refresh();
        target = Math.clamp(target - (float) vertical * ui.g.dp(52), 0f, ui.limit(options.size()));
        return true;
    }
}
