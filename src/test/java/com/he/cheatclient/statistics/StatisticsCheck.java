package com.he.cheatclient.statistics;

import com.he.cheatclient.gui.statistics.CenterData;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;

/** Isolated, deterministic checks. No Fabric initialization, network, player or real config. */
public final class StatisticsCheck {
    private static final String A=new UUID(0,1).toString(), B=new UUID(0,2).toString();
    private static final String X=new UUID(0,3).toString(), Y=new UUID(0,4).toString();
    private static final String ONE="original.test:12123", TWO="сервер.test:25565";
    private static final ZoneId ZONE=ZoneId.of("Europe/Moscow");
    private static final long NOW=Instant.parse("2026-12-17T10:00:00Z").toEpochMilli();
    private static int checks;
    private static void must(boolean condition,String name) {
        checks++;
        if(!condition)throw new AssertionError(name);
    }
    private interface Operation { void run() throws IOException; }
    private static void refused(Operation op,String message) throws IOException {
        boolean failed=false;
        try { op.run(); } catch(IOException expected) { failed=true; }
        must(failed,message);
    }
    private static StatisticsLedger fresh() {
        var ledger=new StatisticsLedger(A,ZONE);
        ledger.enter(ONE);
        return ledger;
    }
    private static void attempts() {
        var pending=new Statistics.Attempts();
        UUID x=UUID.fromString(X),y=UUID.fromString(Y);
        pending.add(x,true,true,NOW);
        must(pending.consume(y,NOW+10)==null,"no wrong target");
        must(pending.consume(x,NOW+1250).clickBeforeFight(),"valid opening click");
        must(pending.consume(x,NOW+1250)==null,"consume once");
        pending.add(x,true,false,NOW);
        must(pending.consume(x,NOW+1251)==null,"expired manual");
        pending.add(x,true,false,NOW);
        must(pending.consume(x,NOW-1)==null,"clock rollback");
        for(boolean first:new boolean[]{false,true})for(boolean second:new boolean[]{false,true}) {
            pending.add(x,first,false,NOW);
            pending.add(x,second,false,NOW+10);
            must((pending.consume(x,NOW+20)!=null)==(first && second),"ambiguous auto/manual");
        }
        pending.add(x,true,false,NOW);
        pending.expire(NOW+1251);
        must(pending.consume(x,NOW+12)==null,"retired proof");
        pending.add(x,true,false,NOW);
        pending.clear();
        must(pending.consume(x,NOW+20)==null,"invalidated proof");
        System.out.println("PASS manual proof: time, UUID, ambiguity, consume-once, context");
    }
    private static void clicksAndEstimates() {
        var b=fresh();
        long s=b.generation();
        must(b.summary(true).counts().equals(StatisticsLedger.EMPTY),"empty server");
        must(b.summary(false).counts().manualHits()==0 && b.summary(false).counts().manualMisses()==0,
                "empty denominator");
        for(int mask=0;mask<4;mask++) {
            boolean nm=(mask&1)!=0,fc=(mask&2)!=0;
            b.click(s,1+mask,NOW,nm,fc);
            b.click(s,1+mask,NOW,nm,fc);
        }
        b.miss(s,5,NOW);
        b.miss(s,5,NOW);
        var c=b.summary(true).counts();
        must(c.manualClicks()==4 && c.noMiss()==2 && c.fullCharge()==2 && c.both()==1,"veto intersection");
        must(c.noMiss()+c.fullCharge()-c.both()==3,"unique veto");
        must(c.manualMisses()==1 && c.manualHits()==0 && c.hits()==0,"no implicit miss or hit");
        b.click(s,6,NOW+5,false,false);
        must(b.begin(NOW+10) && !b.begin(NOW+10),"start once");
        var opening=b.impact(s,7,NOW+10,X,"Тест",true,true,true,2.25);
        must(b.impact(s,7,NOW+10,X,"Тест",true,true,true,2.25)==null,"one damage proof");
        var opened=b.live(NOW+10).metrics();
        must(opened.manualClicks()==1 && opened.manualHits()==1,"opening click in fight");
        must(b.summary(false).counts().manualClicks()==5,"opening not duplicated globally");
        opening.estimate(Double.NaN);
        opening.estimate(-1);
        opening.estimate(3.75);
        opening.estimate(42);
        b.impact(s,8,NOW+20,Y,"Other",true,false,false,Double.NaN);
        var incoming=b.impact(s,9,NOW+30,X,"Тест",false,false,false,2);
        incoming.estimate(1.5);
        b.impact(s,10,NOW+40,Y,"Other",false,false,false,Double.NaN).estimate(2.5);
        b.impact(s,11,NOW+50,X,"Тест",true,false,false,1.25);
        b.totem(s,12,NOW+60,null);
        b.totem(s,12,NOW+60,null);
        b.totem(s,13,NOW+60,"unrelated");
        b.totem(s,14,NOW+60,X);
        var fight=b.live(NOW+70);
        must(fight.events().stream().filter(e->"totem".equals(e.side())).count()==2,"distinct gold totem markers");
        must(fight.self().hits()==3 && fight.self().maxCombo()==2 && fight.self().totems()==1,"hits/combo/totem");
        must(fight.self().rangeCount()==2 && fight.self().rangeSum()==3.5 && fight.self().estimatedRange(),"partial range");
        must(fight.self().damage()==3.75 && fight.self().estimatedDamage(),"single accepted estimate");
        must(fight.opponents().size()==2 && fight.opponents().getFirst().id().equals(X),"recency");
        must(fight.opponents().getFirst().side().damage()==1.5 && fight.opponents().getFirst().side().totems()==1,"peer X");
        must(fight.opponents().getLast().side().damage()==2.5 && fight.opponents().getLast().side().rangeCount()==0,"peer Y");
        must(b.selfAgainst(X).hits()==2 && b.selfAgainst(X).maxCombo()==1 && b.selfAgainst(X).damage()==3.75,"own vs X");
        must(b.selfAgainst(Y).hits()==1 && Double.isNaN(b.selfAgainst(Y).damage()) && b.selfAgainst(Y).totems()==1,"own vs Y");
        must(b.selfAgainst("unknown")==null,"unknown peer");
        c=b.summary(false).counts();
        must(c.manualHits()==1 && c.manualHits()+c.manualMisses()==2 && c.hits()==3,"strict manual denominator");
        must(c.receivedHits()==2 && c.receivedDamage()==4 && c.receivedDamageSamples()==2,"incoming");
        must(c.damageSamples()==1 && c.enemyTotems()==1,"partial damage and enemy totem");
        must(b.killed(s,15,NOW+80,X)==null && b.recording(),"one group kill not a win");
        var ended=b.stop(NOW+100,"timeout");
        must(ended.fight().outcome()==Outcome.UNKNOWN && ended.source().equals("timeout"),"unknown timeout");
        must(b.selfAgainst(X).hits()==2,"scope for ended callback");
        b.forgetComparison();
        must(b.selfAgainst(X)==null && b.stop(NOW+101,"again")==null,"clear completion callback");
        must(b.summary(false).counts().kills()==1 && b.summary(false).counts().wins()==0,"kill distinct from win");
        must(b.summary(false).counts().fightMillis()==90 && b.summary(false).counts().fightCount()==1,"one result");
        System.out.println("PASS click masks=4 uniqueVeto=3 opening=1/1 global=5; hits=3 manual=1/2 peers=2 received=4.0");
    }
    private static void duel(StatisticsLedger b,long time,long index) {
        long s=b.generation();
        must(b.begin(time),"duel start");
        b.impact(s,index,time,X,"Rival",true,false,false,Double.NaN);
        var row=b.killed(s,index+1,time+250,X);
        must(row!=null && row.fight().outcome()==Outcome.WIN && row.source().equals("confirmed-duel-kill"),"duel result");
        must(b.killed(s,index+1,time+250,X)==null,"no duplicate result");
        b.forgetComparison();
    }

