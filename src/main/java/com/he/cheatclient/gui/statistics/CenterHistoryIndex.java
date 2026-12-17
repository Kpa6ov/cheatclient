package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.View;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** An index of the selected, retained fights, not a second statistics store. */
final class CenterHistoryIndex {
    static final int PAGE_SIZE = 10;
    static final int RECENT = 5;

    // Name-only observations are server-local. Never alias them to an identified player.
    record Key(String id, String server, String alias) {}

    static Key key(Fight fight, int position) {
        Opponent opponent = fight.opponents().get(position);
        String id = opponent.id();
        if (id != null && !id.isBlank())
            return new Key(id.strip().toLowerCase(Locale.ROOT), "", "");
        String name = normalize(opponent.name());
        if (!name.isEmpty()) return new Key("", fight.server(), name);
        return new Key("", fight.server(), "\u0000" + fight.id() + ":" + position);
    }

    static String normalize(String s) { return s.strip().toLowerCase(Locale.ROOT); }

    static final class Rival {
        final Key key;
        final List<Fight> fights = new ArrayList<>();
        private final HashSet<String> aliases = new HashSet<>();
        String name;
        int wins, losses, measuredTimes;
        private double meanTime;
        int number;

        private Rival(Key key, String name) {
            this.key = key;
            this.name = name;
        }

        private void add(Fight fight, Opponent opponent) {
            if (name.isBlank()) name = opponent.name();
            aliases.add(normalize(opponent.name()));
            fights.add(fight);
            // A group result is not proof of an individual win against every participant.
            Outcome result = opponent.outcome();
            if (result == Outcome.UNKNOWN && fight.opponents().size() == 1) result = fight.outcome();
            if (result == Outcome.WIN) wins++;
            else if (result == Outcome.LOSS) losses++;
            if (fight.durationMs() >= 0)
                meanTime += (fight.durationMs() - meanTime) / ++measuredTimes;
        }

        String label() {
            String label = name.isBlank() ? "Неизвестный" : name;
            return number == 0 ? label : label + " · " + number;
        }

        long meanDuration() { return measuredTimes == 0 ? -1 : Math.round(meanTime); }
        double winRate() { return wins + losses == 0 ? Double.NaN : 100d * wins / (wins + losses); }
        boolean matches(String query) {
            if (query.isEmpty()) return true;
            for (String alias : aliases) if (alias.contains(query)) return true;
            return false;
        }
    }

    /** Local filters survive modal transitions but not a different account. */
    static final class Filter {
        private String query = "";
        private int sort, outcome, page;
        private boolean dirty = true;

        String query() { return query; }
        int sort() { return sort; }
        int outcome() { return outcome; }
        int page() { return page; }
        void query(String value) { if (!query.equals(value)) { query = value; invalidate(); } }
        void sort(int value) { if (sort != value) { sort = value; invalidate(); } }
        void outcome(int value) { if (outcome != value) { outcome = value; invalidate(); } }
        void page(int value, int count) { page = Math.clamp(value, 0, Math.max(0, (count - 1) / PAGE_SIZE)); }
        void invalidate() { dirty = true; page = 0; }
        void clear() { query = ""; sort = outcome = 0; invalidate(); }
    }

    private static final Comparator<Fight> NEWEST = Comparator.comparing(Fight::start).reversed().thenComparing(Fight::id);
    private static final Comparator<Rival> BY_NAME = Comparator.comparing(r -> normalize(r.name));
    private static final Comparator<Rival> FREQUENT = Comparator.comparingInt((Rival r) -> r.fights.size()).reversed();
    private static final Comparator<Rival> WINS = Comparator.comparingInt((Rival r) -> r.wins).reversed();
    final Filter battles = new Filter(), people = new Filter();
    private final Map<Key, Rival> opponents = new LinkedHashMap<>();
    private final Map<String, Fight> byId = new HashMap<>();
    private List<Fight> matches = List.of();
    private List<Rival> rivals = List.of();
    private View view;

    void reset() {
        view = null;
        opponents.clear();
        byId.clear();
        battles.clear();
        people.clear();
        matches = List.of();
        rivals = List.of();
    }

