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
import java.util.HashSet;
import java.util.Set;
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

    // A server message has no match UUID. Keep one amendable fight (not historical logs);
    // short-lived name guards reject ambiguous rematches even if identical packets are replayed.
    static final long DUEL_GRACE_MS = 8_000;
    private Session recentDuel;
    private final ArrayDeque<Guard> guards = new ArrayDeque<>();
    private long blockedUntil = Long.MIN_VALUE;
    private record Guard(Set<String> names,long time) {}
    private String revisedId;
    private long localLife;
    /** A scalar token, never a retained PlayerEntity or a persisted account identifier. */
    void life(long token) { localLife=token; }
    String takeRevisedId() { String id=revisedId; revisedId=null; return id; }
    Fight recentView(String id) { return recentDuel!=null && recentDuel.id.equals(id)
            ? recentDuel.freeze(recentDuel.closedAt,recentDuel.outcome) : null; }
    Side recentSide(String id) {
        Peer peer=recentDuel==null?null:recentDuel.peers.get(id);
        return peer==null?null:peer.mine.side(recentDuel.mine.totems);
    }
    private void clearWindow() { recentDuel=null; guards.clear(); blockedUntil=Long.MIN_VALUE; revisedId=null; }
    private static boolean fresh(long now,long then) { return now>=then && now-then<=DUEL_GRACE_MS; }
    void expireDuel(long now) {
        if(recentDuel!=null && !fresh(now,recentDuel.closedAt)) recentDuel=null;
        guards.removeIf(g->!fresh(now,g.time));
    }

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
        clearWindow();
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
        fight=new Session(now,server,localLife);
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
        updateDate(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),apply);
    }
    private void updateDate(LocalDate date,Consumer<Meter> apply) {
        apply.accept(all);
        apply.accept(servers.computeIfAbsent(server,k->new Meter()));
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
            if(peer!=null)peer.deathReported=false; // fresh interaction is evidence of a live opponent
            if(dealt) {
                if(peer!=null) { peer.attributableHit=true; peer.hitAt=now; }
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
        if(opponent!=null)invalidateAttribution(opponent);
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

    void invalidateAttribution(String victim) {
        invalidatePeer(fight,victim);
        invalidatePeer(recentDuel,victim); // a delayed death may still target the retained ID
    }
    private static void invalidatePeer(Session owner,String victim) {
        Peer p=owner==null?null:owner.peers.get(victim);
        if(p!=null) { p.attributableHit=false; p.deathReported=false; }
    }

    private static boolean freshHit(Peer p,long now) {
        return p!=null && p.attributableHit && now>=p.hitAt && now-p.hitAt<=4_000;
    }
    /** Only this most recently closed row can accept a native receipt after a soft transition.
     * A time/name match is not an owner: id is captured at the original confirmed damage. */
    boolean retainsNative(String id, String victim, long now) {
        return id!=null && recentDuel!=null && id.equals(recentDuel.id) && fresh(now,recentDuel.closedAt)
                && freshHit(recentDuel.peers.get(victim),now);
    }
    /** For isolated ledger clients that received a known native attribution directly. */
    Row killed(long scope,long seq,long now,String victim) {
        Peer current=fight==null?null:fight.peers.get(victim);
        Peer previous=recentDuel==null?null:recentDuel.peers.get(victim);
        String owner=freshHit(current,now)?fight.id:freshHit(previous,now)?recentDuel.id:null;
        return killed(scope,seq,now,victim,owner);
    }
    /** The runtime passes the fight ID captured when the outgoing damage was confirmed;
     * null is a confirmed hit outside recording and may update lifetime/day only. */
    Row killed(long scope,long seq,long now,String victim,String proofFight) {
        if(!accept(scope,seq) || victim==null || victim.isBlank())return null;
        expireDuel(now);
        Peer prior=recentDuel==null?null:recentDuel.peers.get(victim);
        if(proofFight==null) {
            update(now,m->m.kills++);
            return null;
        }
        if(recentDuel!=null && proofFight.equals(recentDuel.id)) {
            Peer current=fight==null?null:fight.peers.get(victim);
            if(!freshHit(prior,now) || prior.nativeConsumed)return null;
            if(freshHit(current,now) && !current.nativeConsumed) { invalidateAttribution(victim); return null; }
            prior.nativeConsumed=true;
            if(prior.killCredited) { prior.inferredKill=false; return null; }
            creditKill(recentDuel,prior,now,false);
            // The frag can be proved even when both participants died. Such a possible
            // trade has no inferred winner; an explicit unambiguous server result still works.
            if(fight==null && recentDuel.outcome==Outcome.UNKNOWN && !recentDuel.conflictingResult &&
                    !recentDuel.selfDeath && !recentDuel.unboundNativeDeath &&
                    recentDuel.peers.size()==1 && !recentDuel.truncated)
                resolve(recentDuel,Outcome.WIN,now,"confirmed-duel-kill");
            revise(recentDuel);
            return null;
        }
        if(fight==null || !proofFight.equals(fight.id))return null;
        Peer peer=fight.peers.get(victim);
        if(!freshHit(peer,now) || peer.nativeConsumed)return null;
        // A server-side message identifies the two people, not a match. If both
        // sessions have an unconsumed qualifying hit on the same UUID, it proves neither.
        if(freshHit(prior,now) && !prior.nativeConsumed) { invalidateAttribution(victim); return null; }
        peer.nativeConsumed=true;
        if(peer.killCredited) { peer.inferredKill=false; return null; }
        update(now,m->m.kills++);
        fight.mine.kills++;
        peer.killCredited=true;
        peer.result=Outcome.WIN;
        fight.record(now,"Убийство: "+peer.name,"self");
        if(fight.peers.size()==1 && !fight.truncated)return finish(now,Outcome.WIN,"confirmed-duel-kill");
        return null;
    }

    Row death(long scope,long seq,long now,String killer) {
        if(!accept(scope,seq))return null;
        expireDuel(now);
        if(recentDuel!=null && recentDuel.life==localLife && recentDuel.awaitVanillaDeath &&
                (fight==null || killer==null || recentDuel.peers.containsKey(killer) || !fight.peers.containsKey(killer))) {
            recentDuel.awaitVanillaDeath=false;
            return null;
        }
        event(now,m->m.deaths++);
        if(fight==null) {
            // Physical death is charged globally immediately; it isn't a result
            // and isn't attached to the preceding fight without corroboration.
            if(recentDuel!=null && recentDuel.life==localLife && !recentDuel.selfDeath)recentDuel.unboundNativeDeath=true;
            return null;
        }
        fight.selfDeath=true;
        Peer peer=killer==null?null:fight.peers.get(killer);
        if(peer!=null)peer.result=Outcome.LOSS;
        fight.record(now,"Смерть","opponent");
        return finish(now,peer==null?Outcome.UNKNOWN:Outcome.LOSS,
                peer==null?"death-unattributed":"death-by-opponent");
    }

    Row stop(long now,String reason) { return finish(now,Outcome.UNKNOWN,reason); }
    Row suspend(long now) { return stop(now,"context-change"); }

    private static String key(String s) { return DuelServerMessage.account(s); }
    private static Set<String> names(Session f) {
        Set<String> keys=new HashSet<>();
        for(Peer p:f.peers.values()) {
            String name=key(p.name);
            if(name!=null)keys.add(name);
        }
        return Set.copyOf(keys);
    }
    private static boolean opposite(Set<String> names,String self,DuelServerMessage.Result r) {
        Set<String> other=r.winners().contains(self)?r.losers():r.losers().contains(self)?r.winners():Set.of();
        return names.stream().anyMatch(other::contains);
    }
    private static boolean couldMatch(Set<String> names,String self,DuelServerMessage.Event e) {
        if(names.isEmpty())return false;
        if(e instanceof DuelServerMessage.Death d)return self.equals(d.player()) || names.contains(d.player());
        return e instanceof DuelServerMessage.Result r && opposite(names,self,r);
    }
    private void retire(long now) {
        expireDuel(now);
        if(recentDuel==null)return;
        if(guards.size()>=16) {
            // Rather than forget a possibly matching old roster, reject messages through its TTL.
            Guard evicted=guards.removeFirst();
            blockedUntil=Math.max(blockedUntil,evicted.time+DUEL_GRACE_MS);
        }
        if(!recentDuel.peers.isEmpty())guards.addLast(new Guard(names(recentDuel),recentDuel.closedAt));
    }
    private void creditKill(Session f,Peer p,long now,boolean inferred) {
        if(p.killCredited)return;
        p.killCredited=true;
        p.inferredKill=inferred;
        p.killDay=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        f.mine.kills++;
        update(now,m->m.kills++);
        Event marker=f.record(f.closed?Math.min(now,f.closedAt):now,"Убийство: "+p.name,"self");
        if(inferred)p.inferredMarker=marker;
    }
    private void matchDeathAndWin(Session f,long now) {
        if(f.outcome!=Outcome.WIN || !f.strictDuel || f.truncated || f.peers.size()!=1)return;
        Peer p=f.peers.values().iterator().next();
        if(p.deathReported && p.attributableHit && !p.killCredited)creditKill(f,p,now,true);
    }
    private void retractInferredKills(Session f) {
        f.strictDuel=false;
        for(Peer p:f.peers.values())if(p.inferredKill) {
            updateDate(p.killDay,m->m.kills--);
            f.mine.kills--; p.killCredited=false; p.inferredKill=false;
            f.events.removeIf(ev->ev==p.inferredMarker);
            p.inferredMarker=null;
        }
    }

    private void resolve(Session f,Outcome result,long now,String source) {
        // Only the most recently completed fight can be corrected; no later streak has run.
        if(!f.closed || f.outcome==result)return;
        Outcome old=f.outcome;
        updateDate(f.closedDay,m->m.reclassify(old,result,f.prior.get(m)));
        f.mine.reclassify(old,result,f.prior.get(f.mine));
        f.outcome=result;
        f.source=source;
    }
    private void revise(Session f) {
        if(!f.closed)return;
        if(f.stored && !history.isEmpty() && history.getFirst().fight().id().equals(f.id)) {
            Row old=history.removeFirst(), row=new Row(f.freeze(f.closedAt,f.outcome),f.source);
            history.addFirst(row);
            weight+=row.weight()-old.weight();
            trimHistory();
        }
        revision++;
        presentation++;
        revisedId=f.id;
    }

    /** Only validated, server-originated messages may call this entry point. Independent
     * session/account changes clear the whole window even for an identical hostname. */
    Row serverEvent(long now,String selfName,DuelServerMessage.Event e) {
        if(e==null || server==null || selfName==null)return null;
        String self=key(selfName);
        if(self==null)return null;
        expireDuel(now);
        Set<String> active=fight==null?Set.of():names(fight), prior=recentDuel==null?Set.of():names(recentDuel);
        boolean live=fight!=null && now>=fight.start && couldMatch(active,self,e);
        boolean late=couldMatch(prior,self,e);
        if(!live && !late)return null;
        // Remember the competing rosters, not the text. Their expiry cannot turn an identical
        // or complementary announcement into fresh evidence. An unrelated roster can still win.
        if(now<=blockedUntil) {
            if(live)fight.anyAlternative=true;
            if(late)recentDuel.anyAlternative=true;
            return null;
        }
        boolean ambiguous=live && late;
        if(ambiguous) { fight.rememberOther(prior); recentDuel.rememberOther(active); }
        for(Guard g:guards)if(couldMatch(g.names,self,e)) {
            ambiguous=true;
            if(live)fight.rememberOther(g.names);
            if(late)recentDuel.rememberOther(g.names);
        }
        if(ambiguous)return null;
        Session f=live?fight:recentDuel;
        if(f.anyAlternative || couldMatch(f.alternativeNames,self,e))return null;
        if(f.truncated || names(f).size()!=f.peers.size() || names(f).contains(self))return null;
        if(e instanceof DuelServerMessage.Death d) {
            if(d.player().equals(self)) {
                if(f.selfDeath)return null;
                f.selfDeath=true;
                f.awaitVanillaDeath=!f.unboundNativeDeath && f.life==localLife;
                f.mine.deaths++;
                if(!f.unboundNativeDeath) update(now,m->m.deaths++);
                f.record(f.closed?Math.min(now,f.closedAt):now,"Смерть","opponent");
                if(live)return finish(now,Outcome.UNKNOWN,"server-death");
                revise(f);
            } else {
                for(Peer p:f.peers.values())if(key(p.name).equals(d.player())) {
                    if(p.deathReported)return null;
                    p.deathReported=true;
                    long before=f.mine.kills;
                    matchDeathAndWin(f,now);
                    if(f.mine.kills!=before)revise(f);
                    break;
                }
            }
            return null;
        }
        DuelServerMessage.Result r=(DuelServerMessage.Result)e;
        Outcome result=r.winners().contains(self)?Outcome.WIN:Outcome.LOSS;
        Set<String> other=result==Outcome.WIN?r.losers():r.winners();
        // Bare winners, strangers and mixed/mismatched matches are not our result.
        if(!other.containsAll(names(f)))return null;
        if(f.conflictingResult)return null;
        if(f.serverResult) {
            if(f.outcome!=result) {
                // Two authoritative, conflicting rosters for one bounded match are
                // ambiguous. Keep physical deaths and explicitly attributed kills.
                f.conflictingResult=true;
                retractInferredKills(f);
                for(Peer p:f.peers.values())p.result=Outcome.UNKNOWN;
                resolve(f,Outcome.UNKNOWN,now,"conflicting-server-results");
                f.record(f.closedAt,"Противоречивый итог сервера","opponent");
                revise(f);
            } else if(!f.rosterConflict && !r.equals(f.firstResult)) {
                // Both notices agree on the result, but not on who played.
                // Such evidence cannot corroborate a one-on-one frag.
                f.rosterConflict=true;
                retractInferredKills(f);
                f.record(f.closedAt,"Состав команд не подтверждён","opponent");
                revise(f);
            }
            return null;
        }
        f.firstResult=r;
        f.serverResult=true;
        f.strictDuel=r.winners().size()==1 && r.losers().size()==1 && f.peers.size()==1;
        for(Peer p:f.peers.values())p.result=result;
        f.record(f.closed?Math.min(now,f.closedAt):now,result==Outcome.WIN?"Итог сервера: победа":"Итог сервера: поражение",
                result==Outcome.WIN?"self":"opponent");
        if(live) {
            f.outcome=result;
            matchDeathAndWin(f,now);
            return finish(now,result,"server-result");
        }
        resolve(f,result,now,"server-result");
        matchDeathAndWin(f,now);
        revise(f);
        return null;
    }

    private Row finish(long now,Outcome result,String source) {
        Session owner=fight;
        if(owner==null)return null;
        retire(now);
        recentDuel=owner;
        owner.closed=true;
        owner.closedAt=now;
        owner.closedDay=Instant.ofEpochMilli(owner.start).atZone(zone).toLocalDate();
        owner.outcome=result;
        owner.source=source;
        owner.stored=keepHistory;
        fight=null;
        lastEnded=owner;
        long duration=Math.max(0,now-owner.start);
        updateDate(owner.closedDay,m->{ owner.prior.put(m,new Streak(m.streak,m.best)); m.result(result,duration); });
        owner.prior.put(owner.mine,new Streak(owner.mine.streak,owner.mine.best));
        owner.mine.result(result,duration);
        Row row=new Row(owner.freeze(now,result),source);
        if(keepHistory) {
            history.addFirst(row);
            weight+=row.weight();
            trimHistory();
        } else {
            truncate(row.fight.start().atZone(zone).toLocalDate());
        }
        return row;
    }

    private void trimHistory() {
        while(history.size()>MAX_FIGHTS || weight>MAX_DETAIL) {
            Row removed=history.removeLast();
            weight-=removed.weight();
            truncate(removed.fight.start().atZone(zone).toLocalDate());
        }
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
        boolean deathReported,killCredited,inferredKill,attributableHit,nativeConsumed;
        long hitAt;
        LocalDate killDay;
        Event inferredMarker;
        Peer(String id,String name){this.id=id;this.name=name;}
        Opponent freeze() { return new Opponent(id,name,result,meter.side()); }
    }

    private static final class Session {
        final String id=UUID.randomUUID().toString();
        final long start,life;
        final String server;
        final Meter mine=new Meter();
        final LinkedHashMap<String,Peer> peers=new LinkedHashMap<>();
        final List<Event> events=new ArrayList<>();
        boolean truncated,closed,stored,selfDeath,awaitVanillaDeath,unboundNativeDeath,serverResult,strictDuel,conflictingResult,rosterConflict;
        Set<String> alternativeNames=Set.of(); // ephemeral, at most MAX_OPPONENTS folded names
        boolean anyAlternative;
        void rememberOther(Set<String> names) {
            if(anyAlternative || names.isEmpty() || alternativeNames.containsAll(names))return;
            if(alternativeNames.isEmpty())alternativeNames=new HashSet<>();
            for(String name:names) {
                if(!alternativeNames.contains(name) && alternativeNames.size()==MAX_OPPONENTS) {
                    anyAlternative=true; alternativeNames=Set.of(); return;
                }
                alternativeNames.add(name);
            }
        }
        DuelServerMessage.Result firstResult;
        // Only four pre-result meter snapshots; never persisted, not a second store.
        final Map<Meter,Streak> prior=new java.util.IdentityHashMap<>();
        long closedAt;
        LocalDate closedDay;
        Outcome outcome=Outcome.UNKNOWN;
        String source;

        Session(long now,String server,long life){this.start=now;this.server=server;this.life=life;}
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
        Event record(long now,String text,String side) {
            if(events.size()==MAX_EVENTS)events.remove(0);
            Event e=new Event(Math.max(0,now-start),text,side);
            events.add(e);
            return e;
        }
        Fight freeze(long now,Outcome outcome) {
            List<Opponent> opponents=new ArrayList<>(peers.size());
            for(Peer peer:peers.values())opponents.add(peer.freeze());
            Collections.reverse(opponents);
            return new Fight(id,Instant.ofEpochMilli(start),Math.max(0,now-start),server,outcome,
                    mine.side(),opponents,events,mine.freeze());
        }
    }

    private record Streak(long current,long best) {}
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
        void reclassify(Outcome old,Outcome outcome,Streak prior) {
            if(prior==null)throw new IllegalStateException("no prior result");
            switch(old){case WIN -> wins--; case LOSS -> losses--; case UNKNOWN -> unknown--;}
            streak=prior.current; best=prior.best;
            switch(outcome) {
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
