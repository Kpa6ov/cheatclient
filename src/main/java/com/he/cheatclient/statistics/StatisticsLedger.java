package com.he.cheatclient.statistics;

import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.gui.statistics.CenterData.Day;
import com.he.cheatclient.gui.statistics.CenterData.Event;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.gui.statistics.CenterData.Snapshot;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Client-thread authority. Incoming actions have one monotonic id within a scope.
 * Aggregates are not recomputed from the bounded history. A late observation
 * from another account, handler, world or a previous life cannot update this book.
 */
final class StatisticsLedger {
    static final int MAX_FIGHTS = 2048, MAX_OPPONENTS = 64, MAX_EVENTS = 96;
    static final int MAX_DETAIL = 32768, MAX_DAYS = 8192;
    static final int SCHEMA = 1;
    static final Counts EMPTY = new Meter().freeze();

    record Totals(Counts counts, long streak, long playMillis, long comboBest) {}
    record Row(Fight fight, String source) {
        Row { Objects.requireNonNull(fight); Objects.requireNonNull(source); }
        int weight() { return 1 + fight.opponents().size() * 3 + fight.events().size(); }
    }
    record SavedDay(LocalDate date, String server, Counts counts, long streak) {}
    record Book(int schema, String account, long revision, Map<String,Totals> totals,
                List<SavedDay> days, List<Row> history, LocalDate boundary) {
        Book {
            Objects.requireNonNull(account);
            totals = Map.copyOf(totals);
            days = List.copyOf(days);
            history = List.copyOf(history);
        }
    }

    private record DateKey(LocalDate date, String server) {}
    private final String account;
    private final Map<String,Meter> servers = new LinkedHashMap<>();
    private final TreeMap<DateKey,Meter> daily = new TreeMap<>(Comparator.comparing(DateKey::date)
            .thenComparing(DateKey::server));
    private final ArrayDeque<Row> history = new ArrayDeque<>();
    private final Meter all;
    private ZoneId zone;
    private int weight;
    private long revision, presentation, published = -1;
    private LocalDate boundary;
    private Snapshot cached;
    private String server;
    private Session fight, lastEnded;
    private long lastSequence;
    private long generation;
    private boolean keepHistory = true;

    StatisticsLedger(String account, ZoneId zone) { this(account,zone,null); }

    StatisticsLedger(String account, ZoneId zone, Book saved) {
        this.account=Objects.requireNonNull(account);
        this.zone=Objects.requireNonNull(zone);
        if (saved != null) {
            if (saved.schema != SCHEMA || !account.equals(saved.account)) throw new IllegalArgumentException("profile");
            saved.totals.forEach((key, t) -> servers.put(key,new Meter(t)));
            for (SavedDay d:saved.days) {
                Meter day=new Meter(d.counts());
                day.streak=d.streak();
                daily.put(new DateKey(d.date(),d.server()),day);
            }
            for (Row r:saved.history) { history.addLast(r); weight+=r.weight(); }
            revision=saved.revision;
            presentation=revision;
            boundary=saved.boundary;
        }
        all=servers.computeIfAbsent("", k -> new Meter());
    }

    String account() { return account; }
    String server() { return server; }
    long revision() { return revision; }
    long generation() { return generation; }
    boolean recording() { return fight!=null; }
    String currentFightId() { return fight==null ? null : fight.id; }
    void keepHistory(boolean keep) { keepHistory=keep; }
    void zone(ZoneId now) { zone=now; }

    /** Caller ends any prior fight first, even if the new connection has the same address. */
    void enter(String original) {
        if (fight!=null) throw new IllegalStateException("fight still active");
        server=original;
        generation++;
        lastSequence=0;
        all.combo=0;
        if(original!=null && servers.containsKey(original)) servers.get(original).combo=0;
    }

    private boolean accept(long scope,long seq) {
        if (scope!=generation || server==null || server.isEmpty() || seq<=lastSequence) return false;
        lastSequence=seq;
        return true;
    }