    boolean update(View fresh) {
        if (view == fresh) return false;
        boolean scopeChanged = view != null && (!view.snapshot().accountId().equals(fresh.snapshot().accountId())
                || view.snapshot().available() != fresh.snapshot().available()
                || !view.server().equals(fresh.server()) || view.periodDays() != fresh.periodDays()
                || !view.zone().equals(fresh.zone()) || !view.to().equals(fresh.to()));
        if (scopeChanged) reset();
        view = fresh;
        // An unchanged filter keeps its page when a new fight is recorded.
        battles.dirty = people.dirty = true;
        opponents.clear();
        byId.clear();
        Map<String, Integer> names = new HashMap<>();
        // CenterData.select guarantees newest first. This also chooses the current alias for a UUID.
        for (Fight fight : view.fights()) {
            byId.put(fight.id(), fight);
            for (int i = 0; i < fight.opponents().size(); i++) {
                Opponent opponent = fight.opponents().get(i);
                Key key = key(fight, i);
                Rival rival = opponents.computeIfAbsent(key, k -> new Rival(k, opponent.name()));
                if (rival.fights.isEmpty() || rival.fights.getLast() != fight) rival.add(fight, opponent);
            }
        }
        for (Rival rival : opponents.values()) names.merge(normalize(rival.name), 1, Integer::sum);
        Map<String, Integer> seen = new HashMap<>();
        for (Rival rival : opponents.values()) {
            String name = normalize(rival.name);
            if (names.get(name) > 1) rival.number = seen.merge(name, 1, Integer::sum);
        }
        return scopeChanged;
    }

    Fight fight(String id) { return byId.get(id); }
    Rival rival(Key key) { return opponents.get(key); }

    List<Fight> matches() {
        if (battles.dirty) {
            String needle = normalize(battles.query);
            List<Fight> result = new ArrayList<>();
            for (Fight fight : view.fights()) {
                if (battles.outcome != 0 && outcomeIndex(fight.outcome()) != battles.outcome) continue;
                if (!needle.isEmpty() && fight.opponents().stream().noneMatch(o -> normalize(o.name()).contains(needle))) continue;
                result.add(fight);
            }
            if (battles.sort == 1) result.sort(Comparator.comparing(Fight::start).thenComparing(Fight::id));
            else if (battles.sort == 2) result.sort(Comparator.comparingLong(Fight::durationMs).reversed().thenComparing(NEWEST));
            matches = List.copyOf(result);
            battles.page(battles.page, matches.size());
            battles.dirty = false;
        }
        return matches;
    }

    List<Rival> rivals() {
        if (people.dirty) {
            String needle = normalize(people.query);
            Comparator<Rival> order = switch (people.sort) {
                case 1 -> WINS.thenComparing(FREQUENT).thenComparing(BY_NAME);
                case 2 -> BY_NAME;
                default -> FREQUENT.thenComparing(BY_NAME);
            };
            rivals = opponents.values().stream().filter(r -> r.matches(needle)).sorted(order).toList();
            people.page(people.page, rivals.size());
            people.dirty = false;
        }
        return rivals;
    }

    static int outcomeIndex(Outcome outcome) {
        return switch (outcome) { case WIN -> 1; case LOSS -> 2; case UNKNOWN -> 3; };
    }

    static <T> List<T> page(List<T> values, int page) {
        int start = Math.clamp((long) page * PAGE_SIZE, 0, values.size());
        return values.subList(start, start + Math.min(PAGE_SIZE, values.size() - start));
    }

    static int target(Fight fight, String query, Key selected) {
        for (int i = 0; i < fight.opponents().size(); i++) {
            if (selected == null ? query.isEmpty() || normalize(fight.opponents().get(i).name()).contains(query)
                    : key(fight, i).equals(selected)) return i;
        }
        return -1;
    }

    static long received(Fight fight) {
        if (fight.metrics() != null && fight.metrics().receivedHits() >= 0) return fight.metrics().receivedHits();
        if (fight.opponents().isEmpty()) return -1;
        long total = 0;
        for (Opponent opponent : fight.opponents()) {
            long hits = opponent.side().hits();
            if (hits < 0 || total > Long.MAX_VALUE - hits) return -1;
            total += hits;
        }
        return total;
    }
}
