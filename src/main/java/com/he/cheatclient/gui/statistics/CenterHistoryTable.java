package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Style;
import com.he.cheatclient.gui.statistics.CenterData.View;
import com.he.cheatclient.gui.statistics.CenterHistoryIndex.Key;
import com.he.cheatclient.gui.statistics.CenterHistoryIndex.Rival;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Shared by the overview, both directories and the nested encounter lists. */
final class CenterHistoryTable {
    private CenterHistoryTable() {}

    static final int HEADER = 32, ROW = 45;
    static final int GREEN = 0xff63dfb3, RED = 0xffff808e;
    static final String DASH = "—";
    static final String[] OUTCOMES = {"Все исходы", "Победа", "Поражение", "Завершён"};
    private static final String[] MONTH = {"янв", "фев", "мар", "апр", "мая", "июн",
            "июл", "авг", "сен", "окт", "ноя", "дек"};
    private static final String[] FIGHT_HEADER = {"Противник", "Результат", "Сервер", "Время боя", "Удары", "Дата"};
    private static final String[] PLAYER_HEADER = {"Противник", "Боёв", "Победы", "Поражения", "% побед", "Последний бой"};
    private static final int[] FIGHT_COLS = {18, 212, 404, 522, 672, 798, 1068};
    private static final int[] SMALL_COLS = {5, 138, 238, 329, 408, 486, 604};
    private static final int[] PLAYER_COLS = {18, 295, 418, 561, 735, 876, 1068};

    private static String pad(long n) { return n < 10 ? "0" + n : Long.toString(n); }
    static String value(long n) { return n < 0 ? DASH : Long.toString(n); }

    static String duration(long millis) {
        if (millis < 0) return DASH;
        long seconds = millis / 1000;
        return (seconds < 3600 ? "" : seconds / 3600 + ":") + pad(seconds / 60 % 60) + ":" + pad(seconds % 60);
    }

    static String date(Fight fight, View view, boolean exact) {
        ZonedDateTime t = fight.start().atZone(view.zone());
        String d = !exact && t.toLocalDate().equals(view.to()) ? "Сегодня"
                : t.getDayOfMonth() + " " + MONTH[t.getMonthValue() - 1]
                + (t.getYear() == view.to().getYear() ? "" : " " + t.getYear());
        return d + ", " + pad(t.getHour()) + ":" + pad(t.getMinute());
    }

    static String percent(Rival r) {
        return Double.isFinite(r.winRate()) ? Double.toString(Math.round(r.winRate() * 10) / 10d).replace('.', ',') + "%" : DASH;
    }

    static String name(String raw) { return raw.isBlank() ? "Неизвестный" : raw; }
    static String server(Fight fight) { return fight.server().isBlank() ? DASH : fight.server(); }

    static void label(CenterUi ui, int x, int y, String msg, int w, int size, int color) {
        ui.text(x, y, msg, w, size, color);
        if (ui.hover(x, y - 4, w, size + 8) && ui.textWidth(msg, size) > w) ui.tooltip(msg);
    }

    // Local neutral fallback only: do not resolve historical names/UUIDs through skin services.
    private static final String[] FACE = {"00011000", "11000110", "01111110", "00222010",
            "04322340", "02222220", "02255220", "11222211"};

    static void head(CenterUi ui, int x, int y, int size, int tint) {
        int dark = Theme.mix(tint, 0xff090a12, .54f);
        int[] palette = {dark, tint, 0xfff1bea0, 0xff3f3430, 0xffffffff, 0xff874d45};
        for (int j = 0; j < 8; j++) {
            String row = FACE[j];
            for (int i = 0, end; i < 8; i = end) {
                end = i + 1;
                while (end < 8 && row.charAt(end) == row.charAt(i)) end++;
                ui.fill(x + i * size / 8, y + j * size / 8,
                        end * size / 8 - i * size / 8, (j+1) * size / 8 - j * size / 8,
                        palette[row.charAt(i) - '0']);
            }
        }
    }

