package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.gui.statistics.CenterData.Day;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.gui.statistics.CenterData.Snapshot;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static com.he.cheatclient.gui.statistics.CenterAnalyticsPlot.*;

/** No Minecraft instance, host clock, network or live account required. */
public final class CenterAnalyticsCheck {
    private static final ZoneId ZONE=ZoneId.of("Europe/Berlin");
    private static final LocalDate DATE=LocalDate.of(2025,4,2);
    private static final Instant NOW=DATE.atTime(22,0).atZone(ZONE).toInstant();
    private static int checked;
    private static final Side UNKNOWN=new Side(-1,Double.NaN,0,Double.NaN,-1,-1,false,false);

    public static void main(String[] args) {
        emptyAndPartial();
        manualAndRatios();
        calendarBoundary(LocalDate.of(2025,4,2),23);
        calendarBoundary(LocalDate.of(2025,10,29),25);
        multiServer();
        historyOnly();
        System.out.println("CenterAnalyticsCheck: PASS "+checked+" assertions, 5 chart modes, 2 DST changes, "
                +"long and partial history, discontinuous observations and distinct vetoes");
    }

    private static void emptyAndPartial() {
        var empty = select(new Snapshot("unit","test",true,1,List.of(),List.of(),List.of(),Map.of(),null),7,"");
        check(empty.buckets().size()==7 && empty.recent().isEmpty());
        check(empty.overall().counts()==null && empty.overall().cancelled()==-1);
        for(int i=0;i<8;i++) check(Double.isNaN(empty.overall().card(i)));
        Counts zeros = new Counts(0,0,0,0,0,-1,0,Double.NaN,0,Double.NaN,0,0,0,0,0,0,0,0,0,
                0,0,0,0,0);
        Snapshot oneDay = sample(List.of(),List.of(new Day(DATE,"a",zeros)));
        var zero = select(oneDay,7,"");
        check(Double.isNaN(zero.buckets().getFirst().summary().plot(0,false)));
        close(0,zero.buckets().getLast().summary().plot(0,false));
        check(zero.overall().issued()==0 && zero.overall().cancelled()==0);
        check(Double.isNaN(zero.overall().accuracy()) && Double.isNaN(zero.overall().range()));
        check(Double.isNaN(zero.overall().kd()) && Double.isNaN(zero.overall().winRate()));
        check(Double.isNaN(zero.overall().meanMillis()) && Double.isNaN(zero.overall().damage()));
        Counts unbounded = counts(3,2,2,0,1,3,7.5,3);
        var partial = new Snapshot("unit","test",true,2,List.of("a"),List.of(),oneDay.days(),
                Map.of("",unbounded),DATE);
        var lifetime = select(partial,0,"");
        check(lifetime.overall().counts().kills()==3 && lifetime.overall().bestStreak()==-1);
        close(0,lifetime.buckets().getFirst().summary().plot(0,false));
        check(lifetime.buckets().size()==1);
        var unavailable = new Snapshot("different","new",false,2,List.of("a"),List.of(),oneDay.days(),
                Map.of("",unbounded),DATE);
        check(select(unavailable,0,"").overall().counts()==null);
        check(select(oneDay,7,"b").overall().counts()==null);
    }

    private static void manualAndRatios() {
        Counts first=counts(7,2,3,1,1,400,9,3);
        Counts second=counts(8,3,2,0,0,23,1,1);
        Counts last=new Counts(2,2,0,1,0,-1,0,Double.NaN,0,Double.NaN,0,
                0,6000,1,90,9,0,0,0,0,0,0,0,81);
        var selected=select(sample(List.of(),List.of(new Day(DATE,"a",first),
                new Day(DATE,"b",second),new Day(DATE.minusDays(1),"b",last))),7,"");
        var a=selected.overall();
        close(17/7d,a.kd());
        close(500/7d,a.winRate());
        close(2.5,a.range());
        close(3900/128d,a.accuracy()); // manual 39/128, not 423 automatic+manual hits
        check(a.cancelled()==8 && a.issued()==128);
        check(a.counts().manualClicks()==136 && a.counts().hits()==423);
        close(6.875,a.meanMillis()/1000);
        close(26,a.damage()); close(18,a.received());
        close(3,selected.buckets().getLast().summary().kd());
        close(2.5,selected.buckets().getLast().summary().range());
        check(a.bestStreak()==-1);
        var invalid = new Counts(0,0,0,0,0,0,0,0,0,0,0,0,0,0,2,0,1,2,2,0,0,0,0,0);
        check(select(sample(List.of(),List.of(new Day(DATE,"a",invalid))),7,"").overall().cancelled()==-1);
    }

