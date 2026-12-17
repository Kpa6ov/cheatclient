package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.gui.statistics.CenterData.View;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** Computed once per immutable selection. The chart and the cards share the same denominators. */
record CenterAnalyticsData(Summary overall, List<Bucket> buckets, List<Fight> recent, long bucketDays) {
    record Bucket(LocalDate first, LocalDate last, Summary summary) {}

    /** A missing observation is distinct from a measured zero. Percentages are in 0..100. */
    record Summary(Counts counts, long bestStreak, boolean estimatedRange,
                   boolean estimatedDamage, boolean estimatedReceived) {
        private static double divide(double n, double d) {
            return n >= 0 && Double.isFinite(n) && d > 0 && Double.isFinite(d) ? n / d : Double.NaN;
        }
        double kd() { return counts == null ? Double.NaN : divide(counts.kills(), counts.deaths()); }
        double winRate() {
            if (counts == null || counts.losses() < 0) return Double.NaN;
            return 100 * divide(counts.wins(), (double) counts.wins() + counts.losses());
        }
        double accuracy() {
            if (counts == null || counts.manualMisses() < 0) return Double.NaN;
            return 100 * divide(counts.manualHits(), (double) counts.manualHits() + counts.manualMisses());
        }
        double range() { return counts == null ? Double.NaN : divide(counts.rangeSum(), counts.rangeCount()); }
        double meanMillis() {
            return counts == null ? Double.NaN : divide(counts.fightMillis(), counts.fightCount());
        }
        double damage() {
            return counts == null || counts.damageSamples() <= 0 ? Double.NaN : measured(counts.damage());
        }
        double received() {
            return counts == null || counts.receivedDamageSamples() <= 0 ? Double.NaN : measured(counts.receivedDamage());
        }
        long cancelled() {
            if (counts == null || counts.both() < 0 || counts.both() > Math.min(counts.noMiss(),counts.fullCharge()))
                return -1;
            long onlyFirst = counts.noMiss() - counts.both();
            if (Long.MAX_VALUE - onlyFirst < counts.fullCharge()) return -1;
            long result = onlyFirst + counts.fullCharge();
            return counts.manualClicks() >= 0 && result > counts.manualClicks() ? -1 : result;
        }
        long issued() {
            long cancelled = cancelled();
            return cancelled < 0 || counts.manualClicks() < 0 ? -1 : counts.manualClicks() - cancelled;
        }
        double card(int index) {
            if (counts == null) return Double.NaN;
            return switch (index) {
                case 0 -> measured(counts.kills());
                case 1 -> measured(counts.deaths());
                case 2 -> kd();
                case 3 -> measured(counts.wins());
                case 4 -> accuracy();
                case 5 -> range();
                case 6 -> measured(counts.totems());
                case 7 -> measured(bestStreak);
                default -> throw new IllegalArgumentException("card");
            };
        }
        double plot(int metric, boolean second) {
            if (counts == null) return Double.NaN;
            return switch (metric) {
                case 0 -> measured(second ? counts.deaths() : counts.kills());
                case 1 -> measured(second ? counts.losses() : counts.wins());
                case 2 -> second ? received() : damage();
                case 3 -> measured(second ? counts.receivedHits() : counts.hits());
                case 4 -> measured(second ? counts.enemyTotems() : counts.totems());
                default -> throw new IllegalArgumentException("metric");
            };
        }
        private static double measured(double v) {
            return Double.isFinite(v) && v >= 0 ? v : Double.NaN;
        }
    }