    static void person(CenterUi ui, int x, int cy, int w, String who, int color) {
        head(ui, x, cy - 14, 28, color);
        label(ui, x + 38, cy - 8, who, w - 38, 13, Theme.TEXT);
    }

    static int badge(CenterUi ui, int x, int y, Outcome outcome, int maxWidth) {
        String text = OUTCOMES[CenterHistoryIndex.outcomeIndex(outcome)];
        int c = switch (outcome) { case WIN -> GREEN; case LOSS -> RED; case UNKNOWN -> Theme.TEXT_DIM; };
        int width = Math.min(maxWidth, ui.textWidth(text, 11) + 16);
        ui.box(x, y, width, 22, 6, Theme.alpha(c, 27));
        ui.center(x + 4, y + 4, text, width - 8, 11, c);
        if (outcome == Outcome.UNKNOWN && ui.hover(x, y, width, 22)) ui.tooltip("Исход не определён");
        return width;
    }

    static void arrow(CenterUi ui, int x, int y, boolean right, int color) {
        int d = right ? 1 : -1;
        ui.line(x - 2*d, y - 4, x + 2*d, y, color);
        ui.line(x + 2*d, y, x - 2*d, y + 4, color);
    }

    private static int empty(CenterUi ui, int x, int y, int w) {
        ui.center(x + 8, y + 40, "В выбранном периоде ничего не найдено.", w - 16, 13, Theme.TEXT_DIM);
        return 96;
    }

    private static int width(int[] cols, int i) { return cols[i + 1] - cols[i] - 8; }

    private static void heading(CenterUi ui, int x, int y, int w, int[] columns, String[] headers) {
        ui.fill(x, y, w, HEADER, Theme.alpha(Theme.BACKGROUND, 140));
        for (int i = 0; i < headers.length; i++)
            ui.text(x + columns[i], y + 9, headers[i], width(columns, i), 11, Theme.TEXT_DIM);
    }

    private static void row(CenterUi ui, int x, int y, int w, int arrowX, Runnable action) {
        boolean hover = ui.hover(x, y, w, ROW);
        if (hover) ui.fill(x, y, w, ROW, 0x09ffffff);
        ui.fill(x, y + ROW - 1, w, 1, Theme.BORDER);
        arrow(ui, x + arrowX + 4, y + ROW / 2, true, hover ? ui.accent() : Theme.TEXT_DIM);
        ui.hit(x, y, w, ROW, action);
    }

    private static void hits(CenterUi ui, int x, int y, int w, Fight f, Style style, int size) {
        String own = value(f.self().hits()), got = value(CenterHistoryIndex.received(f));
        String first = style.swapped() ? got : own, second = style.swapped() ? own : got;
        int a = style.swapped() ? style.opponentColor() : style.selfColor();
        int b = style.swapped() ? style.selfColor() : style.opponentColor();
        int n = ui.textWidth(first, size), sep = ui.textWidth(" / ", size);
        if (n + sep + ui.textWidth(second, size) > w) {
            label(ui, x, y, first + " / " + second, w, size, Theme.TEXT);
        } else {
            ui.text(x, y, first, n, size, a);
            ui.text(x + n, y, " / ", sep, size, Theme.TEXT_DIM);
            ui.text(x + n + sep, y, second, w - n - sep, size, b);
        }
    }

