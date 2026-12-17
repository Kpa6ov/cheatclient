package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.statistics.Statistics.Summary;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import static com.he.cheatclient.module.render.StatisticsHudIcon.*;

/** Intrinsic CSS geometry, not an extra HUD scale. Width is measured before anchor placement. */
final class StatisticsHudLayout {
    enum Field {
        KILLS("Убийства", SWORD, "Подтверждённые убийства, независимо от исхода боя."),
        DEATHS("Смерти", SKULL, "Смерти игрока, не число поражений."),
        KD("K/D", TARGET, "Убийства / смерти. Без смертей показывается прочерк."),
        WINS("Победы", CUP, "Бои с подтверждённой победой."),
        STREAK("Серия побед", BOLT, "Текущая серия побед."),
        WIN_RATE("Процент побед", CHART, "Доля побед среди боёв с известным исходом."),
        BEST("Лучшая серия", BOLT, "Наибольшая серия побед."),
        TIME("В игре", CLOCK, "Суммарное время в игре, а не только в бою."),
        TOTEMS("Тотемы", TOTEM, "Срабатывания ваших тотемов."),
        ACCURACY("Точность", TARGET, "Ручные попадания / (попадания + промахи). Без отмен."),
        DISTANCE("Ср. дальность", RANGE, "Средняя оценка расстояния до хитбокса по измеренным ударам."),
        NO_MISS("Отменено No Miss", SWORD, "Ручные атаки, отклонённые No Miss, включая совместные отмены."),
        FULL_CHARGE("Отменено FullCharge", CLOCK, "Ручные атаки, отклонённые FullCharge, включая совместные отмены.");

        final String label, hint;
        final StatisticsHudIcon icon;

        Field(String label, StatisticsHudIcon icon, String hint) {
            this.label = label;
            this.icon = icon;
            this.hint = hint;
        }

        String value(Summary summary) {
            if (!summary.available()) return DASH;
            var c = summary.counts();
            return switch (this) {
                case KILLS -> integer(c.kills());
                case DEATHS -> integer(c.deaths());
                case KD -> c.kills() < 0 || c.deaths() <= 0 ? DASH
                        : decimal(BigDecimal.valueOf(c.kills()), BigDecimal.valueOf(c.deaths()), 2);
                case WINS -> integer(c.wins());
                case STREAK -> integer(summary.streak());
                case WIN_RATE -> percent(c.wins(), c.losses(), 2);
                case BEST -> integer(c.bestStreak());
                case TIME -> summary.playMillis() < 0 ? DASH
                        : integer(summary.playMillis() / 3_600_000) + " ч " + (summary.playMillis() / 60_000 % 60) + " мин";
                case TOTEMS -> integer(c.totems());
                case ACCURACY -> percent(c.manualHits(), c.manualMisses(), 1);
                case DISTANCE -> c.rangeCount() <= 0 || !Double.isFinite(c.rangeSum()) || c.rangeSum() < 0 ? DASH
                        : "≈ " + decimal(BigDecimal.valueOf(c.rangeSum()), BigDecimal.valueOf(c.rangeCount()), 2) + " м";
                case NO_MISS -> integer(c.noMiss());
                case FULL_CHARGE -> integer(c.fullCharge());
            };
        }
    }

    private static final String DASH = "—";
    static final Field[] FIELDS = Field.values();
    static final int CLASSIC = 0, MINIMAL = 1, HORIZONTAL = 2;
    static final int ICON = 15, PADDING = 14, TITLE_HEIGHT = 18, DIVIDER = 12 + TITLE_HEIGHT + 10;
    static final String TITLE = "Статистика";
    static final UiFont VALUE = UiFont.CENTER_13_BOLD;

    private static String integer(long value) {
        if (value < 0) return DASH;
        StringBuilder text = new StringBuilder(Long.toString(value));
        for (int i = text.length() - 3; i > 0; i -= 3) text.insert(i, ' ');
        return text.toString();
    }