    /** Partition local calendar dates rather than dividing epoch milliseconds by 86,400,000. */
    static CenterAnalyticsData from(View view) {
        long length = Math.max(1, ChronoUnit.DAYS.between(view.from(), view.to()) + 1);
        // Keep 7/30 day plots daily; for a long history at most 18 comparable intervals.
        long span = length <= 30 ? 1 : Math.ceilDiv(length,18L);
        Group[] groups = new Group[(int) Math.ceilDiv(length,span)];
        for (int i = 0; i < groups.length; i++) groups[i] = new Group();
        Group total = new Group();
        total.counts = view.totals();

        for (var day : view.days()) {
            int index = (int) (ChronoUnit.DAYS.between(view.from(),day.date()) / span);
            groups[index].add(day.counts());
        }
        // Never add fight metrics to the same counters already recorded by the event source.
        boolean useRecords = view.days().isEmpty();
        boolean foldOverall = useRecords && view.totals() == null;
        for (Fight fight : view.fights().reversed()) {
            LocalDate date = fight.start().atZone(view.zone()).toLocalDate();
            int index = (int) (ChronoUnit.DAYS.between(view.from(),date) / span);
            Group group = groups[index];
            if (useRecords) {
                Counts counts = fight.metrics() != null ? fight.metrics() : recorded(fight);
                group.add(counts);
                if (foldOverall) total.add(counts);
            }
            group.observe(fight);
            total.observe(fight);
        }

        List<Bucket> buckets = new ArrayList<>(groups.length);
        for (int i = 0; i < groups.length; i++) {
            LocalDate start = view.from().plusDays(span*i);
            LocalDate end = view.from().plusDays(Math.min(length-1,span*(i+1)-1));
            buckets.add(new Bucket(start, end, groups[i].summary()));
        }
        return new CenterAnalyticsData(total.summary(), List.copyOf(buckets),
                List.copyOf(view.fights().subList(0, Math.min(4, view.fights().size()))), span);
    }

    private static final class Group {
        Counts counts;
        long wins, losses, unknown, streak, best;
        boolean estimatedRange, estimatedDamage, estimatedReceived;
        void add(Counts next) { counts = counts == null ? next : counts.plus(next); }
        void observe(Fight fight) {
            switch (fight.outcome()) {
                case WIN -> { wins++; best = Math.max(best, ++streak); }
                case LOSS -> { losses++; streak = 0; }
                case UNKNOWN -> unknown++; // no known win and no confirmed loss
            }
            estimatedRange |= fight.self().estimatedRange() && fight.self().rangeCount() > 0;
            estimatedDamage |= fight.self().estimatedDamage() && Double.isFinite(fight.self().damage());
            for (var enemy : fight.opponents()) {
                Side side = enemy.side();
                estimatedReceived |= side != null && side.estimatedDamage() && Double.isFinite(side.damage());
            }
        }
        Summary summary() {
            // Maxima from separate servers cannot be added or used as a single chronology.
            boolean complete = counts != null && counts.wins() == wins && counts.losses() == losses
                    && counts.unknown() == unknown && counts.fightCount() == wins + losses + unknown;
            long record = counts == null ? -1 : complete ? best : counts.bestStreak();
            return new Summary(counts, record, estimatedRange, estimatedDamage, estimatedReceived);
        }
    }

    /** Older records can supply outcomes and measured sides, not unrecorded kills or click decisions. */
    private static Counts recorded(Fight fight) {
        Side me = fight.self();
        long got = 0, enemyTotems = 0, samples = 0;
        double received = 0;
        for (var enemy : fight.opponents()) {
            Side side = enemy.side();
            got = accumulate(got,side == null ? -1 : side.hits());
            enemyTotems = accumulate(enemyTotems,side == null ? -1 : side.totems());
            if (side != null && Double.isFinite(side.damage()) && side.damage() >= 0) {
                received += side.damage();
                samples++;
            }
        }
        if (fight.opponents().isEmpty()) got = enemyTotems = -1;
        boolean hasDamage = me.damage() >= 0 && Double.isFinite(me.damage());
        return new Counts(-1,-1, fight.outcome()==Outcome.WIN?1:0, fight.outcome()==Outcome.LOSS?1:0,
                fight.outcome()==Outcome.UNKNOWN?1:0, -1, me.hits(),me.rangeSum(),me.rangeCount(),
                hasDamage ? me.damage() : 0, hasDamage ? 1 : 0,me.totems(),fight.durationMs(),1,
                -1,-1,-1,-1,-1,received,samples,got,enemyTotems,-1);
    }
    private static long accumulate(long value,long add) {
        if (value < 0 || add < 0 || Long.MAX_VALUE-value < add) return -1;
        return value + add;
    }
}