    private static void calendarBoundary(LocalDate end,int hours) {
        var begin=end.minusDays(6).atStartOfDay(ZONE).toInstant();
        var next=end.plusDays(1).atStartOfDay(ZONE).toInstant();
        check((next.toEpochMilli()-begin.toEpochMilli())/3600000==144+hours);
        var fights=List.of(fight("before",begin.minusNanos(1),"a",Outcome.WIN),
                fight("start",begin,"a",Outcome.LOSS),fight("tail",next.minusNanos(1),"a",Outcome.UNKNOWN),
                fight("tomorrow",next,"a",Outcome.WIN));
        var v=CenterData.select(sample(fights,List.of()),7,"",end.atStartOfDay(ZONE).toInstant(),ZONE);
        var output=CenterAnalyticsData.from(v);
        check(output.recent().size()==2 && "tail".equals(output.recent().getFirst().id()));
        check(output.overall().counts().losses()==1 && output.overall().counts().wins()==0);
        close(1,output.buckets().getFirst().summary().plot(1,true));
        close(0,output.buckets().getLast().summary().plot(1,true));
        close(0,output.overall().winRate());
    }

    private static void multiServer() {
        List<Fight> fights=new ArrayList<>();
        List<Day> days=new ArrayList<>();
        int count=1100;
        for(int i=0;i<count;i++) {
            LocalDate d=DATE.minusDays(i);
            String server=(i&1)==0?"a":"b";
            Outcome outcome=i%5==1?Outcome.UNKNOWN:i%5==2?Outcome.LOSS:Outcome.WIN;
            fights.add(fight("f"+i,d.atTime(11,10).atZone(ZONE).toInstant(),server,outcome));
            days.add(new Day(d,server,counts(i%3,i%4,outcome==Outcome.WIN?1:0,
                    outcome==Outcome.LOSS?1:0,outcome==Outcome.UNKNOWN?1:0,i+3,2*(i%13),i%13)));
        }
        Collections.reverse(fights);
        Snapshot source=sample(fights,days);
        for(int period:new int[]{7,30,0}) for(String server:List.of("","a","b")) {
            int length=period==0?count:period;
            int k=0,d=0,w=0,l=0,best=0,current=0,n=0;
            List<String> expected = new ArrayList<>();
            for (int i=0;i<length;i++) {
                if(!server.isEmpty() && server.equals("a")!=((i&1)==0)) continue;
                if(expected.size()<4) expected.add("f"+i);
                k+=i%3; d+=i%4; n++;
                if(i%5==1) continue;
                if(i%5==2) { l++; current=0; }
                else { w++; best=Math.max(best,++current); }
            }
            var data=select(source,period,server);
            var a=data.overall();
            close(k/(double)d,a.kd()); close(100d*w/(w+l),a.winRate()); close(2,a.range());
            check(a.counts().fightCount()==n && a.bestStreak()==best);
            check(data.recent().stream().map(Fight::id).toList().equals(expected));
            check(data.buckets().size()==(period==0?18:period));
            long chartK=0,chartD=0,chartN=0;
            LocalDate after=null;
            for(var b:data.buckets()) {
                check(!b.first().isAfter(b.last()) && (after==null || b.first().equals(after)));
                after=b.last().plusDays(1);
                Counts c=b.summary().counts();
                if (c!=null) {
                    chartK+=c.kills(); chartD+=c.deaths(); chartN+=c.fightCount();
                }
            }
            check(chartK==k&&chartD==d&&chartN==n&&DATE.plusDays(1).equals(after));
            if(period==7 && server.isEmpty()) graphs(data);
        }
    }