    private static String decimal(BigDecimal n, BigDecimal d, int scale) {
        return n.divide(d, scale, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    private static String percent(long yes, long no, int digits) {
        if (yes < 0 || no < 0 || (yes == 0 && no == 0)) return DASH;
        var n = BigDecimal.valueOf(yes);
        return decimal(n.movePointRight(2), n.add(BigDecimal.valueOf(no)), digits) + "%";
    }

    record Cell(Field field, String value, int iconX, int iconY, int labelX, int labelY, int valueX, int valueY) {}
    record Plan(int width, int height, float fit, List<Cell> cells) {
        int widgetWidth() { return Math.max(1, Math.round(width * fit)); }
        int widgetHeight() { return Math.max(1, Math.round(height * fit)); }
    }
    private record Measure(Field field, String value, int labelWidth, int valueWidth) {
        int column() { return ICON + 5 + Math.max(labelWidth, valueWidth); }
    }

    static UiFont labelFont(int mode) {
        return mode == CLASSIC ? UiFont.CENTER_12 : mode == MINIMAL ? UiFont.TAB : UiFont.BODY;
    }

    /** Must be called in HUD design units (UiFont.scale() == 1), including when queried by the editor. */
    static Plan measure(Summary summary, int mode, int mask, int screenWidth, int screenHeight, float outer) {
        var items = new ArrayList<Measure>();
        if (mask == 0) mask = 1; // malformed legacy profile: retain the first row
        for (Field field : FIELDS) {
            if ((mask & (1 << field.ordinal())) == 0) continue;
            String value = field.value(summary);
            items.add(new Measure(field, value, labelFont(mode).width(null, field.label), VALUE.width(null, value)));
        }
        float roomX = Math.max(1, screenWidth - 4) / outer, roomY = Math.max(1, screenHeight - 4) / outer;
        return mode == HORIZONTAL ? horizontal(items, roomX, roomY, outer)
                                  : vertical(items, roomX, roomY, mode == CLASSIC);
    }

    private static Plan vertical(List<Measure> items, float roomX, float roomY, boolean classic) {
        int padding = classic ? PADDING : 10;
        int labelX = padding + (classic ? ICON + 8 : 0);
        int row = classic ? 25 : 20;
        int width = classic ? Math.max(188, 2 * padding + 17 + 8 + UiFont.TITLE_BOLD.width(null, TITLE)) : 0;
        for (var item : items)
            width = Math.max(width, labelX + item.labelWidth + 8 + 13 + item.valueWidth + padding);

        var cells = new ArrayList<Cell>();
        int y = classic ? DIVIDER + 1 + 6 : 7;
        for (var item : items) {
            int baseline = VALUE.baselineInBox(y, row);
            cells.add(new Cell(item.field, item.value, padding, y + (row - ICON) / 2,
                    labelX, baseline, width - padding - item.valueWidth, baseline));
            y += row;
        }
        return fit(width, y + (classic ? 12 : 7), roomX, roomY, cells);
    }

    private static Plan horizontal(List<Measure> items, float roomX, float roomY, float outer) {
        // CSS: max 680, 12px horizontal padding, 15px gap. Prefer wrapping to shrinking.
        int width = Math.min(680, Math.max(1, (int) (roomX - 16 / outer)));
        int intrinsic = 24 - 15;
        for (var item : items) {
            width = Math.max(width, item.column() + 24);
            intrinsic += item.column() + 15;
        }
        width = Math.min(width, intrinsic);
        Plan best = columns(items, width, roomX, roomY);
        // At tiny resolutions one column might overflow vertically. Pick the most legible fit.
        for (int next = width + 15; best.fit < 1 && next <= Math.min(intrinsic, 680); next += 15) {
            if (next * best.fit >= roomX) break;
            Plan alternative = columns(items, next, roomX, roomY);
            if (alternative.fit > best.fit) best = alternative;
        }
        return best;
    }

    private static Plan columns(List<Measure> items, int width, float roomX, float roomY) {
        var cells = new ArrayList<Cell>();
        int x = 12, y = 6;
        for (var item : items) {
            if (x != 12 && x + item.column() + 12 > width) {
                x = 12;
                y += 31 + 4;
            }
            int labelX = x + ICON + 5;
            cells.add(new Cell(item.field, item.value, x, y + (31 - ICON) / 2,
                    labelX, UiFont.BODY.baselineInBox(y, 13), labelX, VALUE.baselineInBox(y + 14, 17)));
            x += item.column() + 15;
        }
        return fit(width, y + 31 + 6, roomX, roomY, cells);
    }

    private static Plan fit(int width, int height, float roomX, float roomY, List<Cell> cells) {
        float fit = Math.min(1, Math.min(roomX / width, roomY / height));
        return new Plan(width, height, fit, List.copyOf(cells));
    }

    private StatisticsHudLayout() {}
}