    private static void delayedKill() {
        var b=fresh();
        long s=b.generation();
        b.begin(NOW);
        b.impact(s,1,NOW,X,"Rival",true,false,false,2);
        b.stop(NOW+400,"manual");
        b.begin(NOW+500);
        b.impact(s,2,NOW+500,X,"Rival",false,false,false,2);
        must(b.killed(s,3,NOW+550,X)==null && b.recording(),"late kill cannot end next fight");
        must(b.summary(false).counts().kills()==1 && b.summary(false).counts().wins()==0,"late kill retained globally");
        must(b.live(NOW+600).metrics().kills()==0,"no displaced per-fight kill");
        System.out.println("PASS delayed previous kill: next fight still open, total kills=1 wins=0");
    }
    private static void outcomesAndScope() {
        var b=fresh();
        long s=b.generation();
        duel(b,NOW,1);
        b.begin(NOW+500);
        b.stop(NOW+600,"manual");
        duel(b,NOW+700,3);
        must(b.summary(false).streak()==2,"unknown does not change streak");
        b.begin(NOW+1000);
        b.impact(s,5,NOW+1000,Y,"Enemy",false,false,false,1);
        var loss=b.death(s,6,NOW+1100,Y);
        must(loss.fight().outcome()==Outcome.LOSS && b.summary(true).streak()==0,"confirmed loss resets");
        b.death(s,6,NOW+1100,Y);
        b.begin(NOW+1200);
        var death=b.death(s,7,NOW+1350,null);
        var c=b.summary(true).counts();
        must(death.fight().outcome()==Outcome.UNKNOWN && c.losses()==1 && c.deaths()==2,"death distinct from loss");
        must(c.bestStreak()==2 && c.fightCount()==5 && c.fightMillis()==850,"totals");
        b.play(1500);
        var snap=b.snapshot("Account");
        b.play(500);
        must(b.snapshot("Account")==snap && b.summary(false).playMillis()==2000,"chart cache, play time");
        boolean locked=false;
        try { snap.fights().clear(); }catch(UnsupportedOperationException expected){locked=true;}
        must(locked,"immutable history view");
        b.begin(NOW+1400);
        var late=b.impact(s,8,NOW+1400,X,"Rival",true,false,false,2);
        b.stop(NOW+1500,"context-change");
        b.enter(TWO);
        b.click(s,900,NOW,false,false);
        b.miss(s,901,NOW);
        b.death(s,902,NOW,X);
        late.estimate(30);
        must(b.summary(true).counts().equals(StatisticsLedger.EMPTY),"scope mismatch ignored");
        b.play(500);
        b.click(b.generation(),1,NOW,true,true);
        b.enter(null);
        b.play(5000);
        b.click(b.generation(),2,NOW,true,true);
        must(!b.begin(NOW) && b.summary(false).playMillis()==2500,"menu ignore");
        var snapshot=b.snapshot("Account");
        must(snapshot.servers().size()==2 && !snapshot.servers().contains(""),"origin keys");
        must(snapshot.lifetime().get(TWO).both()==1 && snapshot.lifetime().get(ONE).both()==0,"server separation");
        must(snapshot.lifetime().get("").damageSamples()==0 && snapshot.lifetime().get("").deaths()==2,"ignore late events");
        must(snapshot.fights().size()==6 && snap.fights().size()==5,"immutable old frame");
        must(new StatisticsLedger(B,ZONE).summary(false).counts().equals(StatisticsLedger.EMPTY),"empty other UUID");
        boolean rejected=false;
        try {new StatisticsLedger(B,ZONE,b.book());}catch(IllegalArgumentException expected){rejected=true;}
        must(rejected,"foreign UUID");
        System.out.println("PASS W-unknown-W-L-unknown: streak=0 best=2 deaths=2 losses=1; two UUIDs, two origins, stale/late events");
    }
    private static void timeAndRetention() {
        var b=fresh();
        long midnight=Instant.parse("2026-12-17T20:59:59.900Z").toEpochMilli();
        duel(b,midnight,1);
        var view=CenterData.select(b.snapshot("Account"),7,ONE,Instant.ofEpochMilli(midnight+800),ZONE);
        must(view.days().size()==2 && view.days().getFirst().date().equals(LocalDate.of(2026,12,17)),"local calendar");
        must(view.days().getFirst().counts().wins()==1 && view.days().getLast().counts().kills()==1,"result on start day");
        b.keepHistory(false);
        duel(b,NOW,3);
        var partial=CenterData.select(b.snapshot("Account"),7,"",Instant.ofEpochMilli(midnight+800),ZONE);
        must(partial.partial() && partial.fights().size()==1 && partial.totals().wins()==2,"disabled history, totals kept");
        b.keepHistory(true);
        for(int i=0;i<StatisticsLedger.MAX_FIGHTS+30;i++) {
            b.begin(NOW+1000L*i);
            b.stop(NOW+1000L*i+25,"timeout");
        }
        var snap=b.snapshot("Account");
        must(snap.fights().size()==StatisticsLedger.MAX_FIGHTS && snap.retainedFrom()!=null,"bounded history");
        must(snap.lifetime().get("").fightCount()==StatisticsLedger.MAX_FIGHTS+32,"unpruned totals");
        b.begin(NOW);
        for(int i=0;i<200;i++)b.impact(b.generation(),i+10,NOW+i,"peer"+i,"Peer",true,false,false,Double.NaN);
        must(b.live(NOW+201).opponents().size()==StatisticsLedger.MAX_OPPONENTS &&
                b.live(NOW+201).events().size()==StatisticsLedger.MAX_EVENTS,"bounded fight detail");
        b.stop(NOW+202,"manual");
        var many=fresh();
        for(int i=0;i<StatisticsLedger.MAX_DAYS+10;i++)many.click(many.generation(),i+1,NOW-i*86400000L,false,false);
        must(many.book().days().size()==StatisticsLedger.MAX_DAYS,"bounded daily buckets");
        must(many.snapshot("A").lifetime().get("").manualClicks()==StatisticsLedger.MAX_DAYS+10,"unpruned clicks");
        System.out.println("PASS midnight, history off, retention 2048 fights / 8192 days / 64 peers / 96 events; lifetime retained");
    }
    private static void persistence(Path dir) throws IOException {
        var b=fresh();
        b.play(1250);
        duel(b,NOW,1);
        var first=b.book();
        var store=new StatisticsStore(dir,A);
        must(store.load()==null && !Files.exists(dir),"no startup writes");
        store.save(first);
        Path file=dir.resolve(A+".stats"),backup=dir.resolve(A+".bak");
        must(Files.exists(backup) && Arrays.equals(Files.readAllBytes(file),Files.readAllBytes(backup)),"first backup");
        var reloaded=new StatisticsStore(dir,A);
        var data=reloaded.load();
        must(data.equals(first),"roundtrip");
        var second=new StatisticsLedger(A,ZONE,data);
        second.enter(ONE);
        duel(second,NOW+1000,1);
        second.play(250);
        for(int p:new int[]{0,7,30}) {
            var v=CenterData.select(second.snapshot("Account"),p,ONE,Instant.ofEpochMilli(NOW+2000),ZONE);
            must(v.totals().bestStreak()==2 && v.totals().wins()==2 && v.fights().size()==2,"restart streak "+p);
        }
        must(second.summary(true).playMillis()==1500,"playtime restart");
        reloaded.save(second.book());
        refused(()->store.save(first),"stale writer");
        refused(()->reloaded.save(new StatisticsLedger(B,ZONE).book()),"foreign book");
        var other=new StatisticsStore(dir,B);
        must(other.load()==null,"separate account");
        var foreign=new StatisticsLedger(B,ZONE);
        foreign.enter(TWO);
        foreign.click(foreign.generation(),1,NOW,true,true);
        other.save(foreign.book());
        byte[] correct=Files.readAllBytes(file);
        byte[] foreignBytes=Files.readAllBytes(dir.resolve(B+".stats"));
        Files.write(file,foreignBytes);
        refused(()->new StatisticsStore(dir,A).load(),"do not overwrite foreign data despite backup");
        byte[] future=correct.clone();
        future[7]=(byte)(StatisticsLedger.SCHEMA+1);
        Files.write(file,future);
        refused(()->new StatisticsStore(dir,A).load(),"reject newer format");
        byte[] broken=correct.clone();
        broken[broken.length-1]^=1;
        Files.write(file,broken);
        var recovery=new StatisticsStore(dir,A);
        must(recovery.load().equals(first),"SHA backup recovery");
        recovery.save(second.book());
        must(new StatisticsStore(dir,A).load().equals(second.book()),"recovery next save");
        Files.write(file,new byte[]{1,2});
        must(new StatisticsStore(dir,A).load().equals(first),"truncated backup recovery");
        Files.write(backup,new byte[]{3});
        var failed=new StatisticsStore(dir,A);
        refused(failed::load,"both corrupt");
        refused(()->failed.save(first),"no write after failed load");
        must(Files.size(file)==2 && Files.size(backup)==1,"preserve unrecoverable files");
        must(new StatisticsStore(dir,B).load().equals(foreign.book()),"second account untouched");
        try(var list=Files.list(dir)) {
            must(list.noneMatch(f->f.toString().endsWith(".part")),"temporary files cleaned");
        }
        System.out.println("PASS restart streak all/7/30=2/2/2; account/version barriers, atomic backup, SHA/truncation, both corrupt");
    }
    private static void orderedIO(Path dir) throws IOException {
        var jobs=new ArrayDeque<Runnable>();
        var errors=new ArrayDeque<Exception>();
        var initial=new StatisticsFiles(dir,A,jobs::addLast,errors::addLast);
        must(!initial.loaded() && !Files.exists(dir),"nonblocking pending load");
        jobs.removeFirst().run();
        must(initial.loaded() && initial.take()==null,"available on completed read");
        var b=fresh();
        b.click(b.generation(),1,NOW,false,false);
        initial.offer(b.book());
        b.click(b.generation(),2,NOW,true,true);
        initial.offer(b.book());
        must(jobs.size()==1 && !initial.dirty(b.revision()),"coalesced write");
        Files.createDirectories(dir);
        try(var channel=FileChannel.open(dir.resolve(A+".lck"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
            var held=channel.lock()) {
            jobs.removeFirst().run();
            must(held.isValid() && errors.size()==1 && initial.dirty(b.revision()),"transient lock failure allows retry");
        }
        initial.offer(b.book());
        var background=new StatisticsFiles(dir,B,jobs::addLast,errors::addLast);
        var again=new StatisticsFiles(dir,A,jobs::addLast,errors::addLast);
        must(!again.loaded() && !background.loaded(),"pending account switches");
        while(!jobs.isEmpty())jobs.removeFirst().run();
        must(background.take()==null && again.take().equals(b.book()),"A-B-A ordered retry and re-read");
        b.play(10);
        again.offer(b.book());
        jobs.removeFirst().run();
        b.play(20);
        initial.offer(b.book());
        jobs.removeFirst().run();
        must(initial.conflict() && !initial.dirty(b.revision()) && errors.size()==2,"external conflict stops stale writer");
        must(new StatisticsStore(dir,A).load().totals().get("").playMillis()==10,"no lost external generation");
        System.out.println("PASS asynchronous load / A-B-A queue / coalescing / real lock / retry without mutation / external conflict");
    }

    public static void main(String[] args) throws Exception {
        Path temp=Files.createTempDirectory("statistics-08-").toAbsolutePath().normalize();
        try {
            attempts();
            clicksAndEstimates();
            delayedKill();
            outcomesAndScope();
            timeAndRetention();
            persistence(temp.resolve("статистика и резерв"));
            orderedIO(temp.resolve("queue"));
            System.out.println("StatisticsCheck PASS assertions="+checks);
        } finally {
            try(var paths=Files.walk(temp)) {
                for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);
            }
        }
    }
}