    private static void graphs(CenterAnalyticsData data) {
        var palette=new Colors(0xffb39aff,0xffff808e,0xff63dfb3,0xff73baff,0xffffcc71,
                0xff1a1b26,0xff353745,0xff686c82);
        for(int mode=0;mode<5;mode++) {
            CenterAnalyticsPlot p=new CenterAnalyticsPlot(data,mode,(mode&1)!=0,palette);
            check(p.available && p.maximum>0 && Double.isFinite(p.maximum));
            for(var b:data.buckets()) for(boolean secondary:new boolean[]{false,true})
                check(p.maximum>=b.summary().plot(mode,secondary));
            for(int w:new int[]{880,1101,1430}) {
                int h=Math.round(w*HEIGHT/(float) WIDTH);
                var art=p.raster(w,h);
                check(art.getWidth()==w && art.getHeight()==h);
                check(art.getRGB(0,0)==0);
                check(art.getRGB(w*WHEEL_X/WIDTH,h*WHEEL_Y/HEIGHT)==0);
                check(art.getRGB(w*(WHEEL_X+63)/WIDTH,h*WHEEL_Y/HEIGHT)!=0);
            }
        }
        for(int n=1;n<=30;n++) for(int i=0;i<n;i++) {
            int x=(int)Math.round(pointX(i,n));
            check(indexAt(x,n)==i);
            check(indexAt(Integer.MIN_VALUE,n)==0 && indexAt(Integer.MAX_VALUE,n)==n-1);
        }
    }

    private static void historyOnly() {
        var a=fight("a",NOW.minusSeconds(500),"a",Outcome.WIN);
        var b=fight("b",NOW.minusSeconds(400),"b",Outcome.UNKNOWN);
        var c=fight("c",NOW.minusSeconds(300),"b",Outcome.WIN);
        var timeline=select(sample(List.of(c,b,a),List.of()),7,"");
        check(timeline.overall().bestStreak()==2);
        check(timeline.overall().counts().unknown()==1);
        close(100,timeline.overall().winRate());
        check(Double.isNaN(timeline.overall().damage()) && Double.isNaN(timeline.overall().card(0)));
        check(Double.isNaN(timeline.overall().plot(3,true)));
        check(timeline.recent().size()==3);
        var only=select(sample(List.of(b),List.of()),0,"");
        check(only.buckets().size()==1 && only.overall().bestStreak()==0);
        check(Double.isNaN(only.overall().winRate()));
    }

    private static Snapshot sample(List<Fight> fights,List<Day> days) {
        return new Snapshot("unit","test",true,1,List.of("a","b"),fights,days,Map.of(),null);
    }
    private static Fight fight(String id, Instant t, String server, Outcome outcome) {
        return new Fight(id,t,1000,server,outcome,UNKNOWN,List.of(),List.of());
    }
    private static CenterAnalyticsData select(Snapshot s,int period,String server) {
        return CenterAnalyticsData.from(CenterData.select(s,period,server,NOW,ZONE));
    }
    private static Counts counts(long kills,long deaths,long wins,long losses,long other,long hits,double sum,long samples) {
        long n=wins+losses+other;
        return new Counts(kills,deaths,wins,losses,other,-1,hits,sum,samples,13,1,5,7000*n,n,23,15,2,3,1,9,1,10,3,4);
    }
    private static void close(double x,double y) {
        if(!(Math.abs(x-y)<1e-8)) throw new AssertionError(x+" != "+y);
        checked++;
    }
    private static void check(boolean yes) {
        if(!yes) throw new AssertionError("case "+checked);
        checked++;
    }
}