    static int fights(CenterUi ui, View view, List<Fight> rows, int x, int y, int w,
                      String query, Key selected, BiConsumer<Fight, Integer> open) {
        if (rows.isEmpty()) return empty(ui, x, y, w);
        boolean small = w < 800;
        int[] c = small ? SMALL_COLS : FIGHT_COLS;
        int size = small ? 12 : 13;
        Style style = CenterData.source().style();
        heading(ui, x, y, w, c, FIGHT_HEADER);
        for (int i = 0; i < rows.size(); i++) {
            Fight f = rows.get(i);
            int top = y + HEADER + i * ROW, ty = top + 14;
            int pos = CenterHistoryIndex.target(f, query, selected);
            Opponent target = pos < 0 ? null : f.opponents().get(pos);
            String who = target == null ? DASH : name(target.name());
            if (f.opponents().size() > 1) who += " +" + (f.opponents().size() - 1);
            row(ui, x, top, w, c[6], () -> open.accept(f, pos));
            person(ui, x + c[0], top + ROW / 2, width(c, 0), who, style.opponentColor());
            // The mini-list in a rival's profile must not assign a group outcome to that rival.
            Outcome result = selected != null && target != null && f.opponents().size() > 1 ? target.outcome() : f.outcome();
            badge(ui, x + c[1], top + 11, result, width(c, 1));
            label(ui, x + c[2], ty, server(f), width(c, 2), size, Theme.TEXT);
            label(ui, x + c[3], ty, duration(f.durationMs()), width(c, 3), size, Theme.TEXT);
            hits(ui, x + c[4], ty, width(c, 4), f, style, size);
            label(ui, x + c[5], ty, date(f, view, false), width(c, 5), size, Theme.TEXT_DIM);
        }
        return HEADER + rows.size() * ROW;
    }

    static int rivals(CenterUi ui, View view, List<Rival> rows, int x, int y, int w, Consumer<Key> open) {
        if (rows.isEmpty()) return empty(ui, x, y, w);
        int[] c = PLAYER_COLS;
        int color = CenterData.source().style().opponentColor();
        heading(ui, x, y, w, c, PLAYER_HEADER);
        for (int i = 0; i < rows.size(); i++) {
            Rival r = rows.get(i);
            int top = y + HEADER + i * ROW, ty = top + 14;
            row(ui, x, top, w, c[6], () -> open.accept(r.key));
            person(ui, x + c[0], top + ROW / 2, width(c, 0), r.label(), color);
            ui.text(x + c[1], ty, Integer.toString(r.fights.size()), width(c, 1), 13, Theme.TEXT);
            ui.text(x + c[2], ty, Integer.toString(r.wins), width(c, 2), 13, GREEN);
            ui.text(x + c[3], ty, Integer.toString(r.losses), width(c, 3), 13, RED);
            ui.text(x + c[4], ty, percent(r), width(c, 4), 13, Theme.TEXT);
            label(ui, x + c[5], ty, date(r.fights.getFirst(), view, false), width(c, 5), 13, Theme.TEXT_DIM);
        }
        return HEADER + rows.size() * ROW;
    }

    static void pager(CenterUi ui, int x, int y, int w, int page, int count, IntConsumer change) {
        int start = page * CenterHistoryIndex.PAGE_SIZE;
        int last = start + Math.min(CenterHistoryIndex.PAGE_SIZE, count - start);
        ui.text(x, y + 8, (start + 1) + "–" + last + " из " + count, w - 90, 12, Theme.TEXT_DIM);
        arrowButton(ui, x + w - 82, y, false, page > 0, () -> change.accept(page - 1));
        arrowButton(ui, x + w - 36, y, true, last < count, () -> change.accept(page + 1));
    }

    static void arrowButton(CenterUi ui, int x, int y, boolean right, boolean enabled, Runnable action) {
        int base = ui.hover(x, y, 36, 30) && enabled ? Theme.mix(Theme.SURFACE_ALT, ui.accent(), .15f) : Theme.SURFACE_ALT;
        ui.box(x, y, 36, 30, 7, Theme.BORDER);
        ui.box(x + 1, y + 1, 34, 28, 6, base);
        arrow(ui, x + 18, y + 15, right, enabled ? Theme.TEXT : Theme.alpha(Theme.TEXT_DIM, 90));
        if (enabled) ui.hit(x, y, 36, 30, action);
    }
}
