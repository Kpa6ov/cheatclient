package com.he.cheatclient.statistics;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.statistics.CenterData;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Snapshot;
import com.he.cheatclient.module.extras.AutoReconnect;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.DeathMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.HealthUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.world.GameMode;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Foreground-only observer. The collector does not send requests, inspect arbitrary
 * chat strings, choose targets, or synthesize input. All writes are serialized.
 */
public final class Statistics {
    public enum Kind { DEALT, RECEIVED, KILL, DEATH, TOTEM, ENEMY_TOTEM, CLICK, HIT, MISS }
    public record Signal(Kind kind,long timeMs,String opponentId,String opponentName) {}
    public record Summary(CenterData.Counts counts,long streak,long playMillis,boolean available) {}
    public interface Listener {
        default void before(Signal event) {}
        default void after(Signal event) {}
        default void ended(Fight fight,String reason) {}
        default void reset() {}
        default void clock() {}
        default void revised(Fight fight) {}
    }
    private static final Listener NONE=new Listener(){};
    private static final Snapshot EMPTY=new Snapshot("","",false,0,List.of(),List.of(),List.of(),Map.of(),null);
    private static final Summary UNAVAILABLE=new Summary(StatisticsLedger.EMPTY,0,0,false);
    private static volatile Snapshot published=EMPTY;
    private static Listener listener=NONE;
    private static Statistics instance;
    private static boolean keepHistory=true;
    private static boolean warned;

    private final Path directory;
    private final ExecutorService io=Executors.newSingleThreadExecutor(job->{
        Thread thread=new Thread(job,"cheatclient-statistics");
        thread.setDaemon(true);
        return thread;
    });
    private StatisticsLedger ledger;
    private StatisticsFiles files;
    private String account="",name="";
    private ClientPlayNetworkHandler handler;
    private Object world;
    private net.minecraft.network.ClientConnection connection;
    private java.lang.ref.WeakReference<PlayerEntity> lifeEntity=new java.lang.ref.WeakReference<>(null);
    private long lifeStamp, suspendedAt;
    private boolean nonCombat;
    private net.minecraft.client.network.ClientPlayerEntity player;
    private long sequence, lastPlayNs, lastSave;
    private boolean dead,eligible;
    private Entity armed;
    private final Attempts attempts=new Attempts();
    private final Set<String> repeated=new HashSet<>();
    private final IdentityHashMap<Object,Boolean> seen=new IdentityHashMap<>();
    private final ArrayDeque<Object> recent=new ArrayDeque<>();
    private final Map<Integer,Pending> estimates=new HashMap<>();
    private final Map<UUID,NativeProof> dealt=new HashMap<>();
    private record NativeProof(long at,String fightId,long otherUntil,boolean parked) {
        static NativeProof next(long now,String id,NativeProof prior) {
            long until=Long.MIN_VALUE;
            if(prior!=null && now>=prior.at && now-prior.at<=4_000) {
                until=prior.otherUntil;
                if(!java.util.Objects.equals(id,prior.fightId))until=Math.max(until,prior.at+4_000);
            }
            return new NativeProof(now,id,until,false);
        }
        NativeProof parkedCopy() { return parked?this:new NativeProof(at,fightId,otherUntil,true); }
        // Keep only a replay guard on returning to play. A fresh hit on a new owner still
        // sees this previous deadline, but no late text alone can redeem this receipt.
        NativeProof disarm() { return new NativeProof(at,fightId,at+4_000,true); }
        boolean usable(long now) { return now>=at && now-at<=4_000 && now>otherUntil; }
    }

    private record Pending(PlayerEntity victim,double health,long expires,StatisticsLedger.Sample sample) {}
    private record Identity(String id,String name) {}

