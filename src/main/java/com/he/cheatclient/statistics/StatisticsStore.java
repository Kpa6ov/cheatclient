package com.he.cheatclient.statistics;

import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.statistics.StatisticsLedger.SavedDay;
import com.he.cheatclient.gui.statistics.CenterData.Event;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;
import com.he.cheatclient.statistics.StatisticsLedger.Book;
import com.he.cheatclient.statistics.StatisticsLedger.Row;
import com.he.cheatclient.statistics.StatisticsLedger.Totals;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

/**
 * Versioned local format: magic, schema, body, SHA-256. No Java object deserialization.
 * Each account has a separate generation, writer lock and last-known-good backup.
 */
final class StatisticsStore {
    private static final int MAGIC=0x53544154, DIGEST=32, LIMIT=32*1024*1024;
    private static final int MAX_SERVERS=16384;
    private static final LinkOption NO_LINKS=LinkOption.NOFOLLOW_LINKS;
    private final Path directory, primary, backup, lock;
    private final String account;
    private byte[] fingerprint;
    private boolean ready, primaryGood;

    StatisticsStore(Path directory,String account) {
        this.directory=directory.toAbsolutePath().normalize();
        this.account=UUID.fromString(account).toString();
        if(!this.account.equals(account))throw new IllegalArgumentException("noncanonical account");
        primary=this.directory.resolve(account+".stats");
        backup=this.directory.resolve(account+".bak");
        lock=this.directory.resolve(account+".lck");
    }

    static final class Conflict extends IOException {
        private Conflict(String message) { super(message); }
    }

    private static void guard(Path file,boolean folder) throws IOException {
        if(Files.notExists(file,NO_LINKS))return;
        BasicFileAttributes a=Files.readAttributes(file,BasicFileAttributes.class,NO_LINKS);
        if(a.isOther() || a.isSymbolicLink() || !(folder?a.isDirectory():a.isRegularFile()))
            throw new IOException("unexpected statistics path");
    }

    private static byte[] read(Path file) throws IOException {
        guard(file,false);
        if(Files.notExists(file,NO_LINKS))return null;
        try(var in=Files.newInputStream(file,NO_LINKS)){
            if(Files.size(file)>LIMIT)throw new IOException("statistics file too large");
            byte[] data=in.readNBytes(LIMIT+1);
            if(data.length>LIMIT)throw new IOException("statistics file too large");
            return data;
        }
    }

    Book load() throws IOException {
        ready=false;
        primaryGood=false;
        guard(directory.getParent(),true);
        guard(directory,true);
        byte[] raw=read(primary);
        fingerprint=digest(raw);
        if(raw!=null) {
            try {
                Book saved=decode(raw);
                primaryGood=true;
                ready=true;
                return saved;
            } catch(Conflict e) {
                throw e; // never replace data written by a later client
            } catch(IOException invalid) {
                // Keep bad bytes untouched if there is no good backup.
            }
        }
        byte[] previous=read(backup);
        if(previous==null && raw!=null)throw new IOException("statistics recovery required");
        Book result=previous==null?null:decode(previous);
        ready=true;
        return result;
    }

    void save(Book book) throws IOException {
        if(!ready || !account.equals(book.account()) || book.schema()!=StatisticsLedger.SCHEMA)
            throw new IOException("statistics account or version mismatch");
        guard(directory.getParent(),true);
        guard(directory,true);
        Files.createDirectories(directory);
        guard(directory,true);
        guard(lock,false);
        byte[] updated=encode(book);
        try(FileChannel channel=FileChannel.open(lock,StandardOpenOption.CREATE,StandardOpenOption.WRITE,NO_LINKS);
            var held=channel.tryLock()) {
            if(held==null)throw new IOException("statistics busy");
            byte[] current=read(primary);
            if(!Arrays.equals(fingerprint,digest(current)))throw new Conflict("statistics changed externally");
            if(primaryGood && current!=null)replace(backup,current);
            else if(current==null && Files.notExists(backup,NO_LINKS))replace(backup,updated);
            replace(primary,updated);
            primaryGood=true;
            fingerprint=digest(updated);
        } catch(OverlappingFileLockException e) {
            throw new IOException("statistics busy",e);
        }
    }

