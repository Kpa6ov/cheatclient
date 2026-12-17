package com.he.cheatclient.gui.statistics;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.he.cheatclient.gui.statistics.CenterData.*;
import static com.he.cheatclient.gui.statistics.CenterShellLayout.*;
import static com.he.cheatclient.gui.statistics.CenterShellSelection.Change.*;

/** Geometry, local-day boundaries, account isolation and keyboard/scroll behaviour without a live client. */
public final class CenterShellCheck {
    private static long layouts, pairs, probes;

    private static void check(boolean ok, String id) {
        if (!ok) throw new AssertionError(id);
    }

    private static void geometry(int width, int height, int density, float zoom, boolean required) {
        int w = Math.ceilDiv(width, density), h = Math.ceilDiv(height, density);
        CenterShellLayout l = fit(w, h, density, zoom);
        if (required) check(l.scale() * density >= .7999f, "minimum readable scale " + l);
        if (l.scale() * density < .7999f) return;
        layouts++;
        Rect outer = new Rect(0, 0, l.w(), l.h());
        Rect panel = l.logical(outer);
        check(panel.x() >= 0 && panel.y() >= 0 && panel.right() <= w && panel.bottom() <= h, "panel " + l);
        check(l.body().w() == 1101 && l.bodyH() > 385, "visible content");
        ArrayList<Rect> controls = new ArrayList<>();
        for (int i=0; i<5; i++) controls.add(l.nav(i));
        for (int i=0; i<3; i++) controls.add(l.period(i));
        controls.add(l.profile());
        controls.add(l.closeButton());
        controls.add(l.export());
        controls.add(l.server());
        controls.add(l.body());
        for (int i=0; i<controls.size(); i++) {
            Rect r = l.logical(controls.get(i));
            check(panel.contains(r.x(),r.y()) && panel.contains(r.right()-.01,r.bottom()-.01), "outside " + r);
            check(r.contains(r.x(),r.y()) && r.contains(r.right()-.01,r.bottom()-.01), "inclusive left");
            check(!r.contains(r.right(),r.y()) && !r.contains(r.x(),r.bottom()), "exclusive right");
            for (int j=0; j<i; j++) {
                Rect other = l.logical(controls.get(j));
                check(other.right()<=r.x() || r.right()<=other.x()
                        || other.bottom()<=r.y() || r.bottom()<=other.y(), "overlap " + l + r + other);
                pairs++;
            }
        }
        check(l.menu().bottom() <= l.h() && l.menu().x() >= 0, "server list");
        for (int content : new int[]{l.bodyH()+1, 750, 1620, 32_000}) {
            if (content <= l.bodyH()) continue;
            int max = content - l.bodyH();
            check(l.drag(content,-200,0) == 0 && l.drag(content,l.h()+200,0) == max,"endpoints");
            for (int i=0; i<=60; i++) {
                int offset = max*i/60;
                Rect b = l.thumb(content,offset);
                int delta = Math.abs(l.drag(content,b.cy(),b.h()/2)-offset);
                check(delta <= 1 + Math.ceilDiv(max,l.bodyH()-b.h()), "non-invertible thumb");
                check(b.y() >= l.bodyY() && b.bottom() <= l.body().bottom(), "thumb overflow");
                probes++;
            }
        }
    }

    private static final class Feed implements Source {
        Snapshot data;
        @Override public Snapshot snapshot() { return data; }
    }

