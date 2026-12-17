package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudAnchor;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.gui.statistics.CenterData;
import com.he.cheatclient.gui.statistics.StatisticsCenterEntry;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.statistics.Statistics;
import net.minecraft.client.gui.DrawContext;

import static com.he.cheatclient.module.render.StatisticsHudLayout.*;

/** Passive view of the same lifetime counters as the Center. Not the inventory readout HudStats. */
public final class StatisticsHud extends HudWidget {
    private static final String STYLE = "Вид статистики", SERVER = "Текущий сервер";
    public final ModeSetting layout = add(new ModeSetting(STYLE, "Classic", "Classic", "Minimal", "Horizontal"));
    public final BoolSetting currentOnly = add(new BoolSetting(SERVER, false));
    public final BoolSetting[] rows = new BoolSetting[FIELDS.length];
    public final KeybindSetting centerKey = add(StatisticsCenterEntry.binding());

    public StatisticsHud() {
        super("Statistics HUD", "Накопительная статистика аккаунта по всем серверам или текущему.", 22, 22);
        if (settings.get("HUD Anchor") instanceof ModeSetting anchor) anchor.set(HudAnchor.TOP_LEFT.label());
        appearance.opacity.set(92d);
        for (int i = 0; i < rows.length; i++) {
            boolean first = i == 0;
            rows[i] = add(new BoolSetting(FIELDS[i].label, i < 5) {
                // Use a derived fallback, never mutate during JSON loading: a selected field
                // can still arrive later in that same profile or Undo snapshot.
                @Override public Boolean get() {
                    if (super.get() || !first) return super.get();
                    for (int j = 1; j < rows.length; j++) if (rows[j] != null && rows[j].get()) return false;
                    return true;
                }
                @Override public com.google.gson.JsonElement toJson() { return new com.google.gson.JsonPrimitive(get()); }
                @Override public String displayValue() { return get() ? "on" : "off"; }
                @Override public void toggle() { set(!get()); }
                @Override public void set(Boolean enabled) {
                    // The last visible row cannot be switched off. fromJson still restores the
                    // entire saved mask, without depending on the order settings are applied.
                    if (enabled || !get() || Integer.bitCount(mask()) > 1) super.set(enabled);
                }
            });
        }
    }

    /** Short labels for the narrow HUD editor; the widget itself uses the full reference strings. */
    public static String label(int index) {
        return switch (FIELDS[index]) {
            case NO_MISS -> "Отм. No Miss";
            case FULL_CHARGE -> "Отм. FullCharge";
            default -> FIELDS[index].label;
        };
    }

    public static String hint(String name) {
        if (STYLE.equals(name)) return "Столбец с иконками, компактный список или горизонтальные показатели.";
        if (SERVER.equals(name)) return "Только текущий сервер. Если выключено, учитываются все серверы аккаунта.";
        for (Field field : FIELDS) if (field.label.equals(name)) return field.hint;
        return null;
    }

    int mask() {
        int mask = 0;
        for (int i = 0; i < rows.length; i++) if (rows[i].get()) mask |= 1 << i;
        return mask;
    }

    private record Key(CenterData.Counts counts, long streak, long minutes, boolean available,
                       int mode, int mask, int width, int height, int gui, float scale) {}
    private Key measured;
    private Plan plan;

    /** HudRenderer asks for width/height before applying the outer editor matrix. Never use last frame's size. */
    private Plan plan() {
        var window = mc.getWindow();
        var summary = Statistics.summary(currentOnly.get());
        var key = new Key(summary.counts(), summary.streak(),
                summary.playMillis() < 0 ? -1 : summary.playMillis() / 60_000, summary.available(),
                layout.index(), mask(), window.getScaledWidth(), window.getScaledHeight(),
                window.getScaleFactor(), renderScale());
        if (!key.equals(measured)) {
            float previous = UiFont.scale();
            try {
                UiFont.setScale(1);
                plan = measure(summary, key.mode, key.mask, key.width, key.height, key.scale);
                measured = key;
            } finally {
                UiFont.setScale(previous);
            }
        }
        return plan;
    }

    @Override public int widgetWidth() { return plan().widgetWidth(); }
    @Override public int widgetHeight() { return plan().widgetHeight(); }

    @Override public void renderWidget(DrawContext context, boolean preview) {
        if (!preview && (!isEnabled() || mc.options.hudHidden)) return;
        // A disabled editor preview reads the real snapshot (or dashes), never starts a tracker.
        Plan view = plan();
        int left = appearance.screenX(measured.width, Math.round(view.widgetWidth() * measured.scale), offsetX());
        int top = appearance.screenY(measured.height, Math.round(view.widgetHeight() * measured.scale), offsetY());
        float previous = UiFont.scale();
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        try {
            UiFont.setScale(1);
            matrices.translate(left, top);
            if (view.fit() < 1) matrices.scale(view.fit(), view.fit());
            paint(context, view, measured.mode);
        } finally {
            matrices.popMatrix();
            UiFont.setScale(previous);
        }
    }

    private void paint(DrawContext c, Plan view, int mode) {
        var tr = mc.textRenderer;
        appearance.draw(c, 0, 0, view.width(), view.height());
        if (mode == CLASSIC) {
            StatisticsHudIcon.HEADER.draw(c, PADDING, 12, 17, Theme.ACCENT);
            UiFont.TITLE_BOLD.drawBaseline(c, tr, TITLE, PADDING + 17 + 8,
                    UiFont.TITLE_BOLD.baselineInBox(12, TITLE_HEIGHT), Theme.TEXT);
            c.fill(PADDING, DIVIDER, view.width() - PADDING, DIVIDER + 1, Theme.alpha(Theme.TEXT, 32));
        }
        int labelColor = Theme.mix(Theme.TEXT, Theme.TEXT_DIM, .22f);
        UiFont label = labelFont(mode);
        for (Cell cell : view.cells()) {
            if (mode != MINIMAL) cell.field().icon.draw(c, cell.iconX(), cell.iconY(), ICON, Theme.ACCENT);
            label.drawBaseline(c, tr, cell.field().label, cell.labelX(), cell.labelY(), labelColor);
            VALUE.drawBaseline(c, tr, cell.value(), cell.valueX(), cell.valueY(), Theme.TEXT);
        }
    }
}
