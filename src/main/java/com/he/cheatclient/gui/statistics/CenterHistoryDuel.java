package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.statistics.CenterData.Event;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.gui.statistics.CenterData.Style;
import com.he.cheatclient.gui.statistics.CenterData.View;
import com.he.cheatclient.gui.statistics.CenterHistoryIndex.Rival;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.IntConsumer;

import static com.he.cheatclient.gui.statistics.CenterHistoryTable.*;

/** Comparison and timeline read the selected fight verbatim. Missing measurements are never zeroes. */
final class CenterHistoryDuel {
    private static final int W = 624, STEP = 24;
    private static final String[] METRICS = {"Удары", "Ср. дальность", "Урон", "Макс. комбо", "Тотемы"};
    private CenterHistoryDuel() {}

    static int height(Fight f) {
        long events = Math.max(1, f.events().size());
        return (int) Math.min(Integer.MAX_VALUE / 2, 578 + STEP * events + (f.opponents().size() > 1 ? 36 : 0));
    }

    static double amount(Side side, int metric) {
        if (side == null) return Double.NaN;
        double n = switch (metric) {
            case 0 -> side.hits();
            case 1 -> side.rangeCount() > 0 ? side.rangeSum() / side.rangeCount() : Double.NaN;
            case 2 -> side.damage();
            case 3 -> side.maxCombo();
            case 4 -> side.totems();
            default -> Double.NaN;
        };
        return n >= 0 && Double.isFinite(n) ? n : Double.NaN;
    }

    static String measurement(Side side, int metric) {
        double n = amount(side, metric);
        if (!Double.isFinite(n)) return DASH;
        return switch (metric) {
            case 0 -> value(side.hits());
            case 1 -> (side.estimatedRange() ? "≈ " : "") + decimal(n, true) + " м";
            case 2 -> (side.estimatedDamage() ? "≈ " : "") + decimal(n, false);
            case 3 -> value(side.maxCombo());
            default -> value(side.totems());
        };
    }

    private static String decimal(double v, boolean fixed) {
        BigDecimal value = BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
        return (fixed ? value : value.stripTrailingZeros()).toPlainString().replace('.', ',');
    }

    static void body(CenterUi ui, View view, int x, int y, int top, int limit,
                     Fight f, int pos, IntConsumer change) {
        int n = f.opponents().size();
        Style style = CenterData.source().style();
        Opponent opponent = pos < 0 ? null : f.opponents().get(pos);
        boolean swapped = style.swapped();
        if (y + 90 > top) {
            int dx = badge(ui, x, y + 66, f.outcome(), 120) + 10;
            label(ui, x + dx, y + 69, server(f) + " · " + date(f, view, true), W - dx, 12, Theme.TEXT_DIM);
        }
        if (n > 1) {
            String hint = "Противник " + (pos + 1) + " из " + n + " · Твои показатели и исход за весь бой";
            ui.text(x, y + 107, hint, W - 90, 12, Theme.TEXT_DIM);
            arrowButton(ui, x + W - 82, y + 99, false, pos > 0, () -> change.accept(pos - 1));
            arrowButton(ui, x + W - 36, y + 99, true, pos < n - 1, () -> change.accept(pos + 1));
            y += 36;
        }
        if (y + 414 >= top) {
            int left = swapped ? style.opponentColor() : style.selfColor();
            int right = swapped ? style.selfColor() : style.opponentColor();
            String me = view.snapshot().accountName().isBlank() ? "Ты" : view.snapshot().accountName();
            String other = opponent == null ? DASH : name(opponent.name());
            versus(ui, x, y + 101, swapped ? other : me, swapped ? me : other, left, right, duration(f.durationMs()));
            Side enemy = opponent == null ? null : opponent.side();
            for (int i = 0; i < METRICS.length; ++i) {
                int a = i == 4 ? style.totemColor() : left;
                int b = i == 4 ? Theme.mix(style.totemColor(), Theme.SURFACE, .26f) : right;
                pair(ui, x, y + 178 + i * 45, i, swapped ? enemy : f.self(), swapped ? f.self() : enemy, a, b);
            }
            ui.fill(x, y + 414, W, 1, Theme.BORDER);
        }
        ui.text(x, y + 430, "Ключевые события", W, 14, Theme.TEXT);
        int start = y + 461;
        if (f.events().isEmpty()) {
            ui.text(x, start, "События не записаны", W, 13, Theme.TEXT_DIM);
        } else {
            // Skip off-screen rows even if the stored timeline is very large.
            int first = Math.max(0, (top - start) / STEP);
            int end = Math.min(f.events().size(), (limit - start + STEP - 1) / STEP);
            for (int i = first; i < end; i++) {
                Event event = f.events().get(i);
                int ty = start + i * STEP;
                int c = switch (event.side()) {
                    case "self" -> style.selfColor();
                    case "opponent" -> style.opponentColor();
                    case "totem" -> style.totemColor();
                    default -> Theme.TEXT_DIM;
                };
                String moment = duration(event.offsetMs());
                int dx = event.offsetMs() >= 3_600_000 ? 94 : 64;
                label(ui, x, ty, moment, dx - 10, 12, Theme.TEXT_DIM);
                ui.box(x + dx, ty + 4, 8, 8, 4, c);
                label(ui, x + dx + 18, ty, event.label().isBlank() ? DASH : event.label(),
                        W - dx - 18, 13, Theme.TEXT);
            }
        }
    }