    void play(long millis) {
        if(millis<=0 || server==null || server.isEmpty())return;
        Meter local=servers.computeIfAbsent(server,k->new Meter());
        all.playMillis+=millis;
        local.playMillis+=millis;
        revision++;
        // Time is HUD-only. Do not invalidate the expensive chart cache every tick.
        if (local.playMillis==millis) presentation++;
    }

    Totals summary(boolean current) {
        Meter meter=current?servers.get(server):all;
        return meter==null?new Totals(EMPTY,0,0,0):meter.totals();
    }

    boolean begin(long now) {
        if (fight!=null || server==null || server.isEmpty()) return false;
        lastEnded=null;
        fight=new Session(now,server);
        return true;
    }

    Fight live(long now) { return fight==null?null:fight.freeze(now,Outcome.UNKNOWN); }

    // Exposed only for the current fight and during the completion callback.
    Side selfAgainst(String id) {
        Session owner=fight!=null?fight:lastEnded;
        Peer peer=owner==null?null:owner.peers.get(id);
        if(peer==null)return null;
        return peer.mine.side(owner.mine.totems);
    }
    void forgetComparison() { lastEnded=null; }

    private void update(long now,Consumer<Meter> apply) {
        apply.accept(all);
        apply.accept(servers.computeIfAbsent(server,k->new Meter()));
        LocalDate date=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        DateKey key=new DateKey(date,server);
        Meter day=daily.computeIfAbsent(key,k->new Meter());
        day.cachedDay=null;
        apply.accept(day);
        if (daily.size()>MAX_DAYS) {
            DateKey oldest=daily.pollFirstEntry().getKey();
            truncate(oldest.date());
        }
        revision++;
        presentation++;
    }

    private void event(long now,Consumer<Meter> apply) {
        update(now,apply);
        if(fight!=null) apply.accept(fight.mine);
    }

    void click(long scope,long seq,long now,boolean noMiss,boolean fullCharge) {
        if(!accept(scope,seq))return;
        event(now,m->{
            m.clicks++;
            if(noMiss)m.noMiss++;
            if(fullCharge)m.charge++;
            if(noMiss && fullCharge)m.both++;
        });
    }

    /** Only an actual vanilla MISS; no inference from a cancelled click or absent damage. */
    void miss(long scope,long seq,long now) {
        if(!accept(scope,seq))return;
        event(now,m->{ m.misses++; m.combo=0; });
        if(fight!=null)for(Peer peer:fight.peers.values())peer.mine.combo=0;
    }

    /** One proof may accept a single subsequent, attributable health delta. */
    final class Sample {
        private final long scope, time;
        private final Session owner;
        private final boolean dealt;
        private final Peer peer;
        private boolean used;

        private Sample(long scope,long time,boolean dealt,Peer peer) {
            this.scope=scope;this.time=time;this.owner=fight;this.dealt=dealt;this.peer=peer;
        }
        void estimate(double delta) {
            if(used || scope!=generation || owner!=fight || !Double.isFinite(delta) || delta<=0 || delta>4096)return;
            used=true;
            event(time,m->{
                if(dealt) { m.damage+=delta; m.damageSamples++; }
                else { m.receivedDamage+=delta; m.receivedDamageSamples++; }
            });
            if(peer!=null) {
                Meter side=dealt?peer.mine:peer.meter;
                side.damage+=delta;
                side.damageSamples++;
            }
        }
    }

    Sample impact(long scope,long seq,long now,String id,String name,boolean dealt,
                  boolean manual,boolean clickBeforeFight,double range) {
        if(!accept(scope,seq) || id==null || id.isBlank())return null;
        Peer peer=fight==null?null:fight.touch(id,name);
        event(now,m->{
            if(dealt) {
                m.hit(range);
                if(manual) m.manualHits++;
            } else {
                m.incoming++;
                m.combo=0;
            }
        });
        if(fight!=null) {
            if(dealt) {
                // A manual hit can be the very signal that starts recording. The click
                // already belongs to lifetime/day; include it in this fight exactly once.
                if(manual && clickBeforeFight)fight.mine.clicks++;
                if(peer!=null)peer.mine.hit(range);
                for(Peer other:fight.peers.values())other.meter.combo=0;
            } else {
                if(peer!=null)peer.meter.hit(range);
                for(Peer other:fight.peers.values())other.mine.combo=0;
            }
            fight.record(now,(dealt?"Удар по ":"Удар от ")+name,dealt?"self":"opponent");
        }
        return new Sample(scope,now,dealt,peer);
    }

