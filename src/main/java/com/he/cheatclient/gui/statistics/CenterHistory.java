package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.View;
import com.he.cheatclient.gui.statistics.CenterHistoryIndex.Filter;
import com.he.cheatclient.gui.statistics.CenterHistoryIndex.Key;
import com.he.cheatclient.gui.statistics.CenterHistoryIndex.Rival;

import java.util.ArrayDeque;
import java.util.List;

import static com.he.cheatclient.gui.statistics.CenterHistoryIndex.PAGE_SIZE;
import static com.he.cheatclient.gui.statistics.CenterHistoryIndex.RECENT;
import static com.he.cheatclient.gui.statistics.CenterHistoryTable.*;

/** Scoped to one screen. Screen scroll, list filters, and nested dialog scroll are independent. */
final class CenterHistory {
    private static final String[] ORDER = {"Сначала новые", "Сначала старые", "Длительность"};
    private static final String[] RIVAL_ORDER = {"Чаще встречались", "Больше побед", "По имени"};
    private static final int WIDTH = 670;
    private static final int MAX_BACK = 24;
    private enum Menu { RESULT, TIME, PEOPLE }

    private final CenterHistoryIndex index = new CenterHistoryIndex();
    private final ArrayDeque<Card> cards = new ArrayDeque<>();
    private Menu menu;
    private int menuX, menuY, menuWidth;

    private static final class Card {
        final String fightId;
        Key rival;
        final boolean all;
        int page, scroll, maxScroll;

        Card(String fightId, Key rival, boolean all) {
            this.fightId = fightId;
            this.rival = rival;
            this.all = all;
        }
    }

    void reset() {
        index.reset();
        cards.clear();
        menu = null;
    }

    void update(View view) {
        if (index.update(view)) {
            cards.clear();
            menu = null;
        }
    }

    private void push(Card card) {
        menu = null;
        if (cards.size() == MAX_BACK) cards.removeLast();
        cards.push(card);
    }

    void openFight(Fight fight) { openFight(fight, fight.opponents().isEmpty() ? -1 : 0); }

    private void openFight(Fight fight, int target) {
        push(new Card(fight.id(), target < 0 ? null : CenterHistoryIndex.key(fight, target), false));
    }

    void openRival(Key key) { push(new Card(null, key, false)); }
    void openAll(Key key) { push(new Card(null, key, true)); }

    boolean hasModal() { return menu != null || !cards.isEmpty(); }
    boolean back() {
        if (menu != null) menu = null;
        else if (!cards.isEmpty()) cards.pop();
        else return false;
        return true;
    }

    boolean mouseScrolled(double amount) {
        if (!hasModal()) return false;
        Card c = cards.peek();
        if (c != null && Double.isFinite(amount))
            c.scroll = (int) Math.round(Math.clamp(c.scroll - 48d * amount, 0, c.maxScroll));
        return true;
    }

    /** Overview delegates the click through its owning screen, retaining the underlying tab. */
    static int table(CenterUi ui, View view, List<Fight> rows, int x, int y, int w) {
        return fights(ui, view, rows, x, y, w, "", null, (fight, i) -> ui.openFight(fight));
    }

    void render(CenterUi ui, View view, int tab) {
        update(view);
        int x = ui.x(), y = ui.y(), w = ui.w();
        boolean fights = tab == 1;
        Filter filter = fights ? index.battles : index.people;
        List<Fight> battles = fights ? index.matches() : List.of();
        List<Rival> rivals = fights ? List.of() : index.rivals();
        int n = fights ? battles.size() : rivals.size(), page = filter.page();
        int rows = Math.min(PAGE_SIZE, n - page * PAGE_SIZE);
        int height = n == 0 ? 168 : 150 + ROW * rows;
        ui.box(x, y, w, height, 15, Theme.BORDER);
        ui.box(x + 1, y + 1, w - 2, height - 2, 14, Theme.SURFACE);
        ui.field(fights ? "fight-search" : "rival-search", x + 19, y + 15, 222, 36,
                filter.query(), "Найти противника", filter::query);
        if (fights) select(ui, x + w - 361, y + 15, 142, Menu.RESULT);
        select(ui, x + w - 209, y + 15, 190, fights ? Menu.TIME : Menu.PEOPLE);
        if (fights)
            fights(ui, view, CenterHistoryIndex.page(battles, page), x + 1, y + 63, w - 2,
                    CenterHistoryIndex.normalize(filter.query()), null, this::openFight);
        else
            rivals(ui, view, CenterHistoryIndex.page(rivals, page), x + 1, y + 63, w - 2, this::openRival);
        if (n > 0) pager(ui, x + 19, y + height - 43, w - 38, page, n, p -> filter.page(p, n));
        String order = CenterData.source().style().swapped() ? "противник / ты" : "ты / противник";
        String note = fights ? "Удары показаны в порядке «" + order + "». Нажми на строку, чтобы открыть подробности."
                : "Процент побед учитывает только известные исходы. Нажми на строку, чтобы открыть встречи.";
        ui.text(x, y + height + 12, note, w, 12, Theme.TEXT_DIM);
        ui.contentHeight(height + 36);
    }