    private static void filters() {
        var zone = ZoneId.of("Europe/Moscow");
        var now = Clock.fixed(Instant.parse("2026-12-31T20:59:59Z"),zone);
        var later = Clock.offset(now, java.time.Duration.ofSeconds(1));
        var s = new CenterShellSelection();
        Feed feed = new Feed();
        var side = new Side(0, 0, 0, 0, 0, 0, false, false);
        var old = new Fight("1",Instant.parse("2024-12-31T20:00:00Z"),0,"old",Outcome.UNKNOWN,side,List.of(),List.of());
        var recent = new Fight("2",now.instant(),0,"new",Outcome.UNKNOWN,side,List.of(),List.of());
        feed.data = new Snapshot("A","Игрок",true,1,List.of("old","new","new",""),
                List.of(old,recent),List.of(),Map.of(),null);
        check(s.refresh(feed,now)==ACCOUNT && s.period()==7 && s.view().fights().equals(List.of(recent)),"initial");
        var first = s.view();
        for (int i=0;i<2000;i++) check(s.refresh(feed,now)==NONE && s.view()==first,"cached selection");
        check(s.servers().equals(List.of("","old","new")), "distinct");
        feed.data = new Snapshot("A","Игрок",true,15,feed.data.servers(),
                List.of(old,recent),List.of(),Map.of(),null);
        check(s.refresh(feed,now)==UPDATE && s.canDispatch(first), "playtime tick invalidated fresh actions");
        s.server("old");
        check(s.refresh(feed,now)==UPDATE && s.view().fights().isEmpty() && !s.canDispatch(first),"empty selection");
        s.period(0);
        check(s.refresh(feed,now)==UPDATE && s.view().fights().equals(List.of(old)) && s.dates().contains("2024"),"all");
        s.period(30);
        s.server("new");
        check(s.refresh(feed,later)==UPDATE && s.dates().contains("2026") && s.dates().contains("2027"),"different years");
        check(s.refresh(feed,now)==UPDATE && s.view().to().equals(LocalDate.of(2026,12,31)), "midnight");
        check(s.refresh(feed,now.withZone(ZoneId.of("Asia/Tokyo")))==UPDATE
                && s.view().to().equals(LocalDate.of(2027,1,1)), "zone");
        feed.data=new Snapshot("A","Игрок",true,2,List.of("old"),List.of(old),List.of(),Map.of(),LocalDate.of(2027,1,1));
        check(s.refresh(feed,now)==UPDATE && s.server().equals("new") && s.view().fights().isEmpty(),"server disappeared");
        check(s.dates().contains("неполная") && !s.dates().contains("2027"),"partial future");
        feed.data=new Snapshot("B","Игрок",true,2,List.of(),List.of(),List.of(),Map.of(),null);
        check(s.refresh(feed,now)==ACCOUNT && s.server().isEmpty() && s.view().fights().isEmpty(), "same name/changed UUID");
        feed.data=new Snapshot("B","Игрок",false,2,List.of("forbidden"),List.of(old),List.of(),Map.of(),null);
        check(s.refresh(feed,now)==ACCOUNT && s.servers().size()==1 && s.view().fights().isEmpty(),"unavailable");
    }

    private static void input() {
        var state = new CenterShellState();
        for (int n=0;n<3;n++) {
            check(state.press(), "new press");
            for (int i=0;i<64;i++) check(!state.press(),"repeat");
            if (n==2) state.closeOnRelease();
            check(state.release()==(n==2) && !state.release(),"single release");
        }
        state.height(1,1240);
        state.move(1,600,900);
        for (int i=0;i<24;i++) state.advance(1,600,40);
        check(state.top(1)==640 && state.top(0)==0, "separate scroll");
        check(state.advance(1,750,0)==490, "resize clamp");
        state.height(1,170);
        check(state.advance(1,750,0)==0, "shrink");
        state.reset();
        check(state.height(1)==0 && state.top(1)==0,"reset");
    }

    public static void main(String[] args) {
        for (int density=1; density<=4; density++) for(float zoom:new float[]{.8f,1f,1.3f}) {
            for (int[] wh : new int[][]{{980,600},{1264,681},{1480,930},{1920,1080}})
                geometry(wh[0],wh[1],density,zoom,true);
            for (int w=900; w<=1900; w+=47) for(int h=500;h<1290;h+=89) geometry(w,h,density,zoom,false);
        }
        for (int w=1100;w<=1160;w++)
            for (float zoom : new float[]{.8f,1f})
                geometry(w,600,1,zoom,true);
        geometry(1500,540,1,1f,true);
        CenterShellLayout exact = fit(1480,930,1,1f);
        check(exact.ox()==55 && exact.oy()==31 && exact.scale()==1
                && exact.logical(exact.body()).equals(new Rect(297,130,1101,750)),"1480 reference");
        filters();
        input();
        System.out.println("CenterShellCheck PASS layouts="+layouts+" disjointPairs="+pairs+" scrollbar="+probes
                +" cache=2000 midnight+zone+server+account+partial+Esc");
    }
}
