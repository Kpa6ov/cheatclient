package com.he.cheatclient.gui.statistics;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class CenterDataCheck {
    private static CenterData.Counts metrics(long kills,long hits,double reach,long samples) {
        return new CenterData.Counts(kills,0,1,1,0,1,hits,reach,samples,Double.NaN,0,0,4000,2,
                12,7,2,2,1,Double.NaN,0,0,0,2);
    }
    private static CenterData.Fight fight(String id,String when,String server) {
        return new CenterData.Fight(id,Instant.parse(when),1200,server,CenterData.Outcome.UNKNOWN,
                new CenterData.Side(4,Double.NaN,0,Double.NaN,-1,-1,false,false),List.of(),List.of());
    }
    private static void eq(Object a,Object b) {
        if(!a.equals(b)) throw new AssertionError(a+" != "+b);
    }
    public static void main(String[] args) {
        var zone=ZoneId.of("America/New_York");
        var now=Instant.parse("2026-03-08T19:00:00Z");
        var boundary=fight("at","2026-03-02T05:00:00Z","A:25565");
        var before=fight("before","2026-03-02T04:59:59Z","A:25565");
        var future=fight("future","2026-03-09T04:00:00Z","A:25565");
        var other=fight("other","2026-03-08T05:25:00Z","B");
        var recent=fight("recent","2026-03-08T05:24:00Z","A:25565");
        var old=fight("old","2025-01-01T10:00:00Z","A:25565");
        var input=new ArrayList<>(List.of(boundary,before,future,other,recent,old));
        var days=List.of(new CenterData.Day(LocalDate.parse("2026-03-04"),"A:25565",metrics(3,14,Double.NaN,0)),
                         new CenterData.Day(LocalDate.parse("2026-03-08"),"A:25565",metrics(1,4,11.5,4)),
                         new CenterData.Day(LocalDate.parse("2026-03-08"),"B",metrics(8,40,130,40)));
        var lifetime=metrics(49,240,600,230);
        var s=new CenterData.Snapshot("x","Роберт",true,4,List.of("A:25565","B"),input,days,
                Map.of("A:25565",lifetime),LocalDate.parse("2025-01-01"));
        input.clear();
        eq(s.fights().size(),6);
        var a=CenterData.select(s,7,"A:25565",now,zone);
        eq(a.fights(),List.of(recent,boundary));
        eq(a.from(),LocalDate.parse("2026-03-02"));
        eq(a.to(),LocalDate.parse("2026-03-08"));
        eq(a.totals().rangeCount(),4L);
        eq(a.totals().rangeSum(),11.5d);
        eq(a.totals().kills(),4L);
        eq(a.partial(),false);
        var all=CenterData.select(s,0,"A:25565",now,zone);
        eq(all.totals(),lifetime);
        eq(all.partial(),true);
        eq(all.fights(),List.of(recent,boundary,before,old));
        eq(all.from(),LocalDate.parse("2025-01-01"));
        var multi=CenterData.select(s,30,"",now,zone);
        eq(multi.fights(),List.of(other,recent,boundary,before));
        eq(multi.totals().rangeSum(),141.5d);
        eq(multi.totals().rangeCount(),44L);
        var unavailable=new CenterData.Snapshot("y","Другой",false,4,List.of("A:25565"),s.fights(),s.days(),s.lifetime(),null);
        var hidden=CenterData.select(unavailable,7,"",now,zone);
        eq(hidden.fights(),List.of()); eq(hidden.days(),List.of());
        if(hidden.totals()!=null)throw new AssertionError("unavailable counters");
        CenterData.bind(()->s);
        eq(CenterData.source().snapshot(),s);
        CenterData.bind(null);
        eq(CenterData.source().snapshot().available(),false);
        System.out.println("CenterDataCheck PASS: immutable scope, origin and dates across DST, full range, coverage, weighted measurements, no unavailable rows");
    }
}
