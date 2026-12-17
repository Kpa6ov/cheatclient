package com.he.cheatclient.statistics;

import com.he.cheatclient.gui.statistics.CenterData;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Independently specified TASK-22 evidence: actual ledger, validated server text and cold checksummed store. */
public final class DuelOutcomeCheck {
    private static final long T = Instant.parse("2026-06-12T12:00:00Z").toEpochMilli();
    private static final String ACCOUNT = "00000000-0000-0000-0000-000000000022";
    private static final String HOST = "fixture.invalid";
    private static int assertions, rows;
    private static void require(boolean value,String why){assertions++; if(!value)throw new AssertionError(why);}
    private static final class Run {
        final StatisticsLedger l; long seq;
        Run(){this(new StatisticsLedger(ACCOUNT, ZoneOffset.UTC));}
        Run(StatisticsLedger ledger){l=ledger;l.enter(HOST);}
        String start(long t){require(l.begin(t),"begin "+t);return l.currentFightId();}
        void hit(String p,boolean dealt,long t){String id=uuid(p);l.impact(l.generation(),++seq,t,id,p,dealt,false,false,2);}
        void r(String w,String losers,long t){server("Игра окончена!\n - Победители: "+w+"\n - Проигравшие: "+losers,t);}
        void death(String who,long t){server("[ᴅᴜᴇʟs] Игрок "+who+" умер.",t);}
        void server(String text,long t){var e=DuelServerMessage.parse(text);require(e!=null,"fixture format "+text);l.serverEvent(t,"Player",e);}
        void counts(String label,int wins,int losses,int unknown,int kills,int deaths,int streak){
            var s=l.snapshot("Player");var a=l.summary(false);var c=a.counts();
            String want=wins+"/"+losses+"/"+unknown+" "+kills+"/"+deaths+" "+streak;
            String got=c.wins()+"/"+c.losses()+"/"+c.unknown()+" "+c.kills()+"/"+c.deaths()+" "+a.streak();
            System.out.printf(Locale.ROOT,"CASE | %s | %s | %s%n",label,want,got);rows++;
            require(want.equals(got),label+" "+got+" should be "+want);
            require(c.fightCount()==wins+losses+unknown,"fight count "+label);
            require(c.equals(s.lifetime().get(""))&&c.equals(l.summary(true).counts()),"HUD vs Center "+label);
            var view=CenterData.select(s,0,"",Instant.ofEpochMilli(T+600000),ZoneOffset.UTC);
            require(view.totals().equals(c)&&view.fights().size()==c.fightCount(),"period/history "+label);
        }
        void row(String id,CenterData.Outcome result){
            var r=l.snapshot("Player").fights().stream().filter(f->f.id().equals(id)).toList();
            require(r.size()==1&&r.getFirst().outcome()==result,"same gallery/history ID changed "+id);
        }
    }
    private static String uuid(String name){return UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();}
    public static void main(String[] args)throws Exception{
        for(boolean deathFirst:new boolean[]{false,true})for(boolean late:new boolean[]{false,true}){
            Run r=new Run(); String id=r.start(T);r.hit("Rival",true,T+10);r.hit("Rival",false,T+11);
            if(late)r.l.suspend(T+15);
            for(int i=0;i<2;i++){
                if(deathFirst)r.death("Rival",T+20+i*3);
                r.r("Player","Rival",T+21+i*3);
                if(!deathFirst)r.death("Rival",T+22+i*3);
            }
            r.counts("ordered-win deathFirst="+deathFirst+" late="+late,1,0,0,1,0,1);r.row(id,CenterData.Outcome.WIN);
        }
        {Run r=new Run();r.start(T);r.hit("Rival",false,T+10);r.death("Rival",T+11);r.r("Player","Rival",T+12);r.counts("no confirmed outgoing hit",1,0,0,0,0,1);}
        {Run r=new Run();r.start(T);r.hit("Rival",true,T+10);r.r("Player","Rival",T+20);r.counts("forfeit win without death",1,0,0,0,0,1);}
        {Run r=new Run();r.start(T);r.hit("Rival",true,T+10);r.l.suspend(T+20);r.r("Rival","Player",T+100);r.counts("forfeit loss after transition",0,1,0,0,0,0);}
        for(boolean vanillaFirst:new boolean[]{false,true}){
            Run r=new Run();String id=r.start(T);r.hit("Rival",false,T+10);
            if(vanillaFirst)r.l.death(r.l.generation(),++r.seq,T+15,uuid("Rival"));
            r.death("PLAYER",T+17);r.r("rival","Player",T+19);
            if(!vanillaFirst)r.l.death(r.l.generation(),++r.seq,T+21,uuid("Rival"));
            r.counts("self death vanillaFirst="+vanillaFirst,0,1,0,0,1,0);r.row(id,CenterData.Outcome.LOSS);
            r=new Run();id=r.start(T);r.hit("Rival",true,T+10);
            if(vanillaFirst)r.l.killed(r.l.generation(),++r.seq,T+15,uuid("Rival"));
            r.r("Player","Rival",T+17);r.death("Rival",T+19);
            if(!vanillaFirst)r.l.killed(r.l.generation(),++r.seq,T+21,uuid("Rival"));
            r.counts("opponent death vanillaFirst="+vanillaFirst,1,0,0,1,0,1);r.row(id,CenterData.Outcome.WIN);
        }
        {Run r=new Run();String id=r.start(T);r.hit("Rival",true,T+10);r.hit("Opp2",false,T+11);r.death("Rival",T+12);r.r("Player, Ally","Rival, Opp2",T+15);r.counts("team win, no individual attribution",1,0,0,0,0,1);r.row(id,CenterData.Outcome.WIN);}
        {Run r=new Run();r.start(T);r.hit("RivalLong",true,T+10);r.death("Rival",T+12);r.r("Player","Rival",T+13);r.r("PlayerLong","RivalLong",T+14);r.r("RivalLong","Other",T+16);r.l.suspend(T+20);r.counts("prefix and another duel",0,0,1,0,0,0);}
        {Run r=new Run();r.start(T);r.hit("Rival",true,T+10);r.l.suspend(T+20);r.r("Player","Rival",T+60000);r.death("Rival",T+61000);r.counts("late beyond retention",0,0,1,0,0,0);}
        {Run r=new Run();String old=r.start(T);r.hit("Rival",true,T+10);r.l.suspend(T+20);String fresh=r.start(T+100);r.hit("Rival",true,T+110);r.r("Player","Rival",T+120);r.death("Rival",T+130);r.l.stop(T+200,"end");r.counts("ambiguous immediate rematch",0,0,2,0,0,0);r.row(old,CenterData.Outcome.UNKNOWN);r.row(fresh,CenterData.Outcome.UNKNOWN);}
        {Run r=new Run();String old=r.start(T);r.hit("Rival",true,T+10);r.l.suspend(T+20);String fresh=r.start(T+100);r.hit("West",true,T+110);r.r("Player","Rival",T+120);r.death("Rival",T+130);
            require(r.l.recording()&&fresh.equals(r.l.currentFightId()),"previous outcome closed a different live match");r.l.stop(T+200,"end");r.row(fresh,CenterData.Outcome.UNKNOWN);
            // Dropping ambiguous/retired evidence is allowed; applying it to the new fight is never allowed.
            require(r.l.snapshot("Player").fights().stream().anyMatch(f->f.id().equals(old)),"old row disappeared");
        }
        for(String newHost:new String[]{HOST,"new.invalid"}){
            Run r=new Run();r.start(T);r.hit("Rival",true,T+10);r.l.suspend(T+15);r.l.enter(newHost);r.r("Player","Rival",T+20);r.death("Rival",T+21);
            var c=r.l.summary(false).counts();require(c.unknown()==1&&c.wins()==0&&c.kills()==0,"independent connection leaked");
        }
        {Run r=new Run();r.start(T);r.hit("Rival",true,T+2);r.death("Rival",T+3);r.l.stop(T+30000,"manual-or-timeout");r.counts("timeout plus opponent death without outcome",0,0,1,0,0,0);}
        for(boolean newHit: new boolean[]{false,true}){
            Run r=new Run();r.start(T);r.hit("Rival",true,T+10);r.l.totem(r.l.generation(),++r.seq,T+12,uuid("Rival"));
            if(newHit)r.hit("Rival",true,T+13);
            r.death("Rival",T+14);r.r("Player","Rival",T+15);
            r.counts("totem invalidates pre-survival hit newHit="+newHit,1,0,0,newHit?1:0,0,1);
        }
        for(boolean directKill: new boolean[]{false,true}){
            Run r=new Run();String id=r.start(T);r.hit("Rival",true,T+10);r.death("Rival",T+15);r.r("Player","Rival",T+16);
            r.r("Rival","Player",T+17);if(directKill)r.l.killed(r.l.generation(),++r.seq,T+18,uuid("Rival"));
            r.counts("contradictory results then proven kill="+directKill,0,0,1,directKill?1:0,0,0);
            r.row(id,CenterData.Outcome.UNKNOWN);
        }
        {Run r=new Run();r.start(T);r.hit("Rival",true,T+1);r.r("Player","Rival",T+2);
            long t=T+20000;String id=r.start(t);r.hit("West",true,t+1);r.r("Player","West",t+2);
            r.r("West","Player",t+3);r.counts("contradiction restores previous streak",1,0,1,0,0,1);
            require(r.l.summary(false).counts().bestStreak()==1,"phantom best streak");r.row(id,CenterData.Outcome.UNKNOWN);
        }
        {Run r=new Run();r.l.life(1);String id=r.start(T);r.hit("Rival",false,T+1);r.death("Player",T+2);
            r.l.suspend(T+3);r.l.life(2);r.l.death(r.l.generation(),++r.seq,T+4,null);
            r.counts("respawn: prior custom death is not the next physical death",0,0,1,0,2,0);
            r.row(id,CenterData.Outcome.UNKNOWN);
            require(r.l.snapshot("Player").fights().getFirst().metrics().deaths()==1,"second life attached to old row");
        }
        batch();
        System.out.printf("DuelOutcomeCheck PASS assertions=%d expected/actual rows=%d; no user files or historical logs accessed%n",assertions,rows);
    }
    private static void batch()throws Exception{
        Run r=new Run();ArrayList<String> ids=new ArrayList<>();
        for(int i=0;i<9;i++){
            long t=T+20000L*i;ids.add(r.start(t));for(int j=0;j<(i==8?10:12);j++)r.hit("Rival",true,t+10+j);
            for(int j=0;j<(i==8?8:11);j++)r.hit("Rival",false,t+100+j);
            if(i%2==1)r.l.suspend(t+250);
            if(i<7)r.death("Rival",t+300);if(i<8)r.r("Player","Rival",t+400);
            if(r.l.recording())r.l.suspend(t+500);
        }
        r.counts("fictional known mapping: 9 fights 106/96 hits, 8 results, 7 death messages",8,0,1,7,0,8);
        var c=r.l.summary(false).counts();require(c.hits()==106&&c.receivedHits()==96&&c.bestStreak()==8,"input preservation");
        Path dir=Files.createTempDirectory("duel-outcome-check-");
        try {
            var disk=new StatisticsStore(dir,ACCOUNT);disk.load();disk.save(r.l.book());var loaded=new StatisticsStore(dir,ACCOUNT).load();
            Run cold=new Run(new StatisticsLedger(ACCOUNT,ZoneOffset.UTC,loaded));
            cold.r("Player","Rival",T+160600);cold.death("Rival",T+160700);
            cold.counts("cold checksummed store, repeated packets",8,0,1,7,0,8);
            for(int i=0;i<9;i++)cold.row(ids.get(i),i<8?CenterData.Outcome.WIN:CenterData.Outcome.UNKNOWN);
            require(c.equals(cold.l.summary(false).counts()),"all saved counters differ");
            boolean rejected=false;try{new StatisticsLedger(uuid("other"),ZoneOffset.UTC,loaded);}catch(IllegalArgumentException ex){rejected=true;}require(rejected,"cross account");
        } finally {
            // Path is newly created by this invocation, only delete the known test files.
            for(String suffix:new String[]{".stats",".lck",".bak"})Files.deleteIfExists(dir.resolve(ACCOUNT+suffix));
            Files.deleteIfExists(dir);
        }
    }
}