    private static String[] options(Menu kind) {
        return switch (kind) { case RESULT -> OUTCOMES; case TIME -> ORDER; case PEOPLE -> RIVAL_ORDER; };
    }

    private int current(Menu kind) {
        return switch (kind) {
            case RESULT -> index.battles.outcome();
            case TIME -> index.battles.sort();
            case PEOPLE -> index.people.sort();
        };
    }

    private void change(Menu kind, int value) {
        switch (kind) {
            case RESULT -> index.battles.outcome(value);
            case TIME -> index.battles.sort(value);
            case PEOPLE -> index.people.sort(value);
        }
        menu = null;
    }

    private void select(CenterUi ui, int x, int y, int w, Menu kind) {
        boolean active = menu == kind;
        ui.box(x, y, w, 36, 8, active ? ui.accent() : Theme.BORDER);
        ui.box(x + 1, y + 1, w - 2, 34, 7, ui.hover(x, y, w, 36) ? Theme.HEADER : Theme.SURFACE_ALT);
        ui.text(x + 12, y + 10, options(kind)[current(kind)], w - 42, 13, Theme.TEXT);
        ui.line(x + w - 22, y + 16, x + w - 18, y + 20, Theme.TEXT_DIM);
        ui.line(x + w - 18, y + 20, x + w - 14, y + 16, Theme.TEXT_DIM);
        if (active) {
            menuX = x;
            menuY = y;
            menuWidth = w;
        }
        ui.hit(x, y, w, 36, () -> menu = kind);
    }

    private void drawMenu(CenterUi ui) {
        Menu kind = menu;
        String[] items = options(kind);
        int h = 8 + 34 * items.length;
        int x = Math.clamp(menuX, 4, ui.w() - menuWidth - 4);
        int y = Math.clamp(menuY + 41, 4, ui.h() - h - 4);
        int w = menuWidth;
        ui.hit(x, y, w, h, () -> {});
        ui.box(x, y, w, h, 9, Theme.BORDER);
        ui.box(x + 1, y + 1, w - 2, h - 2, 8, Theme.alpha(Theme.SURFACE, 255));
        for (int i = 0; i < items.length; ++i) {
            int value = i, top = y + 4 + 34 * i;
            boolean selected = i == current(kind);
            if (selected || ui.hover(x + 4, top, w - 8, 34))
                ui.box(x + 4, top, w - 8, 34, 6, selected ? Theme.alpha(ui.accent(), 29) : 0x0affffff);
            ui.text(x + 12, top + 9, items[i], w - 24, 13, selected ? ui.accent() : Theme.TEXT);
            ui.hit(x + 4, top, w - 8, 34, () -> change(kind, value));
        }
    }