    private static void versus(CenterUi ui, int x, int y, String left, String right, int a, int b, String duration) {
        int base = Theme.alpha(Theme.SURFACE_ALT, 255);
        ui.box(x, y, W, 77, 10, base);
        // Fade to the surface toward the duration, retaining the two tracker colours.
        for (int i = 0; i < 16; ++i) {
            int dx = 10 + i * 18;
            float t = (16 - i) * .007f;
            ui.fill(x + dx, y, 18, 77, Theme.mix(base, a, t));
            ui.fill(x + W - dx - 18, y, 18, 77, Theme.mix(base, b, t));
        }
        head(ui, x + 14, y + 18, 41, a);
        head(ui, x + W - 55, y + 18, 41, b);
        label(ui, x + 65, y + 29, left, 172, 14, a);
        ui.center(x + 238, y + 29, duration, W - 476, 14, Theme.TEXT);
        ui.right(x + W - 237, y + 29, right, 172, 14, b);
        if (ui.hover(x + W - 237, y + 20, 172, 36) && ui.textWidth(right, 14) > 172)
            ui.tooltip(right);
    }

    private static void pair(CenterUi ui, int x, int y, int metric, Side left, Side right, int a, int b) {
        double l = amount(left, metric), r = amount(right, metric);
        String lhs = measurement(left, metric), rhs = measurement(right, metric);
        label(ui, x + 9, y + 9, lhs, 204, 14, a);
        ui.center(x + 215, y + 10, METRICS[metric], W - 430, 12, Theme.TEXT_DIM);
        ui.right(x + W - 213, y + 9, rhs, 204, 14, b);
        if (ui.hover(x + W - 213, y + 7, 204, 20) && ui.textWidth(rhs, 14) > 204) ui.tooltip(rhs);
        double max = Math.max(l, r);
        if (!(max > 0)) return; // unavailable on either side or both measured as zero
        int gap = l == 0 || r == 0 ? 0 : 3;
        int split = Math.clamp((int) Math.round((W - gap) * (l / max) / (l / max + r / max)), 0, W - gap);
        if (split > 0) ui.box(x, y + 35, split, 4, 2, a);
        if (split + gap < W) ui.box(x + split + gap, y + 35, W - split - gap, 4, 2, b);
    }

    static void footer(CenterUi ui, int x, int bottom, Fight f, Rival rival, Runnable open) {
        ui.fill(x, bottom - 105, W, 1, Theme.BORDER);
        ui.text(x, bottom - 89, "≈ Приблизительно. Прочерк означает, что измерение недоступно.", W, 12, Theme.TEXT_DIM);
        if (rival != null) CenterHistory.link(ui, x, bottom - 59, "Встречи с " + rival.label(), W - 103, open);
        ui.button(x + W - 90, bottom - 59, 90, 36, "JSON ↓", () -> ui.exportFight(f));
    }
}
