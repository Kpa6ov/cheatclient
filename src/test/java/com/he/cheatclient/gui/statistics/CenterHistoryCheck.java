package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.statistics.CenterData.Event;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.gui.statistics.CenterData.Snapshot;
import com.he.cheatclient.gui.statistics.CenterData.View;
import com.he.cheatclient.gui.statistics.CenterHistoryIndex.Rival;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.he.cheatclient.gui.statistics.CenterData.Outcome.*;
import static com.he.cheatclient.gui.statistics.CenterHistoryDuel.measurement;
import static com.he.cheatclient.gui.statistics.CenterHistoryIndex.*;
import static com.he.cheatclient.gui.statistics.CenterHistoryTable.*;

public final class CenterHistoryCheck {
    private static final Instant NOW = Instant.parse("2026-01-03T22:04:00Z");
    private static final ZoneId ZONE = ZoneId.of("Europe/Moscow");
    private static final Side UNKNOWN_DATA = new Side(-1, Double.NaN, -1, Double.NaN, -1, -1, false, false);
    private static final Side MEASURED = new Side(15, 5, 2, 0, 3, 0, true, false);
    private static final String A = "00112233-0000-4040-8000-112233445566";
    private static final String B = "00112233-0000-4040-8000-112233445567";
    private static final String LONG = "Имя".repeat(90) + "⚔";
    private static int checked;

    private static void test(boolean ok, String what) {
        checked++;
        if (!ok) throw new AssertionError(what);
    }

    private static Fight fight(int i, String server, long duration, Outcome result, Opponent... foes) {
        return new Fight("fight" + i, NOW.minusSeconds(i * 2L), duration, server, result, MEASURED,
                List.of(foes), List.of());
    }

    private static View view(String account, List<Fight> fights, String server) {
        var s = new Snapshot(account, account, true, 1, List.of("Local", "B"), fights, List.of(), Map.of(), null);
        return CenterData.select(s, 7, server, NOW, ZONE);
    }

    private static void filters() {
        var idx = new CenterHistoryIndex();
        idx.update(view("X", List.of(), ""));
        test(idx.matches().isEmpty() && idx.rivals().isEmpty(), "empty history");
        Opponent one = new Opponent(A, "Тёзка", UNKNOWN, MEASURED);
        Opponent two = new Opponent(B, "ТЁЗКА", LOSS, UNKNOWN_DATA);
        Opponent old = new Opponent(A, "Former", UNKNOWN, MEASURED);
        Opponent unknown = new Opponent(null, "Тёзка", UNKNOWN, MEASURED);
        Opponent anonymous = new Opponent("", "", UNKNOWN, MEASURED);
        Fight team = fight(1, "Local", -1, WIN, one, two);
        Fight renamed = fight(4, "B", 4000, LOSS, old);
        Fight solo = fight(2, "Local", 0, WIN, one);
        Fight loose = fight(3, "Local", 100, UNKNOWN, unknown);
        Fight other = fight(5, "B", 3500, LOSS, unknown);
        Fight hidden = fight(6, "Local", 12000, UNKNOWN, anonymous);
        Fight hidden2 = fight(7, "Local", -1, UNKNOWN, anonymous);
        Fight missing = fight(8, "B", -1, UNKNOWN);
        List<Fight> all = List.of(hidden2, loose, renamed, missing, other, solo, team, hidden);
        idx.update(view("X", all, ""));
        test(idx.rivals().size() == 6, "two UUIDs, two server-local aliases, two unknowns");
        Rival a = idx.rival(key(team, 0)), b = idx.rival(key(team, 1));
        test(!a.label().equalsIgnoreCase(b.label()) && !key(team, 0).equals(key(team, 1)), "same display name");
        test(a.fights.equals(List.of(team, solo, renamed)) && a.name.equals("Тёзка"), "last alias");
        test(a.wins == 1 && a.losses == 1 && a.winRate() == 50 && a.meanDuration() == 2000, "group not a win");
        test(b.wins == 0 && b.losses == 1 && b.meanDuration() < 0 && b.winRate() == 0, "confirmed per-foe result");
        test(percent(idx.rival(key(loose, 0))).equals(DASH), "no false 0%");
        test(idx.rival(key(loose, 0)) != idx.rival(key(other, 0)), "scope by server");
        test(received(team) == -1 && received(solo) == 15 && received(missing) == -1, "incomplete received hits");
        test(target(team, "", b.key) == 1 && target(team, "", a.key) == 0 && target(missing, "", null) < 0, "exact target");
        test(target(fight(9, "Local", 1, WIN, one, old), "form", null) == 1, "search second target");
        test(idx.matches().getFirst() == team && idx.matches().getLast() == missing, "newest");
        idx.battles.sort(1);
        test(idx.matches().getFirst() == missing, "oldest");
        idx.battles.sort(2);
        test(idx.matches().getFirst() == hidden && idx.matches().getLast().durationMs() < 0, "duration");
        idx.battles.query("  тЁз ");
        test(idx.matches().size() == 4, "case-insensitive substring through group");
        for (int i = 1; i <= 3; i++) {
            idx.battles.outcome(i);
            test(idx.matches().size() == (i == 1 ? 2 : 1), "result " + i);
            for (Fight f : idx.matches()) test(outcomeIndex(f.outcome()) == i, "combined search/outcome");
        }
        idx.people.query("foRMeR");
        test(idx.rivals().equals(List.of(a)), "search known alias");
        idx.people.query("none");
        test(idx.rivals().isEmpty(), "no matches");
        idx.people.clear();
        test(idx.rivals().getFirst() == a, "frequent");
        idx.people.sort(1);
        test(idx.rivals().getFirst() == a, "most wins");
        idx.people.sort(2);
        for (int i = 1; i < idx.rivals().size(); i++)
            test(normalize(idx.rivals().get(i-1).name).compareTo(normalize(idx.rivals().get(i).name)) <= 0, "name order");
        test(idx.update(view("X", all, "B")) && idx.matches().size() == 3 && idx.fight(team.id()) == null, "shared server");
        test(idx.battles.query().isEmpty() && idx.people.sort() == 0, "fresh filters");
    }