    private Statistics(Path directory) { this.directory=directory; }
    public static void listen(Listener value) { listener=value==null?NONE:value; }
    public static void keepHistory(boolean value) {
        keepHistory=value;
        if(instance!=null && instance.ledger!=null)instance.ledger.keepHistory(value);
    }
    public static Snapshot snapshot() { return published; }
    public static Summary summary(boolean currentOnly) {
        Statistics s=instance;
        if(s==null || s.ledger==null || !published.available() || !published.accountId().equals(s.account)
                || (currentOnly && s.ledger.server()==null))return UNAVAILABLE;
        var result=s.ledger.summary(currentOnly);
        return new Summary(result.counts(),result.streak(),result.playMillis(),true);
    }
    public static void init() {
        if(instance!=null)return;
        try { instance=new Statistics(FabricLoader.getInstance().getConfigDir().resolve("cheatclient/statistics")); }
        catch(RuntimeException e) { warn(e); }
    }

    private static void warn(Exception e) {
        if(warned)return;
        warned=true;
        CheatClient.LOGGER.warn("Statistics unavailable: {}. No profile contents logged.",e.getClass().getSimpleName());
    }
    private static void observe(Consumer<Statistics> action) {
        if(instance==null || MultiSessionManager.isBackground())return;
        try { action.accept(instance); }
        catch(RuntimeException e) { warn(e); }
    }
    private static void notifyListener(Consumer<Listener> event) {
        try { event.accept(listener); } catch(RuntimeException e) { warn(e); }
    }

    public static void tick(MinecraftClient client) {
        observe(s->{
            if(client==null || !client.isOnThread())return;
            s.repeated.clear();
            s.armed=null;
            s.eligible=false;
            long now=System.currentTimeMillis();
            s.sync(client,now);
            if(s.ledger==null)return;
            s.ledger.expireDuel(now);
            if(s.player!=null)notifyListener(Listener::clock);
            long nanos=System.nanoTime();
            if(s.player!=null) {
                if(s.lastPlayNs!=0 && !client.isPaused()) {
                    long elapsed=Math.min(1000L,TimeUnit.NANOSECONDS.toMillis(nanos-s.lastPlayNs));
                    if(elapsed>0)s.ledger.play(elapsed);
                }
                s.lastPlayNs=nanos;
                s.attempts.expire(now);
                s.dealt.values().removeIf(p->now-p.at>4000L || now<p.at);
                s.estimates.values().removeIf(p->now>p.expires || p.victim.isRemoved());
                if(!s.nonCombat && s.player.getHealth()<=0 && !s.dead)s.localDeath(now,null);
                if(s.player.isAlive() && s.player.getHealth()>0 && !s.player.isDead()) {
                    // A positive health value in a late packet from the same dying player
                    // must not reopen that life. Vanilla replaces the entity on respawn.
                    if(s.dead && s.player.deathTime==0 && now-s.deathAt>1500) {
                        s.dead=false;
                        s.ledger.life(++s.lifeStamp);
                    }
                }
            }
            s.publish();
            if(now-s.lastSave>=10000L || now<s.lastSave)s.flush(now);
        });
    }

    /** joinWorld HEAD: drop previous-world entity references, retaining only an
     * account/original-server/physical-connection-bound late-result window. */
    public static void worldChanging() {
        if(MultiSessionManager.isBackground())return;
        observe(s->{if(s.player!=null)s.leave(System.currentTimeMillis(),true);});
    }

    /** Explicit account/client detach is a hard boundary even when the host is identical. */
    public static void invalidate() {
        if(MultiSessionManager.isBackground())return;
        published=EMPTY;
        observe(s->s.leave(System.currentTimeMillis()));
    }

