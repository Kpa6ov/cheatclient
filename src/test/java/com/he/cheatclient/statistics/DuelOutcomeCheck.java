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
        pauseAndLobby();
        replayEdges();
        batch();
        System.out.printf("DuelOutcomeCheck PASS assertions=%d expected/actual rows=%d; no user files or historical logs accessed%n",assertions,rows);
    }
    /** Identical first two segments can arise from pause or silent rematch. Use only a
     * bound physical death to distinguish evidence for B, never its position in history. */
    private static void pauseAndLobby()throws Exception {
        final long aEnd=T+86457,bStart=T+87566,last=T+93517,bEnd=T+97038;
        for(boolean beforeHit:new boolean[]{false,true})for(boolean deathFirst:new boolean[]{false,true})
            for(boolean nativeDeath:new boolean[]{false,true}) {
                Run r=new Run(); String a=r.start(T);
                for(int i=0;i<21;i++)r.hit("Rival",true,T+56410L*i/20);
                r.l.totem(r.l.generation(),++r.seq,T+56411,null);
                require(r.l.stop(aEnd,"inactivity-timeout").source().equals("inactivity-timeout"),"timeout provenance");
                String b=r.start(bStart);require(!a.equals(b),"distinct gallery links");
                for(int i=0;i<6;i++)r.hit("Rival",true,bStart+700L*i);
                r.hit("Rival",false,last-2300);r.hit("Rival",false,last-1800);
                long e=last+(beforeHit?-100:100);
                if(!beforeHit)r.hit("Rival",true,last);
                if(deathFirst)r.death("Rival",e);
                r.r("Player","Rival",e+1);
                if(!deathFirst)r.death("Rival",e+2);
                require(r.l.recording(),"unbound server result cannot finish the current fight");
                if(beforeHit)r.hit("Rival",true,last);
                r.l.suspend(bEnd);
                require(r.l.retainsNative(b,uuid("Rival"),bEnd+1),"recent B proof belongs to B");
                require(!r.l.retainsNative(a,uuid("Rival"),bEnd+1),"no native proof for older row A");
                // By now A is >8s old. A repeated pair still cannot become unambiguous.
                r.r("Player","Rival",bEnd+1);r.death("Rival",bEnd+2);
                if(nativeDeath) {
                    r.l.killed(r.l.generation(),++r.seq,bEnd+3,uuid("Rival"),b);
                    r.l.killed(r.l.generation(),++r.seq,bEnd+4,uuid("Rival"),b);
                }
                r.counts("pause / lobby beforeHit="+beforeHit+" deathFirst="+deathFirst+" native="+nativeDeath,
                        nativeDeath?1:0,0,nativeDeath?1:2,nativeDeath?1:0,0,nativeDeath?1:0);
                r.row(a,CenterData.Outcome.UNKNOWN);r.row(b,nativeDeath?CenterData.Outcome.WIN:CenterData.Outcome.UNKNOWN);
                var fights=r.l.snapshot("Player").fights();var old=fights.get(1);var lastFight=fights.getFirst();
                require(old.metrics().hits()==21&&old.metrics().totems()==1&&old.durationMs()==86457,
                        "A details kept");
                require(lastFight.metrics().hits()==7&&lastFight.metrics().receivedHits()==2&&lastFight.durationMs()==9472,
                        "B details kept");
                require(r.l.summary(false).counts().hits()==28&&r.l.summary(false).counts().receivedHits()==2,
                        "never flatten or re-count hits");
                Path dir=Files.createTempDirectory("duel-pause-restart-");
                try {
                    var disk=new StatisticsStore(dir,ACCOUNT);disk.load();disk.save(r.l.book());
                    StatisticsLedger cold=new StatisticsLedger(ACCOUNT,ZoneOffset.UTC,new StatisticsStore(dir,ACCOUNT).load());
                    cold.enter(HOST);require(cold.book().history().equals(r.l.book().history()),"persist rows and both gallery IDs");
                    require(cold.summary(false).equals(r.l.summary(false)),"persist all/server/day counters");
                    require(!cold.retainsNative(b,uuid("Rival"),bEnd+3),"never restore ephemeral proof from disk");
                } finally {
                    for(String suffix:new String[]{".stats",".lck",".bak"})Files.deleteIfExists(dir.resolve(ACCOUNT+suffix));
                    Files.deleteIfExists(dir);
                }
            }
    }
    private static void replayEdges(){
        for(boolean archived:new boolean[]{false,true})for(String stop:new String[]{"manual-stop","inactivity-timeout"})
            for(boolean resultFirst:new boolean[]{true,false}) {
                Run r=new Run();String a=r.start(T);r.hit("Rival",true,T+10);
                require(r.l.stop(T+100,stop).source().equals(stop),"separate closing cause");
                String b=r.start(T+200);r.hit("Rival",true,T+7999);
                if(archived)r.l.suspend(T+8000);
                // The old A is eligible through 8100, but not at 8101. A complementary
                // message on the far side of the expiry is not a new match-ID signal.
                if(resultFirst)r.r("Rival","Player",T+8100);else r.death("Player",T+8100);
                if(resultFirst)r.death("Player",T+8101);else r.r("Rival","Player",T+8101);
                r.r("Rival","Player",T+8102);r.death("Player",T+8103);
                if(r.l.recording())r.l.suspend(T+8110);
                r.counts("split replay archived="+archived+" stop="+stop+" resultFirst="+resultFirst,0,0,2,0,0,0);
                r.row(a,CenterData.Outcome.UNKNOWN);r.row(b,CenterData.Outcome.UNKNOWN);
            }
        // Ambiguous own death does not poison an unrelated opponent's unique team result;
        // a team containing both competing opponents is still unbound after the old TTL.
        for(boolean late:new boolean[]{false,true})for(boolean overlap:new boolean[]{false,true}) {
            Run r=new Run(); String a=r.start(T);r.hit("North",true,T+1);r.l.suspend(T+100);
            String b=r.start(T+200);r.hit("South",true,T+201);
            if(late)r.l.suspend(T+8050);
            r.death("Player",T+8100);
            r.r("Player",overlap?"North, South":"South",T+8101);
            if(r.l.recording())r.l.suspend(T+8200);
            r.counts("roster ambiguity late="+late+" mixed="+overlap,overlap?0:1,0,overlap?2:1,0,0,overlap?0:1);
            r.row(a,CenterData.Outcome.UNKNOWN);r.row(b,overlap?CenterData.Outcome.UNKNOWN:CenterData.Outcome.WIN);
        }
        // Both candidate directions: a stale bound ID in a duplicate native announcement
        // must not decide the owner while both still have unconsumed fresh contact.
        for(boolean toOld:new boolean[]{true,false}) {
            Run r=new Run();String a=r.start(T);r.hit("Rival",true,T+1);r.l.suspend(T+2);
            String b=r.start(T+3);r.hit("Rival",true,T+4);
            r.l.killed(r.l.generation(),++r.seq,T+5,uuid("Rival"),toOld?a:b);
            require(r.l.recording(),"neither owner can claim the duplicate");
            // Older A's proof has just expired, newer B's would still be fresh.
            r.l.killed(r.l.generation(),++r.seq,T+4002,uuid("Rival"),b);
            require(r.l.recording(),"replayed ambiguous native death cannot gain B as its owner");
            r.l.suspend(T+4003);
            r.counts("native overlapping evidence toOld="+toOld,0,0,2,0,0,0);
        }
        for(boolean alreadyClosed:new boolean[]{false,true}) {
            Run r=new Run(); String id=r.start(T);r.hit("Rival",true,T+1);
            if(alreadyClosed)r.l.suspend(T+5);
            r.l.death(r.l.generation(),++r.seq,T+10,null);
            r.l.killed(r.l.generation(),++r.seq,T+11,uuid("Rival"),id);
            r.counts("possible trade / no result alreadyClosed="+alreadyClosed,0,0,1,1,1,0);
            r.r("Player","Rival",T+12);r.counts("separate authoritative decision after trade",1,0,0,1,1,1);
        }
        for(long gap:new long[]{3999,4000,4001}) {
            Run r=new Run();String id=r.start(T);r.hit("Rival",true,T+1);r.l.suspend(T+2);
            require(r.l.retainsNative(id,uuid("Rival"),T+1+gap)==(gap<=4000),"native lease inclusive boundary");
            r.l.invalidateAttribution(uuid("Rival"));require(!r.l.retainsNative(id,uuid("Rival"),T+1+gap),"totem/third party breaks proof");
        }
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