    private static void large() {
        var idx = new CenterHistoryIndex();
        List<Fight> rows = new ArrayList<>();
        for (int i = 0; i < 20_003; ++i)
            rows.add(fight(i, "Local", 1000 + i, i%2 == 0 ? WIN : LOSS,
                    new Opponent("id" + i, i == 0 ? LONG : "Nick" + i, UNKNOWN, MEASURED)));
        View data = view("X", rows, "");
        idx.update(data);
        var matches = idx.matches();
        var rivals = idx.rivals();
        test(matches.size() == rows.size() && rivals.size() == rows.size(), "large input");
        for (int i = 0; i < 1000; i++) {
            idx.update(data);
            test(matches == idx.matches() && rivals == idx.rivals(), "no per-frame filter or sort");
        }
        idx.battles.page(Integer.MAX_VALUE, matches.size());
        test(idx.battles.page() == 2000 && page(matches, 2000).size() == 3, "last page");
        idx.battles.query("⚔");
        test(idx.matches().equals(List.of(rows.getFirst())) && idx.battles.page() == 0, "long name / page reset");
        idx.people.page(2, rivals.size());
        idx.people.sort(2);
        test(idx.people.page() == 0, "sort resets page");
        idx.people.page(9, rivals.size());
        idx.update(view("X", rows.subList(0, 3), ""));
        test(idx.rivals().size() == 3 && idx.people.page() == 0, "retention clamps page");
        idx.people.query("Nick");
        test(idx.update(view("Y", List.of(), "")) && idx.people.query().isEmpty() && idx.matches().isEmpty()
                && idx.rivals().isEmpty() && idx.fight(rows.getFirst().id()) == null, "no cross-account history");
    }

    private static void detail() {
        Fight f = fight(0, "Local", 90123, UNKNOWN, new Opponent(A, "Тёзка", UNKNOWN, MEASURED));
        View data = view("X", List.of(f), "");
        test(date(f, data, false).equals("Сегодня, 01:04"), "day boundary in selected timezone");
        test(duration(3601000).equals("1:00:01") && duration(0).equals("00:00") && duration(-1).equals(DASH), "duration");
        for (int i = 0; i < 5; i++)
            test(measurement(UNKNOWN_DATA, i).equals(DASH) && measurement(null, i).equals(DASH), "unknown metric " + i);
        Side bad = new Side(0, 15, 0, Double.POSITIVE_INFINITY, 0, -1, true, true);
        test(measurement(bad, 1).equals(DASH) && measurement(bad, 2).equals(DASH), "invalid numbers");
        test(measurement(MEASURED, 1).equals("≈ 2,50 м") && measurement(MEASURED, 2).equals("0"), "known and estimated");
        Side estimate = new Side(0, 0, 0, 12.25, 0, 0, false, true);
        test(measurement(estimate, 2).equals("≈ 12,25"), "damage estimate");
        var sparse = new Fight("other", NOW, -1, "B", UNKNOWN, MEASURED, f.opponents(),
                List.of(new Event(-1, "", "neutral"), new Event(3001L, LONG, "opponent")));
        test(CenterHistoryDuel.height(sparse) == 626 && duration(sparse.events().getFirst().offsetMs()).equals(DASH),
                "missing event time never interpolated");
        var controller = new CenterHistory();
        controller.openFight(f); // overview may open a fight before first history render
        controller.update(data);
        test(controller.hasModal() && controller.mouseScrolled(-1), "scroll belongs to modal");
        controller.openRival(key(f, 0));
        controller.openAll(key(f, 0));
        controller.openFight(f);
        for (int i = 0; i < 4; ++i) test(controller.hasModal() && controller.back(), "escape level " + i);
        test(!controller.hasModal() && !controller.back() && !controller.mouseScrolled(-1), "return to overview");
        controller.openFight(f);
        controller.update(view("Y", List.of(), ""));
        test(!controller.hasModal(), "close stale modal on account change");
    }

    public static void main(String[] args) {
        filters();
        large();
        detail();
        System.out.println("CenterHistoryCheck PASS: " + checked
                + " assertions, 20003 fights, 1000 cached reads, UUID/group isolation, filter/sort/page, timeline, stack.");
    }
}