    void renderModal(CenterUi ui, View view) {
        update(view);
        if (!hasModal()) return;
        ui.hit(0, 0, ui.w(), ui.h(), this::back);
        if (menu != null) {
            drawMenu(ui);
            return;
        }
        Card card = cards.peek();
        Fight fight = card.fightId == null ? null : index.fight(card.fightId);
        Rival rival = index.rival(card.rival);
        if (card.fightId == null ? rival == null : fight == null) {
            // No stale card/export after eviction, clear or account switch.
            back();
            return;
        }
        int rows = 0;
        if (fight == null) {
            card.page = Math.min(card.page, (rival.fights.size() - 1) / PAGE_SIZE);
            rows = Math.min(card.all ? PAGE_SIZE : RECENT, rival.fights.size() - card.page * PAGE_SIZE);
        }
        int desired = fight != null ? CenterHistoryDuel.height(fight) : (card.all ? 162 : 285) + ROW * rows;
        int h = Math.min(ui.h() - 28, desired);
        int x = (ui.w() - WIDTH) / 2, y = (ui.h() - h) / 2, bottom = y + h;
        int fixed = fight != null ? 105 : 49;
        int top = y + 60, limit = bottom - fixed;
        card.maxScroll = desired - h;
        card.scroll = Math.min(card.scroll, card.maxScroll);
        ui.fill(0, 0, ui.w(), ui.h(), 0xc504050a);
        ui.hit(x, y, WIDTH, h, () -> {});
        ui.box(x, y, WIDTH, h, 17, Theme.mix(Theme.BORDER, Theme.TEXT_DIM, .22f));
        ui.box(x + 1, y + 1, WIDTH - 2, h - 2, 16, Theme.alpha(Theme.SURFACE, 255));
        String title = fight != null ? "Сводка боя" : card.all ? "Все встречи · " + rival.label() : "Противник";
        label(ui, x + 23, y + 27, title, WIDTH - 100, 16, Theme.TEXT);
        int close = x + WIDTH - 59;
        ui.button(close, y + 23, 36, 30, "", this::back);
        ui.line(close + 14, y + 34, close + 22, y + 42, Theme.TEXT);
        ui.line(close + 22, y + 34, close + 14, y + 42, Theme.TEXT);
        ui.pushClip(x + 12, top, WIDTH - 24, limit - top);
        try {
            int base = y - card.scroll;
            if (fight == null) rivalBody(ui, view, x + 23, base, card, rival);
            else {
                int pos = CenterHistoryIndex.target(fight, "", card.rival);
                if (pos < 0 && !fight.opponents().isEmpty()) pos = 0;
                CenterHistoryDuel.body(ui, view, x + 23, base, top, limit, fight, pos,
                        target -> card.rival = CenterHistoryIndex.key(fight, target));
            }
        } finally {
            ui.popClip();
        }
        if (card.maxScroll > 0) {
            int track = limit - top;
            int thumb = Math.max(26, Math.round(track * (float)track / (track + card.maxScroll)));
            int offset = Math.round(card.scroll * (float)(track - thumb) / card.maxScroll);
            ui.box(x + WIDTH - 10, top + offset, 4, thumb, 2, Theme.TEXT_DIM);
        }
        if (fight != null) {
            CenterHistoryDuel.footer(ui, x + 23, bottom, fight, rival,
                    () -> openRival(card.rival));
        } else if (card.all) {
            pager(ui, x + 23, bottom - 43, WIDTH - 46, card.page, rival.fights.size(), p -> {
                card.page = p;
                card.scroll = 0;
            });
        } else {
            link(ui, x + 23, bottom - 49, "Все встречи", 240, () -> openAll(rival.key));
        }
    }

    private void rivalBody(CenterUi ui, View view, int x, int y, Card card, Rival r) {
        int w = WIDTH - 46;
        List<Fight> encounters;
        if (card.all) {
            encounters = CenterHistoryIndex.page(r.fights, card.page);
        } else {
            person(ui, x, y + 80, w - 180, r.label(), CenterData.source().style().opponentColor());
            ui.right(x + w - 170, y + 72, percent(r) + " побед", 170, 13, GREEN);
            ui.fill(x, y + 108, w, 1, Theme.BORDER);
            ui.text(x, y + 125, "Встреч " + r.fights.size(), 195, 13, Theme.TEXT);
            ui.center(x + 195, y + 125, "Побед " + r.wins, w - 390, 13, GREEN);
            ui.right(x + w - 195, y + 125, "Поражений " + r.losses, 195, 13, RED);
            ui.text(x, y + 160, "Среднее время боя · " + duration(r.meanDuration()), w, 13, Theme.TEXT_DIM);
            encounters = r.fights.subList(0, Math.min(RECENT, r.fights.size()));
        }
        fights(ui, view, encounters, x, y + (card.all ? 67 : 204), w, "", r.key, this::openFight);
    }

    static void link(CenterUi ui, int x, int y, String msg, int maxWidth, Runnable action) {
        int w = Math.min(ui.textWidth(msg, 13) + 22, maxWidth);
        int color = ui.hover(x, y, w, 36) ? Theme.mix(ui.accent(), Theme.TEXT, .3f) : ui.accent();
        label(ui, x, y + 10, msg, w - 20, 13, color);
        arrow(ui, x + w - 8, y + 18, true, color);
        ui.hit(x, y, w, 36, action);
    }
}