    private void replace(Path destination,byte[] data) throws IOException {
        guard(destination,false);
        Path tmp=Files.createTempFile(directory,account+"-",".part");
        try {
            try(FileChannel out=FileChannel.open(tmp,StandardOpenOption.WRITE,NO_LINKS)) {
                ByteBuffer buffer=ByteBuffer.wrap(data);
                while(buffer.hasRemaining())out.write(buffer);
                out.force(true);
            }
            Files.move(tmp,destination,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static byte[] digest(byte[] raw) {
        if(raw==null)return null;
        try { return MessageDigest.getInstance("SHA-256").digest(raw); }
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }

    private byte[] encode(Book book) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(MAGIC);
            out.writeInt(book.schema());
            out.writeUTF(book.account());
            out.writeLong(book.revision());
            out.writeLong(book.boundary()==null?Long.MIN_VALUE:book.boundary().toEpochDay());
            out.writeInt(bounded(book.totals().size(),MAX_SERVERS));
            for(var entry:book.totals().entrySet()) {
                out.writeUTF(entry.getKey());
                Totals value=entry.getValue();
                writeCounts(out,value.counts());
                out.writeLong(value.streak());
                out.writeLong(value.playMillis());
                out.writeLong(value.comboBest());
            }
            out.writeInt(bounded(book.days().size(),StatisticsLedger.MAX_DAYS));
            for(SavedDay d:book.days()) {
                out.writeLong(d.date().toEpochDay());
                out.writeUTF(d.server());
                writeCounts(out,d.counts());
                out.writeLong(d.streak());
            }
            out.writeInt(bounded(book.history().size(),StatisticsLedger.MAX_FIGHTS));
            for(Row r:book.history()) {
                Fight f=r.fight();
                out.writeUTF(r.source());
                out.writeUTF(f.id());
                out.writeLong(f.start().toEpochMilli());
                out.writeLong(f.durationMs());
                out.writeUTF(f.server());
                out.writeUTF(f.outcome().name());
                writeSide(out,f.self());
                writeCounts(out,f.metrics());
                out.writeInt(bounded(f.opponents().size(),StatisticsLedger.MAX_OPPONENTS));
                for(Opponent opponent:f.opponents()) {
                    out.writeUTF(opponent.id());
                    out.writeUTF(opponent.name());
                    out.writeUTF(opponent.outcome().name());
                    writeSide(out,opponent.side());
                }
                out.writeInt(bounded(f.events().size(),StatisticsLedger.MAX_EVENTS));
                for(Event event:f.events()) {
                    out.writeLong(event.offsetMs());
                    out.writeUTF(event.label());
                    out.writeUTF(event.side());
                }
                bounded(bytes.size(),LIMIT-DIGEST);
            }
            out.write(digest(bytes.toByteArray()));
        }
        bounded(bytes.size(),LIMIT);
        return bytes.toByteArray();
    }

    private Book decode(byte[] bytes) throws IOException {
        if(bytes.length<DIGEST+8 || bytes.length>LIMIT)throw new IOException("statistics length");
        int length=bytes.length-DIGEST;
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes,0,length))) {
            if(in.readInt()!=MAGIC)throw new IOException("statistics magic");
            int schema=in.readInt();
            if(schema>StatisticsLedger.SCHEMA)throw new Conflict("newer statistics schema");
            if(schema!=StatisticsLedger.SCHEMA ||
                    !MessageDigest.isEqual(Arrays.copyOfRange(bytes,length,bytes.length),digest(Arrays.copyOf(bytes,length))))
                throw new IOException("statistics checksum");
            if(!account.equals(in.readUTF()))throw new Conflict("foreign statistics account");
            long revision=nonnegative(in), cut=in.readLong();
            LocalDate boundary=cut==Long.MIN_VALUE?null:LocalDate.ofEpochDay(cut);
            Map<String,Totals> totals=new HashMap<>();
            int size=bounded(in.readInt(),MAX_SERVERS);
            for(int i=0;i<size;i++) {
                String address=string(in,512);
                Totals t=new Totals(readCounts(in),nonnegative(in),nonnegative(in),nonnegative(in));
                if(totals.put(address,t)!=null || t.streak()>t.counts().bestStreak())
                    throw new IOException("statistics totals");
            }
            if(!totals.containsKey(""))throw new IOException("no aggregate");
            var dates=new HashSet<String>();
            var days=new ArrayList<SavedDay>();
            int buckets=bounded(in.readInt(),StatisticsLedger.MAX_DAYS);
            for(int i=0;i<buckets;i++) {
                LocalDate date=LocalDate.ofEpochDay(in.readLong());
                String server=string(in,512);
                if(server.isEmpty() || !totals.containsKey(server) || !dates.add(date+"\n"+server))
                    throw new IOException("bad daily key");
                Counts counts=readCounts(in);
                long streak=nonnegative(in);
                if(streak>counts.bestStreak())throw new IOException("statistics daily streak");
                days.add(new SavedDay(date,server,counts,streak));
            }
            var history=new ArrayList<Row>();
            var ids=new HashSet<String>();
            int rows=bounded(in.readInt(),StatisticsLedger.MAX_FIGHTS);
            int weight=0;
            for(int i=0;i<rows;i++){
                String source=string(in,80);
                String id=string(in,64);
                Instant start=Instant.ofEpochMilli(in.readLong());
                long duration=nonnegative(in);
                String server=string(in,512);
                if(!ids.add(id) || server.isEmpty() || !totals.containsKey(server))throw new IOException("statistics row");
                Outcome result=Outcome.valueOf(in.readUTF());
                Side self=readSide(in);
                Counts counts=readCounts(in);
                var opponents=new ArrayList<Opponent>();
                var peers=new HashSet<String>();
                int parties=bounded(in.readInt(),StatisticsLedger.MAX_OPPONENTS);
                for(int j=0;j<parties;j++) {
                    String peer=string(in,64);
                    if(!peers.add(peer))throw new IOException("duplicate opponent");
                    opponents.add(new Opponent(peer,string(in,64),Outcome.valueOf(in.readUTF()),readSide(in)));
                }
                var events=new ArrayList<Event>();
                int eventCount=bounded(in.readInt(),StatisticsLedger.MAX_EVENTS);
                for(int j=0;j<eventCount;j++)events.add(new Event(nonnegative(in),string(in,256),string(in,32)));
                Row row=new Row(new Fight(id,start,duration,server,result,self,opponents,events,counts),source);
                weight=bounded(weight+row.weight(),StatisticsLedger.MAX_DETAIL);
                history.add(row);
            }
            if(in.available()!=0)throw new IOException("statistics trailing data");
            return new Book(schema,account,revision,totals,days,history,boundary);
        } catch(RuntimeException e) {
            throw new IOException("invalid statistics file",e);
        }
    }

    private static String string(DataInputStream in,int max) throws IOException {
        String text=in.readUTF();
        bounded(text.length(),max);
        return text;
    }
    private static int bounded(int n,int max) throws IOException {
        if(n<0 || n>max)throw new IOException("statistics limit");
        return n;
    }
    private static long nonnegative(DataInputStream in) throws IOException {
        long value=in.readLong();
        if(value<0)throw new IOException("statistics negative counter");
        return value;
    }
    private static double measured(DataInputStream in,boolean allowNaN) throws IOException {
        double value=in.readDouble();
        if(allowNaN && Double.isNaN(value))return value;
        if(!Double.isFinite(value)||value<0)throw new IOException("statistics invalid measurement");
        return value;
    }
    private static void writeSide(DataOutputStream out,Side s) throws IOException {
        out.writeLong(s.hits());out.writeDouble(s.rangeSum());out.writeLong(s.rangeCount());
        out.writeDouble(s.damage());out.writeLong(s.maxCombo());out.writeLong(s.totems());
        out.writeBoolean(s.estimatedRange());out.writeBoolean(s.estimatedDamage());
    }
    private static Side readSide(DataInputStream in) throws IOException {
        return new Side(nonnegative(in),measured(in,false),nonnegative(in),measured(in,true),
                nonnegative(in),nonnegative(in),in.readBoolean(),in.readBoolean());
    }
    private static void writeCounts(DataOutputStream out,Counts v) throws IOException {
        out.writeLong(v.kills());out.writeLong(v.deaths());out.writeLong(v.wins());out.writeLong(v.losses());
        out.writeLong(v.unknown());out.writeLong(v.bestStreak());out.writeLong(v.hits());
        out.writeDouble(v.rangeSum());out.writeLong(v.rangeCount());out.writeDouble(v.damage());
        out.writeLong(v.damageSamples());out.writeLong(v.totems());out.writeLong(v.fightMillis());
        out.writeLong(v.fightCount());out.writeLong(v.manualClicks());out.writeLong(v.manualHits());
        out.writeLong(v.noMiss());out.writeLong(v.fullCharge());out.writeLong(v.both());
        out.writeDouble(v.receivedDamage());out.writeLong(v.receivedDamageSamples());
        out.writeLong(v.receivedHits());out.writeLong(v.enemyTotems());out.writeLong(v.manualMisses());
    }
    private static Counts readCounts(DataInputStream in) throws IOException {
        return new Counts(nonnegative(in),nonnegative(in),nonnegative(in),nonnegative(in),
                nonnegative(in),nonnegative(in),nonnegative(in),measured(in,false),nonnegative(in),
                measured(in,false),nonnegative(in),nonnegative(in),nonnegative(in),nonnegative(in),
                nonnegative(in),nonnegative(in),nonnegative(in),nonnegative(in),nonnegative(in),
                measured(in,false),nonnegative(in),nonnegative(in),nonnegative(in),nonnegative(in));
    }
}