    void totem(long scope,long seq,long now,String opponent) {
        if(!accept(scope,seq))return;
        if(opponent==null) {
            event(now,m->m.totems++);
            if(fight!=null) fight.record(now,"Сработал тотем","totem");
        } else if(fight!=null && fight.peers.containsKey(opponent)) {
            Peer peer=fight.peers.get(opponent);
            peer.meter.totems++;
            event(now,m->m.enemyTotems++);
            fight.record(now,"Тотем: "+peer.name,"totem");
        }
    }

    /** A kill is not automatically a fight win. Only an observed one-opponent duel is resolved. */
    Row killed(long scope,long seq,long now,String victim) {
        if(!accept(scope,seq) || victim==null || victim.isBlank())return null;
        update(now,m->m.kills++);
        if(fight==null)return null;
        Peer peer=fight.peers.get(victim);
        // A late death announcement can confirm an earlier hit, but it cannot
        // close a newly started incoming-only fight against the same opponent.
        if(peer==null || peer.mine.hits==0)return null;
        fight.mine.kills++;
        peer.result=Outcome.WIN;
        fight.record(now,"Убийство: "+peer.name,"self");
        if(fight.peers.size()==1 && !fight.truncated)return finish(now,Outcome.WIN,"confirmed-duel-kill");
        return null;
    }

    Row death(long scope,long seq,long now,String killer) {
        if(!accept(scope,seq))return null;
        event(now,m->m.deaths++);
        if(fight==null)return null;
        Peer peer=killer==null?null:fight.peers.get(killer);
        if(peer!=null)peer.result=Outcome.LOSS;
        fight.record(now,"Смерть","opponent");
        return finish(now,peer==null?Outcome.UNKNOWN:Outcome.LOSS,
                peer==null?"death-unattributed":"death-by-opponent");
    }

    Row stop(long now,String reason) { return finish(now,Outcome.UNKNOWN,reason); }

    private Row finish(long now,Outcome result,String source) {
        Session owner=fight;
        if(owner==null)return null;
        fight=null;
        lastEnded=owner;
        long duration=Math.max(0,now-owner.start);
        update(owner.start,m->m.result(result,duration));
        owner.mine.result(result,duration);
        Row row=new Row(owner.freeze(now,result),source);
        if(keepHistory) {
            history.addFirst(row);
            weight+=row.weight();
            while(history.size()>MAX_FIGHTS || weight>MAX_DETAIL) {
                Row removed=history.removeLast();
                weight-=removed.weight();
                truncate(removed.fight.start().atZone(zone).toLocalDate());
            }
        } else {
            truncate(row.fight.start().atZone(zone).toLocalDate());
        }
        return row;
    }

    private void truncate(LocalDate missing) {
        LocalDate next=missing.plusDays(1);
        if(boundary==null || boundary.isBefore(next))boundary=next;
    }

    private List<Day> days() {
        List<Day> days=new ArrayList<>(daily.size());
        daily.forEach((k,m)->{
            if(m.cachedDay==null)m.cachedDay=new Day(k.date,k.server,m.freeze());
            days.add(m.cachedDay);
        });
        return days;
    }

    Snapshot snapshot(String name) {
        if(cached==null || published!=presentation || !cached.accountName().equals(name)) {
            Map<String,Counts> lifetime=new HashMap<>();
            servers.forEach((s,m)->lifetime.put(s,m.freeze()));
            List<String> options=servers.keySet().stream().filter(s->!s.isEmpty()).sorted().toList();
            cached=new Snapshot(account,name,true,presentation,options,
                    history.stream().map(Row::fight).toList(),days(),lifetime,boundary);
            published=presentation;
        }
        return cached;
    }

    Book book() {
        Map<String,Totals> map=new LinkedHashMap<>();
        servers.forEach((s,m)->map.put(s,m.totals()));
        List<SavedDay> detail=new ArrayList<>(daily.size());
        daily.forEach((k,m)->detail.add(new SavedDay(k.date,k.server,m.freeze(),m.streak)));
        return new Book(SCHEMA,account,revision,map,detail,new ArrayList<>(history),boundary);
    }

