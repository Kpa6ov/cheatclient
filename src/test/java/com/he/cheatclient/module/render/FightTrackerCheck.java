package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.module.render.FightHudLayout.Duel;
import com.he.cheatclient.statistics.Statistics.Kind;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static com.he.cheatclient.module.render.FightTimer.*;

/** Deterministic clock and immutable comparisons. No game, files, sleeps or real input. */
public final class FightTrackerCheck {
    private static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }

    private static final class Recorder implements FightTimer.Recorder {
        int starts, ends, manualStops, expirations;
        boolean active, accept = true;
        public boolean recording() { return active; }
        public boolean begin() {
            check(!active, "duplicate begin");
            if (!accept) return false;
            starts++;
            return active = true;
        }
        public void end() {
            manualStops++;
            close();
        }
        public void timeout() {
            expirations++;
            close();
        }
        private void close() {
            check(active, "duplicate end");
            active = false;
            ends++;
        }
    }

    private static void timeline() {
        Recorder r = new Recorder();
        FightTimer timer = new FightTimer(r);
        for (Kind kind : Kind.values()) if (kind != Kind.DEALT && kind != Kind.RECEIVED)
            check(!timer.before(0, HYBRID, 30, kind) && !r.active, "false start " + kind);
        check(timer.before(0, HYBRID, 30, Kind.DEALT) && r.active, "outgoing starts");
        timer.advance(29_900, HYBRID, 30);
        check(r.ends == 0 && timer.remaining(29_900, HYBRID, 30) > 0, "29.9 seconds");
        timer.advance(30_000, HYBRID, 30);
        timer.advance(30_050, HYBRID, 30);
        check(!r.active && r.ends == 1 && r.expirations == 1 && r.manualStops == 0,
                "inclusive 30 seconds; timeout once, never a manual stop");
        check(timer.finish(30_000,"one") && !timer.finish(31_000,"one"), "completion idempotent");
        check(timer.summaryAlpha(30_000) == 255 && timer.summaryAlpha(34_721) <= 255, "visible");
        int last=255;
        for(int ms=0;ms<=5_000;ms++) {
            int alpha = timer.summaryAlpha(30_000L + ms);
            check(alpha <= last && alpha >= 0, "monotonic fade");
            last=alpha;
        }
        check(last == 0 && timer.summaryAlpha(34_860) == 128, "5 s fade");
        check(timer.before(36_000, HYBRID, 30, Kind.RECEIVED), "incoming starts");
        timer.before(65_999, HYBRID, 30, Kind.DEALT);
        timer.advance(66_001, HYBRID, 30);
        check(r.active && r.starts == 2 && r.ends == 1, "renew before deadline");
        timer.before(95_998, HYBRID, 30, Kind.TOTEM);
        timer.before(95_999, HYBRID, 30, Kind.RECEIVED);
        check(r.active && r.starts == 3 && r.ends == 2, "boundary hit starts fresh, totem not a hit");
        timer.toggle(96_000, HYBRID, 30);
        check(r.manualStops == 1 && r.expirations == 2, "explicit stop before deadline");
        timer.finish(96_000,"two");
        check(timer.summaryAlpha(96_001) > 0, "result visible");
        timer.toggle(96_010, HYBRID, 30);
        check(timer.summaryAlpha(96_010) == 0 && r.active, "manual restart displaces result");
        timer.toggle(96_050, HYBRID, 30);
        timer.finish(96_050,"three");
        timer.before(96_051, AUTO, 5, Kind.DEALT);
        check(r.active && timer.summaryAlpha(96_051) == 0, "incoming new combat displaces result");
        check(!timer.toggle(96_055, AUTO, 5) && r.active, "auto ignores key");
        timer.advance(101_051, AUTO, 5);
        check(!r.active, "shortest timeout");
        check(!timer.before(102_000, MANUAL, 30, Kind.RECEIVED), "manual no auto-start");
        timer.toggle(102_010, MANUAL, 30);
        timer.advance(8_500_000, MANUAL, 30);
        check(r.active && timer.remaining(8_500_000, MANUAL, 30) == 0, "manual no timeout");
        timer.advance(9_000_000, HYBRID, 90);
        timer.advance(9_089_999, HYBRID, 90);
        check(r.active, "mode change and maximum timeout");
        timer.advance(9_090_000, HYBRID, 90);
        check(!r.active && r.starts == r.ends && r.expirations == 4 && r.manualStops == 2,
                "complete at maximum timeout; distinguish all stop causes");
        timer.finish(9_090_000, "final");
        timer.reset();
        r.accept = false;
        check(timer.summaryAlpha(9_090_001) == 0 && !timer.before(9_090_002, AUTO, 30, Kind.DEALT),
                "scope reset, rejected start");
        check(!r.active, "rejected start must not become live");
        r.accept = true;
        timer.before(10_000_000, HYBRID, 30, Kind.DEALT);
        timer.advance(10_029_999, HYBRID, 30);
        check(r.active, "last millisecond before deadline is still live");
        timer.toggle(10_030_000, HYBRID, 30);
        check(r.active && r.expirations == 5 && r.manualStops == 2,
                "key at the deadline starts a new fight after a timeout, not a second stop");
        timer.toggle(10_030_001, HYBRID, 30);
        check(!r.active && r.expirations == 5 && r.manualStops == 3, "new fight stops manually");
    }

    private static void players() {
        var a = new Opponent("a", "Первый", Outcome.UNKNOWN, new Side(4, 9.5, 4, 3.8, 2, 1, true, true));
        var b = new Opponent("b", "Второй", Outcome.UNKNOWN, new Side(2, 0, 0, Double.NaN, 1, 0, false, false));
        var all = new Side(7, 0, 0, Double.NaN, 5, 2, false, false);
        var own = Map.of("a", new Side(6, 5.48, 2, 4.4, 5, 2, false, false),
                "b", new Side(1, 0, 0, Double.NaN, 1, 2, false, false));
        for (var peer : List.of(a,b,a)) {
            var fight = new Fight("id", Instant.EPOCH, 84_000, "local", Outcome.UNKNOWN, all,
                    List.of(peer, peer == a ? b : a), List.of());
            Duel duel = Duel.read(fight,false,own::get);
            check(duel.opponentId().equals(peer.id()) && duel.opponent().equals(peer.side()), "opponent identity");
            check(duel.side(true).equals(own.get(peer.id())) && duel.side(false).equals(peer.side()), "matched columns");
            check(duel.self().totems() == 2 && duel.opponent().totems() == (peer == a ? 1 : 0), "totems");
            check(duel.title(true).equals("01:24") && duel.title(false).isEmpty(), "clock");
            check(Duel.read(fight,true,own::get).title(false).equals("Завершён"), "no fabricated win");
            check(Duel.read(fight,true,id -> null).self() == null, "never aggregate against one player");
        }
        check(FightHudLayout.text(a.side(),1).equals("≈ 2,38 м"), "estimated range");
        check(FightHudLayout.text(own.get("a"),1).equals("2,74 м"), "range uses rangeCount");
        check(FightHudLayout.text(b.side(),1).equals("—") && FightHudLayout.text(b.side(),2).equals("—"), "missing values");
        check(FightHudLayout.split(a.side(),b.side(),1,241)==-1, "no inferred ratio");
        check(FightHudLayout.text(a.side(),2).equals("≈ 3,8"), "estimated damage");
        check(FightHudLayout.clock(7201).equals("120:01"), "long clock");
        for (int i=0;i<5;i++) check(FightHudLayout.text(null,i).equals("—"), "neutral preview");
    }

    private static int geometry() {
        int count=0;
        check(FightHudLayout.height(1,3,true)==122 && FightHudLayout.height(2,5,true)==198, "design boxes");
        check(FightHudLayout.reserve(600,20,0,true,false,false)==88, "design bottom");
        check(FightHudLayout.reserve(240,40,20,true,false,false)==75, "armor, extra and absorption");
        for (int[] screen : new int[][]{{980,600},{632,341},{960,540},{640,360},{480,270},{320,240}})
            for (int style=0;style<3;style++) for (int rows=1;rows<=5;rows++) for (boolean header:new boolean[]{true,false})
                for (int zoom=50;zoom<=200;zoom+=5) for (int armor=0;armor<=1;armor++) {
                    int w = style==0 ? 495 : 276;
                    int h = FightHudLayout.height(style, rows, header);
                    int reserve = FightHudLayout.reserve(screen[1],20,0,armor==1,false,false);
                    float k = zoom/100f;
                    float fit = FightHudLayout.fit(w,h,screen[0],screen[1],reserve,k);
                    int width=Math.round(Math.round(w*fit)*k), height=Math.round(Math.round(h*fit)*k);
                    check(width<=screen[0] && height>0 && screen[1]-reserve-height>=screen[1]/2+13, "hud overlap");
                    count++;
                }
        return count;
    }

    public static void main(String[] args) {
        timeline();
        players();
        System.out.println("FightTrackerCheck PASS: controlled 29.9/30/5/90s, 5001 fade samples, modes, boundaries, "
                + "rapid restart, A/B/A, totems, unknown result, range/damage, " + geometry() + " layouts");
    }
}