    public static void close() {
        Statistics s=instance;
        if(s==null)return;
        try {
            long now=System.currentTimeMillis();
            s.leave(now);
            s.flush(now);
        } catch(RuntimeException e) { warn(e); }
        finally {
            instance=null;
            published=EMPTY;
            s.io.shutdown();
            try {
                if(!s.io.awaitTermination(8,TimeUnit.SECONDS))
                    CheatClient.LOGGER.warn("Statistics: local write still pending on exit");
            } catch(InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    /** Request-time identity only, not a reconstruction from post-write timestamps. */
    public static com.he.cheatclient.gallery.GalleryLibrary.FightLink galleryFight(MinecraftClient client) {
        Statistics s=instance;
        if (!keepHistory || s==null || s.ledger==null || MultiSessionManager.isBackground() || !s.matches(client)) return null;
        Identity owner=s.identity(client);
        if (owner==null || !owner.id.equals(s.account)) return null;
        String id=s.ledger.currentFightId(), server=s.ledger.server();
        if (id==null || server==null || server.isEmpty()) return null;
        return new com.he.cheatclient.gallery.GalleryLibrary.FightLink(UUID.fromString(s.account), server, UUID.fromString(id));
    }
    public static boolean galleryHistoryEnabled() { return keepHistory; }

    public static boolean recording() { return instance!=null && instance.ledger!=null && instance.ledger.recording(); }
    public static Fight live() { return recording()?instance.ledger.live(System.currentTimeMillis()):null; }
    public static CenterData.Side selfAgainst(String opponentId) {
        Statistics s=instance;
        return s==null || s.ledger==null ? null : s.ledger.selfAgainst(opponentId);
    }
    public static boolean begin() {
        Statistics s=instance;
        if(s==null || MultiSessionManager.isBackground() || s.ledger==null || s.player==null || s.dead)return false;
        try {
            MinecraftClient client=MinecraftClient.getInstance();
            if(!s.matches(client) || !s.player.isAlive() || inactive(client))return false;
            return s.ledger.begin(System.currentTimeMillis());
        } catch(RuntimeException e) { warn(e);return false; }
    }
    public static void end() { endRecording("manual-stop"); }
    public static void timeout() { endRecording("inactivity-timeout"); }
    private static void endRecording(String reason) {
        observe(s->{ if(s.ledger!=null)s.finish(s.ledger.stop(System.currentTimeMillis(),reason)); });
    }
    private void finish(StatisticsLedger.Row row) {
        if(row!=null) {
            publish();
            notifyEnded(row);
        }
        String id=ledger.takeRevisedId();
        if(id!=null) {
            publish();
            Fight updated=ledger.recentView(id);
            if(updated!=null)notifyListener(l->l.revised(updated));
        }
    }
    public static CenterData.Side revisedSide(String id) {
        return instance==null || instance.ledger==null?null:instance.ledger.recentSide(id);
    }
    private void notifyEnded(StatisticsLedger.Row row) {
        attempts.clear();
        try {notifyListener(l->l.ended(row.fight(),row.source()));}
        finally {ledger.forgetComparison();}
    }

    private Identity identity(MinecraftClient client) {
        GameSession active=MultiSessionManager.INSTANCE==null?null:MultiSessionManager.INSTANCE.active();
        // A respawn replaces player objects but not the account owning the connection.
        // Never charge a stale or transitioning Multiacc player to the launcher's UUID.
        var current=client.getNetworkHandler();
        if(active!=null && current!=null && active.handler!=current && active.connection!=current.getConnection())
            return null;
        String username=active!=null?active.name:client.getSession().getUsername();
        UUID uuid=active!=null?active.uuid:client.getSession().getUuidOrNull();
        if(username==null || username.isBlank())return null;
        if(uuid==null)uuid=UUID.nameUUIDFromBytes(("OfflinePlayer:"+username).getBytes(StandardCharsets.UTF_8));
        return new Identity(uuid.toString(),username);
    }
    private String original(MinecraftClient client,ClientPlayNetworkHandler active) {
        if(client.isInSingleplayer())return "Локальный мир";
        GameSession session=MultiSessionManager.INSTANCE==null?null:MultiSessionManager.INSTANCE.active();
        String address=AutoReconnect.originalServer();
        if((address==null || address.isBlank()) && session!=null &&
                (session.handler==active || session.connection==active.getConnection()))address=session.address;
        if(address!=null && !address.isBlank() && address.length()<=512 &&
                address.chars().noneMatch(c->Character.isISOControl(c) || c=='/' || c=='\\' || c=='@' || c=='?' || c=='#'))
            return address.trim();
        ServerInfo info=client.getCurrentServerEntry();
        if(info!=null && info.isLocal())return "Локальная сеть";
        if(info!=null && info.isRealm())return "Realms";
        return "Неизвестный сервер";
    }

    private void swap(Identity identity,long now) {
        published=EMPTY;
        leave(now);
        flush(now);
        ledger=null;
        files=null;
        account=identity==null?"":identity.id;
        name=identity==null?"":identity.name;
        if(identity!=null)files=new StatisticsFiles(directory,account,io,Statistics::warn);
    }

    private void pollProfile(long now) {
        if(ledger!=null || files==null || !files.loaded())return;
        try {
            ledger=new StatisticsLedger(account,ZoneId.systemDefault(),files.take());
            ledger.keepHistory(keepHistory);
            lastSave=now;
        } catch(RuntimeException e) {
            // Do not write, retry each frame, or replace a newer/unreadable generation.
            files=null;
            warn(e);
        }
    }

    private void publish() {
        published=ledger==null?EMPTY:ledger.snapshot(name);
    }
    private void flush(long now) {
        lastSave=now;
        if(ledger!=null && files!=null && files.dirty(ledger.revision()))files.offer(ledger.book());
    }
    private void leave(long now) { leave(now,false); }
    private void leave(long now,boolean sameConnection) {
        if(!sameConnection)connection=null;
        suspendedAt=now;
        player=null;
        world=null;
        handler=null;
        lastPlayNs=0;
        dead=false;
        eligible=false;
        armed=null;
        attempts.clear();
        repeated.clear();
        recent.clear();
        seen.clear();
        estimates.clear();
        if(!sameConnection || ledger==null || ledger.server()==null)dealt.clear();
        if(ledger!=null && ledger.server()!=null) {
            var row=ledger.suspend(now);
            if(sameConnection)parkClosedProofs(now);
            if(!sameConnection)ledger.enter(null);
            flush(now);
            if(row!=null)notifyEnded(row);
        }
        notifyListener(Listener::reset);
    }
    /** The retained information is bounded by the closed ledger row's peer cap, with
     * its original 4 s expiry. No client, entity, world, new deadline or chat is retained. */
    private void parkClosedProofs(long now) {
        dealt.entrySet().removeIf(e->!ledger.retainsNative(e.getValue().fightId,e.getKey().toString(),now));
        dealt.replaceAll((id,proof)->proof.parkedCopy());
    }
    private void returnFromLobby() { dealt.replaceAll((id,p)->p.parked?p.disarm():p); }
    private void sync(MinecraftClient client,long now) {
        Identity selected=identity(client);
        if(!account.equals(selected==null?"":selected.id)) swap(selected,now);
        pollProfile(now);
        if(ledger==null || selected==null)return;
        name=selected.name;
        ledger.zone(ZoneId.systemDefault());
        ClientPlayNetworkHandler active=client.getNetworkHandler();
        if(client.player==null || client.world==null || active==null ||
                active!=client.player.networkHandler || client.player.getEntityWorld()!=client.world) {
            boolean potentiallySame=connection!=null && connection.isOpen() &&
                    (active==null || connection==clientConnection(active));
            if(player!=null)leave(now,potentiallySame);
            else if(connection!=null && (!potentiallySame || now<suspendedAt ||
                    now-suspendedAt>StatisticsLedger.DUEL_GRACE_MS))leave(now);
            return;
        }
        String origin=original(client,active);
        if(!matches(client) || !origin.equals(ledger.server())) {
            boolean same=connection!=null && connection==clientConnection(active) && origin.equals(ledger.server());
            if(!same || player!=null)leave(now,same);
            player=client.player;
            handler=active;
            connection=clientConnection(active);
            world=client.world;
            if(!same)ledger.enter(origin);
            if(lifeEntity.get()!=player || !same) {
                lifeEntity=new java.lang.ref.WeakReference<>(player);
                ledger.life(++lifeStamp);
            }
            // Do not infer a death just because collection began on the death screen.
            dead=player.getHealth()<=0;
            boolean blocked=inactive(client);
            if(same && nonCombat && !blocked)returnFromLobby();
            nonCombat=blocked;
            deathAt=now;
            lastPlayNs=System.nanoTime();
        } else {
            boolean blocked=inactive(client);
            if(blocked && !nonCombat) {
                finish(ledger.suspend(now));
                armed=null; eligible=false; attempts.clear(); estimates.clear(); parkClosedProofs(now);
            }
            if(!blocked && nonCombat) { returnFromLobby(); ledger.life(++lifeStamp); }
            nonCombat=blocked;
        }
    }
    private static net.minecraft.network.ClientConnection clientConnection(ClientPlayNetworkHandler handler) {
        return handler==null?null:handler.getConnection();
    }
    private static boolean inactive(MinecraftClient client) {
        return client.player==null || client.player.isSpectator() || client.player.isCreative()
                || client.interactionManager!=null && (client.interactionManager.getCurrentGameMode()==GameMode.CREATIVE
                || client.interactionManager.getCurrentGameMode()==GameMode.SPECTATOR);
    }
    private boolean matches(MinecraftClient client) {
        return client!=null && client.isOnThread() && player!=null && client.player==player && world==client.world
                && client.getNetworkHandler()==handler && player.networkHandler==handler && player.getEntityWorld()==world;
    }
    private boolean ready(MinecraftClient client,ClientPlayNetworkHandler source,long now) {
        if(client==null || !client.isOnThread() || client.getNetworkHandler()!=source || source==null)return false;
        if(!matches(client))sync(client,now);
        return ledger!=null && matches(client) && !inactive(client);
    }

    public static void manual(MinecraftClient client,boolean noMiss,boolean fullCharge) {
        observe(s->{
            long now=System.currentTimeMillis();
            s.armed=null;
            s.eligible=false;
            if(client.currentScreen!=null || !s.ready(client,client.getNetworkHandler(),now) || s.dead)return;
            // Advance an expired timer before attributing the physical click.
            notifyListener(l->l.before(new Signal(Kind.CLICK,now,"","")));
            s.eligible=!noMiss && !fullCharge;
            s.ledger.click(s.ledger.generation(),++s.sequence,now,noMiss,fullCharge);
        });
    }
    public static void arm(MinecraftClient client) {
        observe(s->{
            if(s.eligible && s.matches(client) && client.crosshairTarget instanceof EntityHitResult hit)s.armed=hit.getEntity();
            s.eligible=false;
        });
    }
    public static void miss(MinecraftClient client) {
        observe(s->{
            if(s.eligible && s.matches(client) && !s.dead)
                s.ledger.miss(s.ledger.generation(),++s.sequence,System.currentTimeMillis());
            s.eligible=false;
            s.armed=null;
        });
    }
    public static void attempt(PlayerEntity actor,Entity target) {
        observe(s->{
            boolean manual=s.armed==target;
            s.armed=null;
            if(!(target instanceof PlayerEntity peer) || actor==peer || actor!=s.player ||
                    !s.matches(MinecraftClient.getInstance()) || peer.getEntityWorld()!=s.world || s.dead)return;
            s.attempts.add(peer.getUuid(),manual,!s.ledger.recording(),System.currentTimeMillis());
        });
    }
    static final class Attempts {
        record Attempt(long time,boolean manual,boolean clickBeforeFight) {}
        private final Map<UUID,Attempt> pending=new HashMap<>();
        void clear() { pending.clear(); }
        void add(UUID id,boolean manual,boolean clickBeforeFight,long now) {
            Attempt prior=pending.get(id);
            boolean unclear=prior!=null && now>=prior.time && now-prior.time<=1250 && !prior.manual;
            pending.put(id,new Attempt(now,manual && !unclear,clickBeforeFight));
        }
        Attempt consume(UUID id,long now) {
            Attempt a=pending.remove(id);
            return a!=null && a.manual && now>=a.time && now-a.time<=1250?a:null;
        }
        void expire(long now) { pending.values().removeIf(a->now<a.time || now-a.time>1250); }
    }

    public static void packet(ClientPlayNetworkHandler source,Object packet) {
        observe(s->{
            var client=MinecraftClient.getInstance();
            long now=System.currentTimeMillis();
            if(client==null || !client.isOnThread() || source==null || client.getNetworkHandler()!=source)return;
            // A mode switch or player replacement may be followed by the result in
            // the same tick. The vanilla handler is authoritative before the next tick.
            if(packet instanceof GameMessageS2CPacket || packet instanceof TitleS2CPacket
                    || packet instanceof SubtitleS2CPacket) {
                s.sync(client,now);
                if(s.ledger==null || !s.matches(client) || s.handler!=source)return;
                Text text=null;
                if(packet instanceof GameMessageS2CPacket game && !game.overlay())text=game.content();
                if(packet instanceof TitleS2CPacket title)text=title.text();
                if(packet instanceof SubtitleS2CPacket subtitle)text=subtitle.text();
                if(text==null)return;
                // The exact plugin grammar is applied only to system/title packets,
                // never signed/disguised player chat or fragments spliced across packets.
                var event=serverAnnouncement(text);
                if(event!=null) {
                    s.finish(s.ledger.serverEvent(now,s.name,event));
                    return;
                }
                if(packet instanceof GameMessageS2CPacket)s.gameMessage(text,now);
                return;
            }
            if(!s.ready(client,source,now)) {
                // In the lobby we never start fights/count hits. Unambiguous survival
                // or third-party damage can still invalidate a pending frag link.
                if(s.ledger!=null && s.matches(client) && s.handler==source) {
                    Entity target=null;
                    if(packet instanceof EntityStatusS2CPacket st && st.getStatus()==EntityStatuses.USE_TOTEM_OF_UNDYING)
                        target=st.getEntity(client.world);
                    // Any new damage to the retained opponent while collection is paused breaks
                    // the old causal chain, including a new, unrecorded hit from us in the lobby.
                    if(packet instanceof EntityDamageS2CPacket dmg)
                        target=client.world.getEntityById(dmg.entityId());
                    if(target instanceof PlayerEntity peer && peer!=s.player) {
                        s.dealt.remove(peer.getUuid());
                        s.ledger.invalidateAttribution(peer.getUuidAsString());
                    }
                }
                return;
            }
            // Keep no chat, death text, health state or arbitrary packets in the dedup cache.
            if(packet instanceof EntityDamageS2CPacket || packet instanceof EntityStatusS2CPacket) {
                if(s.seen.put(packet,Boolean.TRUE)!=null)return;
                s.recent.addLast(packet);
                if(s.recent.size()>64)s.seen.remove(s.recent.removeFirst());
            }
            if(packet instanceof EntityDamageS2CPacket damage)s.damage(client,damage,now);
            else if(packet instanceof EntityStatusS2CPacket status)s.status(client,status,now);
            else if(packet instanceof DeathMessageS2CPacket death && death.playerId()==s.player.getId())
                s.localDeath(now,s.killer(death.message(),s.player.getUuid()));
            else if(packet instanceof HealthUpdateS2CPacket)s.measure(s.player.getId(),now);
        });
    }
    private void damage(MinecraftClient client,EntityDamageS2CPacket packet,long now) {
        if(dead)return;
        int target=packet.entityId();
        int attacker=packet.sourceCauseId();
        if(!repeated.add(attacker+":"+target+":"+packet.sourceDirectId()))return;
        // Another damage event before the health sync makes attribution ambiguous.
        boolean ambiguous=estimates.remove(target)!=null;
        boolean outgoing=attacker==player.getId();
        if(attacker==target || (target!=player.getId() && !outgoing)) {
            if(client.world.getEntityById(target) instanceof PlayerEntity peer && peer!=player) {
                ledger.invalidateAttribution(peer.getUuidAsString());
                dealt.remove(peer.getUuid());
            }
            return;
        }
        boolean near=attacker==packet.sourceDirectId() && (packet.sourceType().matchesKey(DamageTypes.PLAYER_ATTACK)
                || packet.sourceType().matchesKey(DamageTypes.MACE_SMASH) || packet.sourceType().matchesKey(DamageTypes.SPEAR));
        if(!near && !packet.sourceType().matchesKey(DamageTypes.ARROW) && !packet.sourceType().matchesKey(DamageTypes.TRIDENT))return;
        if(!(client.world.getEntityById(outgoing?target:attacker) instanceof PlayerEntity other) ||
                other==player || other.isSpectator() || other.getUuid().equals(player.getUuid()))return;
        String id=other.getUuidAsString();
        String label=safeName(other);
        PlayerEntity victim=outgoing?other:player;
        double range=near?distance(outgoing?player:other,victim):Double.NaN;
        Signal signal=new Signal(outgoing?Kind.DEALT:Kind.RECEIVED,now,id,label);
        notifyListener(l->l.before(signal));
        // A timer rollover clears attempts from the expired fight in notifyEnded().
        var proof=outgoing && near?attempts.consume(other.getUuid(),now):null;
        if(outgoing)dealt.put(other.getUuid(),NativeProof.next(now,ledger.currentFightId(),dealt.get(other.getUuid())));
        var sample=ledger.impact(ledger.generation(),++sequence,now,id,label,outgoing,
                proof!=null,proof!=null && proof.clickBeforeFight(),range);
        if(!ambiguous && sample!=null)
            estimates.put(target,new Pending(victim,health(victim),now+350L,sample));
        notifyListener(l->l.after(signal));
    }
    private static String safeName(PlayerEntity player) {
        String name=player.getGameProfile().name();
        if(name==null || name.isBlank())return "—";
        return name.length()>64?name.substring(0,64):name;
    }
    private static double distance(PlayerEntity attacker,PlayerEntity victim) {
        Vec3d eye=attacker.getEyePos();
        double result=Math.sqrt(victim.getBoundingBox().squaredMagnitude(eye));
        return Double.isFinite(result) && result<1024?result:Double.NaN;
    }
    private static double health(PlayerEntity entity) {
        return Math.max(0,entity.getHealth()) + Math.max(0,entity.getAbsorptionAmount());
    }
    public static void tracked(ClientPlayNetworkHandler source,int id) {
        if(instance==null || instance.estimates.isEmpty() || source!=instance.handler)return;
        observe(s->{
            if(s.matches(MinecraftClient.getInstance()))s.measure(id,System.currentTimeMillis());
        });
    }
    private void measure(int id,long now) {
        Pending p=estimates.get(id);
        if(p==null)return;
        if(now>p.expires || p.victim.isRemoved() || p.victim.getEntityWorld()!=world) {
            estimates.remove(id);
            return;
        }
        double after=health(p.victim);
        if(p.health!=after) {
            estimates.remove(id);
            if(after<p.health)p.sample.estimate(p.health-after);
        }
    }
    private void status(MinecraftClient client,EntityStatusS2CPacket packet,long now) {
        if(packet.getStatus()!=EntityStatuses.USE_TOTEM_OF_UNDYING)return;
        if(!(packet.getEntity(client.world) instanceof PlayerEntity who))return;
        if(!repeated.add("totem:"+who.getId()))return;
        estimates.remove(who.getId());
        dealt.remove(who.getUuid()); // survival invalidates pre-totem evidence of a lethal hit
        ledger.totem(ledger.generation(),++sequence,now,who==player?null:who.getUuidAsString());
    }

    private long deathAt;
    private void localDeath(long now,UUID killer) {
        if(dead)return;
        dead=true;
        deathAt=now;
        measure(player.getId(),now);
        finish(ledger.death(ledger.generation(),++sequence,now,killer==null?null:killer.toString()));
        attempts.clear();
    }

    static DuelServerMessage.Event serverAnnouncement(Text text) {
        // The observed plugin uses literal components with optional colors/formatting.
        // Never translate a nested chat wrapper, resolve a selector/score, inspect
        // hover contents, or treat an obfuscated/clickable name as a trusted identity.
        StringBuilder out=new StringBuilder();
        return literal(text,out,0,new int[1])?DuelServerMessage.parse(out.toString()):null;
    }
    private static boolean literal(Text text,StringBuilder out,int depth,int[] nodes) {
        if(text==null || depth>24 || ++nodes[0]>256
                || !(text.getContent() instanceof net.minecraft.text.PlainTextContent value))return false;
        var style=text.getStyle();
        if(style.isObfuscated() || style.getClickEvent()!=null || style.getHoverEvent()!=null
                || style.getInsertion()!=null)return false;
        String next=value.string();
        if(next.length()>DuelServerMessage.MAX_CHARS-out.length())return false;
        out.append(next);
        for(Text sibling:text.getSiblings())if(!literal(sibling,out,depth+1,nodes))return false;
        return true;
    }

    /** Vanilla has already applied this mode packet on its client thread. */
    public static void modeChanged(ClientPlayNetworkHandler source) {
        observe(s->{
            var client=MinecraftClient.getInstance();
            if(client!=null && client.isOnThread() && source!=null && client.getNetworkHandler()==source)
                s.sync(client,System.currentTimeMillis());
        });
    }

    private void gameMessage(Text content,long now) {
        if(!(content.getContent() instanceof TranslatableTextContent message))return;
        Object[] args=message.getArgs();
        if(args.length<2)return;
        UUID victim=actor(args[0]);
        if(victim==null)return;
        UUID attacker=killer(content,victim);
        if(attacker==null)return;
        // A server announcement alone does not establish a local death.
        if(victim.equals(player.getUuid()))return;
        NativeProof proof=dealt.get(victim);
        // A trusted foreign terminal receipt breaks the lethal chain even without a separate
        // damage packet. A previously ambiguous native death cannot become ours on replay
        // just because the older of two outgoing hits has crossed the four-second threshold.
        if(!attacker.equals(player.getUuid()) || proof!=null && !proof.usable(now)) {
            if(proof!=null)dealt.put(victim,proof.disarm());
            ledger.invalidateAttribution(victim.toString());
            return;
        }
        if(proof==null)return;
        // In a lobby we may complete a previously recorded fight, never charge an unscoped
        // kill. Once play starts again an old receipt cannot decide a new engagement.
        if((nonCombat || proof.parked) && (!proof.parked || ledger.recording()
                || !ledger.retainsNative(proof.fightId,victim.toString(),now))) {
            dealt.put(victim,proof.disarm());
            return;
        }
        dealt.remove(victim);
        finish(ledger.killed(ledger.generation(),++sequence,now,victim.toString(),proof.fightId));
    }

    /** Do not infer identity or outcomes from visible nicknames, chat, scoreboard or timeout. */
    static UUID killer(Text text,UUID victim) {
        if(!(text.getContent() instanceof TranslatableTextContent t))return null;
        String key=t.getKey();
        if(key.endsWith(".item"))key=key.substring(0,key.length()-5);
        if(!key.equals("death.attack.player") && !key.equals("death.attack.arrow")
                && !key.equals("death.attack.trident") && !key.equals("death.attack.mace_smash")
                && !key.equals("death.attack.spear"))return null;
        Object[] args=t.getArgs();
        if(args.length<2 || !victim.equals(actor(args[0])))return null;
        UUID attacker=actor(args[1]);
        return victim.equals(attacker)?null:attacker;
    }
    private static UUID actor(Object value) {
        if(value instanceof Text text && text.getStyle().getHoverEvent() instanceof HoverEvent.ShowEntity hover
                && hover.entity().entityType==EntityType.PLAYER)return hover.entity().uuid;
        return null;
    }
}