    private static final class Peer {
        final String id,name;
        final Meter meter=new Meter(),mine=new Meter();
        Outcome result=Outcome.UNKNOWN;
        Peer(String id,String name){this.id=id;this.name=name;}
        Opponent freeze() { return new Opponent(id,name,result,meter.side()); }
    }

    private static final class Session {
        final String id=UUID.randomUUID().toString();
        final long start;
        final String server;
        final Meter mine=new Meter();
        final LinkedHashMap<String,Peer> peers=new LinkedHashMap<>();
        final List<Event> events=new ArrayList<>();
        boolean truncated;

        Session(long now,String server){this.start=now;this.server=server;}
        Peer touch(String id,String name) {
            Peer peer=peers.remove(id);
            if(peer==null && peers.size()>=MAX_OPPONENTS) {
                truncated=true;
                return null;
            }
            if(peer==null)peer=new Peer(id,name);
            peers.put(id,peer);
            return peer;
        }
        void record(long now,String text,String side) {
            if(events.size()==MAX_EVENTS)events.remove(0);
            events.add(new Event(Math.max(0,now-start),text,side));
        }
        Fight freeze(long now,Outcome outcome) {
            List<Opponent> opponents=new ArrayList<>(peers.size());
            for(Peer peer:peers.values())opponents.add(peer.freeze());
            Collections.reverse(opponents);
            return new Fight(id,Instant.ofEpochMilli(start),Math.max(0,now-start),server,outcome,
                    mine.side(),opponents,events,mine.freeze());
        }
    }

    private static final class Meter {
        long kills,deaths,wins,losses,unknown,streak,best,hits,rangeCount,damageSamples,totems;
        long duration,completed,clicks,manualHits,noMiss,charge,both,receivedDamageSamples;
        long incoming,enemyTotems,misses,playMillis,combo,comboBest;
        double rangeSum,damage,receivedDamage;
        Day cachedDay;
        Meter(){}
        Meter(Totals t){ this(t.counts);streak=t.streak;playMillis=t.playMillis;comboBest=t.comboBest; }
        Meter(Counts c){
            kills=c.kills();deaths=c.deaths();wins=c.wins();losses=c.losses();unknown=c.unknown();
            best=c.bestStreak();hits=c.hits();rangeSum=c.rangeSum();rangeCount=c.rangeCount();
            damage=c.damage();damageSamples=c.damageSamples();totems=c.totems();duration=c.fightMillis();
            completed=c.fightCount();clicks=c.manualClicks();manualHits=c.manualHits();noMiss=c.noMiss();
            charge=c.fullCharge();both=c.both();receivedDamage=c.receivedDamage();
            receivedDamageSamples=c.receivedDamageSamples();incoming=c.receivedHits();
            enemyTotems=c.enemyTotems();misses=c.manualMisses();
        }
        void hit(double range) {
            hits++;
            if(Double.isFinite(range) && range>=0) { rangeCount++;rangeSum+=range; }
            comboBest=Math.max(comboBest,++combo);
        }
        void result(Outcome result,long millis) {
            completed++; duration+=millis;
            switch(result) {
                case WIN -> { wins++;best=Math.max(best,++streak); }
                case LOSS -> { losses++;streak=0; }
                case UNKNOWN -> unknown++;
            }
        }
        Side side() { return side(totems); }
        Side side(long ownTotems) {
            return new Side(hits,rangeSum,rangeCount,damageSamples>0?damage:Double.NaN,
                    comboBest,ownTotems,rangeCount>0,damageSamples>0);
        }
        Totals totals() { return new Totals(freeze(),streak,playMillis,comboBest); }
        Counts freeze() {
            return new Counts(kills,deaths,wins,losses,unknown,best,hits,rangeSum,rangeCount,damage,
                    damageSamples,totems,duration,completed,clicks,manualHits,noMiss,charge,both,
                    receivedDamage,receivedDamageSamples,incoming,enemyTotems,misses);
        }
    }
}
