package com.he.cheatclient.gallery;

import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

/** One instance per active game directory. All published values are immutable; no image IO on the UI. */
public final class GalleryLibrary implements AutoCloseable {
    public record FightLink(UUID account,String server,UUID fightId) {
        public FightLink { Objects.requireNonNull(account); Objects.requireNonNull(fightId); Objects.requireNonNull(server);
            if(server.length()>1024)throw new IllegalArgumentException("server"); }
    }
    public record Entry(UUID id,String name,long bytes,long modified,int width,int height,String stamp,boolean favorite,FightLink fight) {}
    public record Snapshot(List<Entry> entries,boolean loading,String error,long version) {
        public Snapshot { entries=List.copyOf(entries); }
    }
    private record Published(Snapshot snapshot,Map<UUID,Entry> ids) {}
    private record Mark(String stamp,UUID id,boolean favorite,FightLink fight) {}
    private record Cached(String signature, Entry entry) {}
    private record Content(String signature,byte[] data,String stamp,long modified,GalleryFiles.FileIdentity identity) {}
    private static final int INDEX_LIMIT=24_000,META_LIMIT=8*1024*1024;
    private static final String METADATA=".cheatclient-gallery-v1",BACKUP=METADATA+".bak",INTENT=METADATA+".move";
    private static final int MOVE_MAGIC=0x474d5631;
    private record Pending(String source,String destination,String identity,String oldName,Mark intended,long bytes) {}
    private static final Comparator<Entry> ORDER=Comparator.comparingLong(Entry::modified).reversed().thenComparing(Entry::name);
    private final Path game,root;
    private volatile Thread writerThread;
    private final ThreadPoolExecutor io=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(64),r->{
        Thread t=new Thread(r,"Screenshot Gallery index");t.setDaemon(true);writerThread=t;return t;}){
            @Override protected void terminated(){finishClose();}
        };
    // A slow first scan never queues F2, favorite, or file commands behind the entire library.
    private final ThreadPoolExecutor scanner=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),r->{
        Thread t=new Thread(r,"Screenshot Gallery scan");t.setDaemon(true);return t;});
    private volatile long mutation;
    private final AtomicBoolean scanning=new AtomicBoolean(),dirty=new AtomicBoolean();
    private final Object disk=new Object(); // IO workers only; reads of the published snapshot never acquire it
    private volatile Published published=new Published(new Snapshot(List.of(),true,"",0),Map.of());
    private volatile boolean closing,closed;
    private volatile long nextPoll;
    private final AtomicBoolean verifyOnOpen=new AtomicBoolean();
    private volatile WatchService watch;private WatchKey watchKey;private int scrubCursor;
    private final Set<String> invalidated=ConcurrentHashMap.newKeySet();
    private final Set<Reply> pendingSaves=ConcurrentHashMap.newKeySet();
    private final class Reply{
        final Consumer<Entry> consumer;Reply(Consumer<Entry> c){consumer=c;}
        void accept(Entry e){if(pendingSaves.remove(this))consumer.accept(e);}
    }
    private Map<String,Cached> cache=new HashMap<>();
    private volatile Map<String,Mark> marks=Map.of();
    private volatile Map<UUID,Long> newShots=Map.of();
    public GalleryLibrary(Path gameDir){game=Objects.requireNonNull(gameDir).toAbsolutePath().normalize();root=game.resolve("screenshots");io.allowCoreThreadTimeOut(true);scanner.allowCoreThreadTimeOut(true);}
    public Path root(){return root;}
    public Snapshot snapshot(){return published.snapshot();}
    public Entry find(UUID id){return id==null?null:published.ids().get(id);}
    public boolean current(Entry e){Entry now=e==null?null:find(e.id());return now!=null&&now.name().equals(e.name())&&now.stamp().equals(e.stamp());}
    public boolean isNew(Entry e){return e!=null&&newShots.getOrDefault(e.id(),0L)>System.currentTimeMillis();}
    public void poll(){long now=System.nanoTime();if(now-nextPoll>=0){nextPoll=now+TimeUnit.SECONDS.toNanos(3);if(!scanning.get())requestScan(false);}}
    public void refresh(){requestScan(true);}
    private void requestScan(boolean opening){if(closing)return;if(opening)verifyOnOpen.set(true);dirty.set(true);if(!scanning.compareAndSet(false,true))return;
        try{scanner.execute(()->{try{do{dirty.set(false);scan();}while(dirty.get()&&!closing);}finally{scanning.set(false);if(dirty.get()&&!closing)requestScan(false);}});}
        catch(RejectedExecutionException ex){scanning.set(false);}}
    private boolean enqueue(Runnable r){if(closing)return false;try{io.execute(r);return true;}catch(RejectedExecutionException ex){return false;}}
    private void failure(String message){synchronized(this){if(closed)return;Published p=published;published=new Published(new Snapshot(p.snapshot.entries(),false,message,p.snapshot.version()+1),p.ids);}}
    private void publish(Collection<Entry> values, boolean loading,String error){
        List<Entry> list=new ArrayList<>(values);list.sort(ORDER);
        synchronized(this){Published old=published;if(closed)return;
            if(old.snapshot.loading()==loading&&old.snapshot.error().equals(error)&&list.equals(old.snapshot.entries()))return;
            Map<UUID,Entry> ids=new HashMap<>();for(Entry e:list)ids.put(e.id,e);
            published=new Published(new Snapshot(list,loading,error,old.snapshot.version()+1),Map.copyOf(ids));
        }
    }
    private static boolean photoName(String name){String n=name.toLowerCase(Locale.ROOT);return n.endsWith(".png")||n.endsWith(".jpg")||n.endsWith(".jpeg")||n.endsWith(".webp");}
    private boolean directory(boolean create)throws IOException{
        GalleryFiles.local(game);Path parent=game.toRealPath();
        if(!Files.exists(root,NOFOLLOW_LINKS)){if(!create)return false;
            try{Files.createDirectory(root);}catch(FileAlreadyExistsException ignored){}}
        BasicFileAttributes a=GalleryFiles.attr(root,true);
        if(!a.isDirectory()||a.isSymbolicLink()||a.isOther()||!root.toRealPath().equals(parent.resolve("screenshots")))
            throw new IOException("Недопустимый каталог снимков");return true;
    }
    private Path child(String name)throws IOException{
        if(name==null||name.isBlank()||name.length()>255||name.indexOf('/')>=0||name.indexOf('\\')>=0||name.indexOf(':')>=0||!photoName(name))throw new IOException("Недопустимое имя снимка");
        Path p=root.resolve(name).normalize();if(!root.equals(p.getParent()))throw new IOException("За пределами галереи");return p;
    }
    private Path path(Path actual)throws IOException{Path p=actual.toAbsolutePath().normalize();if(!root.equals(p.getParent())||!child(p.getFileName().toString()).equals(p))throw new IOException("За пределами галереи");return p;}
    private BasicFileAttributes attrs(Path p)throws IOException{
        BasicFileAttributes a=Files.readAttributes(p,BasicFileAttributes.class,NOFOLLOW_LINKS);
        if(!a.isRegularFile()||a.isOther()||a.isSymbolicLink()||a.size()<12||a.size()>GalleryImage.MAX_BYTES||!p.toRealPath().getParent().equals(root.toRealPath()))throw new IOException("Неподходящий файл");
        return a;
    }
    private static String signature(BasicFileAttributes a){return a.size()+"|"+a.creationTime()+"|"+a.lastModifiedTime()+"|"+String.valueOf(a.fileKey());}
    private static MessageDigest sha(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException ex){throw new AssertionError(ex);}}
    private static String digest(byte[] d){return HexFormat.of().formatHex(sha().digest(d));}
    private static String versionStamp(String sha256,BasicFileAttributes actual,GalleryFiles.FileIdentity nativeId){
        // NTFS BasicFileAttributes.fileKey() can be null; content and restored timestamps alone are not identity.
        return sha256+"."+digest(("checked-file-v2|"+signature(actual)+"|"+nativeId.key()).getBytes(StandardCharsets.UTF_8));
    }
    private static byte[] readExact(Path p,int size)throws IOException{
        try(var in=Files.newInputStream(p,READ,NOFOLLOW_LINKS)){byte[] d=in.readNBytes(size);
            if(d.length!=size||in.read()!=-1)throw new IOException("Файл изменился");return d;}
    }
    private Content content(Path p)throws IOException{if(!directory(false))throw new NoSuchFileException(p.toString());
        BasicFileAttributes a=attrs(p);String s=signature(a);GalleryFiles.ReadImage read=GalleryFiles.readImage(p);byte[] d=read.data();
        if(!directory(false)||!signature(read.attrs()).equals(s)||!signature(attrs(p)).equals(s))throw new IOException("Файл изменился");
        return new Content(s,d,versionStamp(digest(d),read.attrs(),read.identity()),read.attrs().lastModifiedTime().toMillis(),read.identity());}
    /** Full bytes verified against the version captured on screen. Never decode by path afterwards. */
    public byte[] read(Entry expected)throws IOException{if(!current(expected))throw new IOException("Снимок устарел");
        Content c=content(child(expected.name()));if(!current(expected)||!expected.stamp().equals(c.stamp)){invalidated.add(expected.name());requestScan(false);throw new IOException("Снимок изменён");}return c.data;}
    public Path checkedPath(Entry e)throws IOException{read(e);return child(e.name());}
    private Entry build(String name,Content c)throws IOException{
        GalleryImage.Info pixels=GalleryImage.inspect(c.data);String fmt=GalleryImage.format(c.data);String n=name.toLowerCase(Locale.ROOT);
        if(!(n.endsWith("."+fmt)||(fmt.equals("jpeg")&&n.endsWith(".jpg"))))throw new IOException("Формат файла отличается");
        Mark m=marks.get(name);if(m!=null&&!m.stamp.equals(c.stamp))m=null;
        UUID id=m==null?UUID.nameUUIDFromBytes((game+"\0"+name+"\0"+c.stamp).getBytes(StandardCharsets.UTF_8)):m.id;
        return new Entry(id,name,c.data.length,c.modified,pixels.width(),pixels.height(),c.stamp,m!=null&&m.favorite,m==null?null:m.fight);
    }
    private Entry marked(Entry e){Mark m=marks.get(e.name());if(m!=null&&m.stamp.equals(e.stamp()))
        return new Entry(m.id,e.name(),e.bytes(),e.modified(),e.width(),e.height(),e.stamp(),m.favorite,m.fight);
        UUID id=UUID.nameUUIDFromBytes((game+"\0"+e.name()+"\0"+e.stamp()).getBytes(StandardCharsets.UTF_8));
        return new Entry(id,e.name(),e.bytes(),e.modified(),e.width(),e.height(),e.stamp(),false,null);
    }
    private void changes(){
        // Directory watcher carries names, not identity. Everything still goes through no-follow + hash.
        try{
            synchronized(this){if(closing)return;if(watch==null)watch=root.getFileSystem().newWatchService();}
            WatchKey key;
            while((key=watch.poll())!=null){for(WatchEvent<?> ev:key.pollEvents()){
                if(ev.kind()==StandardWatchEventKinds.OVERFLOW){cache.clear();continue;}
                if(ev.context() instanceof Path n)cache.remove(n.toString());
            }if(!key.reset())watchKey=null;}
            if(watchKey==null){cache.clear();watchKey=root.register(watch,StandardWatchEventKinds.ENTRY_CREATE,StandardWatchEventKinds.ENTRY_DELETE,StandardWatchEventKinds.ENTRY_MODIFY);}
        }catch(IOException|UnsupportedOperationException|ClosedWatchServiceException ignored){}
        invalidated.removeIf(name->{cache.remove(name);return true;});
    }
    private void publishScan(Collection<Entry> values,boolean loading,String error){
        synchronized(this){if(!closing)publish(values,loading,error);}
    }
    private void scan(){
        long epoch=-1;final Map<String,Cached> warm;final Set<String> scrub=new HashSet<>();
        final boolean verify;String warning;
        try{synchronized(disk){if(closing)return;
            if(!directory(false)){cache.clear();marks=Map.of();publishScan(List.of(),false,"");return;}
            changes();verify=verifyOnOpen.getAndSet(false);
            // Bound periodic content scrubbing even on filesystems that lose WatchService events.
            // Verify every wholly new file; explicit refresh also rechecks all existing marked associations.
            List<String> names=new ArrayList<>(cache.keySet());Collections.sort(names);
            if(!names.isEmpty()){long budget=0;for(int probes=0;probes<Math.min(8,names.size())&&budget<8*1024*1024;probes++){
                String name=names.get(Math.floorMod(scrubCursor++,names.size()));scrub.add(name);
                Cached c=cache.get(name);if(c.entry!=null)budget+=c.entry.bytes();}}
            String recovery=recoverPending();
            warning=loadMarks();if(!recovery.isEmpty())warning=append(warning,recovery);
            epoch=mutation;warm=Map.copyOf(cache);
            }
            Map<String,Cached> next=new HashMap<>();List<Entry> list=new ArrayList<>();
            int visited=0,bad=0;boolean limited=false;
            try(DirectoryStream<Path> ds=Files.newDirectoryStream(root)){for(Path p:ds){
                if(closing||Thread.currentThread().isInterrupted())return;
                if(epoch!=mutation){dirty.set(true);return;}
                String name=p.getFileName().toString();if(!photoName(name))continue;
                if(++visited>INDEX_LIMIT){limited=true;break;}
                try{p=child(name);BasicFileAttributes a=attrs(p);String sig=signature(a);Cached old=warm.get(name);Entry e;
                    if(old!=null&&sig.equals(old.signature)&&!scrub.contains(name)&&!(verify&&marks.containsKey(name))){if(old.entry==null){next.put(name,old);bad++;continue;}e=marked(old.entry);}
                    else {Content c=content(p);try{e=build(name,c);}catch(IOException|RuntimeException ex){next.put(name,new Cached(c.signature,null));bad++;continue;}sig=c.signature;}
                    next.put(name,new Cached(sig,e));list.add(e);
                }catch(IOException|RuntimeException ex){bad++;}
                if(published.snapshot.loading()&&(list.size()==1||list.size()==16||(list.size()>0&&list.size()%256==0))){
                    synchronized(disk){if(epoch!=mutation){dirty.set(true);return;}
                        // A just-saved file is visible immediately, even during a cold directory scan.
                        Map<String,Entry> partial=new HashMap<>();for(Entry e:published.snapshot.entries())partial.put(e.name,e);
                        for(Entry e:list)partial.put(e.name,e);publishScan(partial.values(),true,warning);}}

            }}
            synchronized(disk){if(epoch!=mutation){dirty.set(true);return;}cache=next;
            if(limited)warning=append(warning,"Показаны только первые "+INDEX_LIMIT+" файлов");
            if(bad>0)warning=append(warning,"Пропущено недоступных файлов: "+bad);
            publishScan(list,false,warning);}
        }catch(IOException|DirectoryIteratorException|SecurityException ex){synchronized(disk){
            if(closing)return;
            if(epoch>=0&&epoch!=mutation){dirty.set(true);return;}
            cache.clear();
            publishScan(published.snapshot.entries(),false,"Не удалось обновить каталог снимков");
        }}
    }
    private static String append(String a,String b){return a.isEmpty()?b:a+" · "+b;}
    private void updateEntry(Entry previous,Entry next){mutation++;
        List<Entry> entries=new ArrayList<>(published.snapshot.entries());entries.removeIf(e->e.id.equals(next.id)||e.name.equals(next.name)||(previous!=null&&e.id.equals(previous.id)));
        if(previous!=null)cache.remove(previous.name);cache.remove(next.name);entries.add(next);
        publish(entries,published.snapshot.loading(),published.snapshot.error());
    }
    public void favorites(List<Entry> frozen,boolean value){
        List<Entry> tokens=List.copyOf(frozen);if(tokens.isEmpty())return;
        if(!enqueue(()->{synchronized(disk){try{
            Map<UUID,Entry> ok=new HashMap<>();
            for(Entry e:tokens){if(closed)return;try{read(e);ok.put(e.id,e);}catch(IOException ignored){}}
            if(!ok.isEmpty()){writeMarks(map->{for(Entry e:ok.values()){Mark m=map.get(e.name);
                FightLink f=m!=null&&m.stamp.equals(e.stamp)?m.fight:e.fight;
                map.put(e.name,new Mark(e.stamp,e.id,value,f));}});}
            mutation++;List<Entry> rows=published.snapshot.entries().stream().map(this::marked).toList();
            publish(rows,published.snapshot.loading(),ok.size()==tokens.size()?published.snapshot.error():"Некоторые снимки изменились");
        }catch(IOException ex){failure("Не удалось сохранить избранное");}}}))failure("Очередь галереи занята");
    }
    public void favorite(Entry e,boolean value){if(!enqueue(()->{synchronized(disk){try{mutate(e,value,null,false);}catch(IOException ex){failure("Не удалось сохранить избранное");}}}))failure("Очередь галереи занята");}
    public void attach(Entry e,FightLink link){if(!enqueue(()->{synchronized(disk){try{mutate(e,false,link,true);}catch(IOException ex){failure("Не удалось сохранить связь с боем");}}}))failure("Очередь галереи занята");}
    private Entry mutate(Entry e,boolean value,FightLink link,boolean isFight)throws IOException{
        read(e);Entry[] out=new Entry[1];writeMarks(map->{Entry latest=find(e.id);
            Mark m=map.get(e.name);boolean matched=m!=null&&m.stamp.equals(e.stamp);
            boolean fav=isFight?(matched?m.favorite:latest.favorite):value;
            FightLink fight=isFight?link:(matched?m.fight:latest.fight);
            out[0]=new Entry(e.id,e.name,e.bytes,e.modified,e.width,e.height,e.stamp,fav,fight);
            map.put(e.name,new Mark(e.stamp,e.id,fav,fight));
        });updateEntry(e,out[0]);return out[0];
    }
    /** File move and metadata commit share a lock. A commit failure requests a checked reverse move. */
    void relocate(Entry expected,Path source,Path destination,GalleryFiles.TransactionMove move)throws IOException{
        Objects.requireNonNull(expected);Objects.requireNonNull(move);
        synchronized(disk){
            if(closing)throw new IOException("Галерея закрыта");
            Path p=path(destination);String name=p.getFileName().toString();
            String from=root.relativize(Objects.requireNonNull(source).toAbsolutePath().normalize()).toString().replace('\\','/');
            if(!intentSource(from).equals(source)||source.equals(p))throw new IOException("Недопустимый путь перемещения");
            withMetadata((target,map,warning)->{
                if(Files.exists(root.resolve(INTENT),NOFOLLOW_LINKS))throw new IOException("Сначала требуется проверить незавершённое перемещение");
                Mark prior=map.get(expected.name);
                boolean marked=prior!=null&&prior.id.equals(expected.id)&&prior.stamp.equals(expected.stamp);
                if(marked)map.remove(expected.name);
                if(map.values().stream().anyMatch(m->m.id.equals(expected.id)))throw new IOException("Идентификатор снимка уже используется");
                // Check index capacity and reserve a backup before altering any image.
                Mark intended=new Mark(expected.stamp,expected.id,marked?prior.favorite:expected.favorite,marked?prior.fight:expected.fight);
                map.put(name,intended);encodeMeta(map);backup(target,warning);
                // Discard any scan that could observe the temporary gap between original and moved name.
                mutation++;
                Entry result;
                Pending[] pending=new Pending[1];
                final GalleryFiles.MoveLease leased;
                try{leased=move.move(identity->{
                    if(identity==null||!identity.key().matches("[0-9a-f]{48}"))throw new IOException("Не удалось проверить точный идентификатор снимка");
                    Pending row=new Pending(from,name,identity.key(),expected.name,intended,expected.bytes);
                    GalleryFiles.writeNew(root.resolve(INTENT),encodePending(row));pending[0]=row;
                });}catch(IOException|RuntimeException ex){
                    retireIntent(pending[0]);throw ex;
                }
                try(var lease=leased){
                try{
                    Content c=content(p);
                    if(!expected.stamp.regionMatches(0,c.stamp,0,65)||expected.bytes!=c.data.length)throw new IOException("Восстановлен другой снимок");
                    GalleryImage.Info pixels=GalleryImage.inspect(c.data);
                    map.put(name,new Mark(c.stamp,expected.id,intended.favorite,intended.fight));
                    atomicWrite(target,encodeMeta(map));
                    result=new Entry(expected.id,name,c.data.length,c.modified,pixels.width(),pixels.height(),c.stamp,intended.favorite,intended.fight);
                }catch(IOException|RuntimeException ex){

                    boolean interrupted=Thread.interrupted();
                    try{lease.rollback();retireIntent(pending[0]);}catch(IOException|RuntimeException stillPresent){
                        IOException combined=new IOException("Индекс не сохранён; снимок оставлен без перезаписи: "+name,ex);
                        combined.addSuppressed(stillPresent);requestScan(true);throw combined;
                    }finally{if(interrupted)Thread.currentThread().interrupt();}
                    requestScan(true);throw new IOException("Индекс не сохранён; исходный снимок восстановлен",ex);
                }}
                marks=map;retireIntent(pending[0]);updateEntry(expected,result);
            });
        }
    }
    /** Consumer is invoked off-thread, with null on failure. Path comes from this save's callback, not a time lookup. */
    public void saved(Path saved,FightLink link,Consumer<Entry> callback){saved(saved,link,null,null,callback);}
    public void saved(Path saved,FightLink link,String expectedContentSha,Consumer<Entry> callback){saved(saved,link,expectedContentSha,null,callback);}
    public void saved(Path saved,FightLink link,String expectedContentSha,String expectedStamp,Consumer<Entry> callback){
        savedChecked(saved,link,expectedContentSha,expectedStamp,null,callback);
    }
    void savedExact(Path saved,FightLink link,String expectedContentSha,GalleryFiles.FileIdentity expectedIdentity,Consumer<Entry> callback){
        savedChecked(saved,link,expectedContentSha,null,Objects.requireNonNull(expectedIdentity),callback);
    }
    private void savedChecked(Path saved,FightLink link,String expectedContentSha,String expectedStamp,GalleryFiles.FileIdentity expectedIdentity,Consumer<Entry> callback){Reply reply=new Reply(Objects.requireNonNull(callback));pendingSaves.add(reply);
        if(!enqueue(()->{Entry result=null;synchronized(disk){try{Path p=path(saved);if(!directory(false))throw new FileNotFoundException();loadMarks();
            Content c=content(p);
            if(expectedContentSha!=null&&(expectedContentSha.length()!=64||!c.stamp.startsWith(expectedContentSha+".")))throw new IOException("Сохранённый файл подменён");
            if((expectedStamp!=null&&!expectedStamp.equals(c.stamp))||(expectedIdentity!=null&&!expectedIdentity.equals(c.identity)))throw new IOException("Сохранённый файл заменён");
            Entry e=build(p.getFileName().toString(),c);updateEntry(null,e);result=e;
            if(link!=null)try{result=mutate(e,false,link,true);}catch(IOException ex){read(e);failure("Снимок сохранён без связи с боем");}
            long now=System.currentTimeMillis();Map<UUID,Long> recent=new LinkedHashMap<>();
            newShots.forEach((k,v)->{if(v>now&&recent.size()<127)recent.put(k,v);});recent.put(result.id,now+300_000);newShots=Map.copyOf(recent);
        }catch(IOException|RuntimeException ex){result=null;failure("Не удалось добавить снимок");}}
        reply.accept(result);}))reply.accept(null);
    }
    private Path intentSource(String src)throws IOException{
        if(src.matches("\\.gallery-trash/[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}/image\\.(?:png|jpe?g|webp)")){
            String[] parts=src.split("/");return root.resolve(parts[0]).resolve(parts[1]).resolve(parts[2]);
        }
        GalleryFiles.name(src);return child(src);
    }
    private byte[] encodePending(Pending p)throws IOException{
        var buf=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(buf)){
            out.writeInt(MOVE_MAGIC);out.writeUTF(p.source);out.writeUTF(p.destination);out.writeUTF(p.identity);out.writeUTF(p.oldName);
            Mark m=p.intended;out.writeUTF(m.stamp);uuid(out,m.id);out.writeBoolean(m.favorite);out.writeBoolean(m.fight!=null);
            if(m.fight!=null){uuid(out,m.fight.account);out.writeUTF(m.fight.server);uuid(out,m.fight.fightId);}
            out.writeLong(p.bytes);out.write(sha().digest(buf.toByteArray()));
        }return buf.toByteArray();
    }
    private Pending readPending()throws IOException{
        Path file=root.resolve(INTENT);
        byte[] all=metaBytes(file);int n=all.length-32;
        if(all.length>8_192||!MessageDigest.isEqual(Arrays.copyOfRange(all,n,all.length),sha().digest(Arrays.copyOf(all,n))))throw new IOException("Запись перемещения повреждена");
        try(var in=new DataInputStream(new ByteArrayInputStream(all,0,n))){
            if(in.readInt()!=MOVE_MAGIC)throw new IOException("Запись перемещения повреждена");
            String source=in.readUTF(),destination=in.readUTF(),identity=in.readUTF(),oldName=in.readUTF(),stamp=in.readUTF();
            intentSource(source);child(GalleryFiles.name(destination));child(GalleryFiles.name(oldName));
            if(!identity.matches("[0-9a-f]{48}")||!stamp.matches("[0-9a-f]{64}\\.[0-9a-f]{64}"))throw new IOException("Запись перемещения повреждена");
            UUID id=uuid(in);boolean fav=in.readBoolean();FightLink f=in.readBoolean()?new FightLink(uuid(in),in.readUTF(),uuid(in)):null;
            long bytes=in.readLong();
            if(bytes<12||bytes>GalleryImage.MAX_BYTES||in.available()!=0)throw new IOException("Запись перемещения повреждена");
            return new Pending(source,destination,identity,oldName,new Mark(stamp,id,fav,f),bytes);
        }catch(IllegalArgumentException ex){throw new IOException("Запись перемещения повреждена",ex);}
    }
    private void retireIntent(Pending p){
        if(p==null)return;
        try{if(readPending().equals(p))Files.deleteIfExists(root.resolve(INTENT));}
        catch(IOException ignored){/* Retain the recovery record if unavailable. */}
    }
    private String recoverPending(){
        if(!Files.exists(root.resolve(INTENT),NOFOLLOW_LINKS))return "";
        final String[] outcome={"Не удалось подтвердить незавершённое перемещение; снимки не изменены"};
        try{withMetadata((target,map,warning)->{
            // The previous writer may have finished while waiting for the lock.
            if(!Files.exists(root.resolve(INTENT),NOFOLLOW_LINKS)){outcome[0]="";return;}
            Pending p=readPending();Path dst=child(p.destination),src=intentSource(p.source);
            GalleryFiles.FileIdentity id=new GalleryFiles.FileIdentity(p.identity);
            boolean[] matched={false};
            try{GalleryFiles.withIdentity(dst,id,()->{
                Content c=content(dst);
                if(c.data.length!=p.bytes||!p.intended.stamp.regionMatches(0,c.stamp,0,65))throw new IOException("Содержимое перемещения изменено");
                matched[0]=true;
                Mark prior=map.get(p.oldName),existing=map.get(p.destination);
                if(existing!=null&&existing.id.equals(p.intended.id)&&existing.stamp.equals(c.stamp)){retireIntent(p);outcome[0]="";return;}
                boolean original=prior!=null&&prior.id.equals(p.intended.id)&&prior.stamp.equals(p.intended.stamp);
                if(original)map.remove(p.oldName);
                if(map.values().stream().anyMatch(m->m.id.equals(p.intended.id)))throw new IOException("Идентификатор снимка уже используется");
                map.put(p.destination,new Mark(c.stamp,p.intended.id,original?prior.favorite:p.intended.favorite,original?prior.fight:p.intended.fight));
                backup(target,warning);atomicWrite(target,encodeMeta(map));marks=map;mutation++;cache.clear();
                retireIntent(p);outcome[0]="";
            });}catch(IOException ignored){}
            if(!matched[0]){
                // If the original is still pinned at its recorded path, a failed move never applied.
                // Otherwise keep the intent and all images untouched rather than guessing by name/time.
                try{GalleryFiles.withIdentity(src,id,()->{
                    var bytes=GalleryFiles.read(src);
                    if(bytes.length!=p.bytes||!digest(bytes).equals(p.intended.stamp.substring(0,64)))throw new IOException("Исходный снимок изменён");
                    retireIntent(p);outcome[0]="";
                });}catch(IOException ignored){}
            }
        });}catch(IOException ignored){}
        return outcome[0];
    }
    private static final int MAGIC=0x47414c31;
    private byte[] metaBytes(Path p)throws IOException{
        var a=Files.readAttributes(p,BasicFileAttributes.class,NOFOLLOW_LINKS);
        if(!a.isRegularFile()||a.isOther()||a.isSymbolicLink()||a.size()>META_LIMIT||a.size()<40||!p.toRealPath().getParent().equals(root.toRealPath()))throw new IOException("Индекс повреждён");
        try(var guard=new GalleryFiles.Guards(root)){GalleryFiles.ensureSingle(p); return readExact(p,(int)a.size());}
    }
    private Map<String,Mark> decodeMeta(byte[] all)throws IOException{
        int len=all.length-32;if(len<8||!MessageDigest.isEqual(Arrays.copyOfRange(all,len,all.length),sha().digest(Arrays.copyOf(all,len))))throw new IOException("Индекс повреждён");
        Map<String,Mark> map=new HashMap<>();Set<UUID> ids=new HashSet<>();
        try(var in=new DataInputStream(new ByteArrayInputStream(all,0,len))){int magic=in.readInt(),count=in.readInt();if(magic!=MAGIC||count<0||count>INDEX_LIMIT)throw new IOException("Индекс повреждён");
            for(int i=0;i<count;i++){String name=in.readUTF();child(name);String stamp=in.readUTF();UUID id=uuid(in);boolean fav=in.readBoolean();
                FightLink f=in.readBoolean()?new FightLink(uuid(in),in.readUTF(),uuid(in)):null;
                if(!stamp.matches("[0-9a-f]{64}\\.[0-9a-f]{64}")||!ids.add(id)||map.put(name,new Mark(stamp,id,fav,f))!=null)throw new IOException("Индекс повреждён");
            }if(in.available()!=0)throw new IOException("Индекс повреждён");
        }catch(IllegalArgumentException ex){throw new IOException("Индекс повреждён",ex);}return map;
    }
    private static UUID uuid(DataInputStream in)throws IOException{return new UUID(in.readLong(),in.readLong());}
    private static void uuid(DataOutputStream out,UUID v)throws IOException{out.writeLong(v.getMostSignificantBits());out.writeLong(v.getLeastSignificantBits());}
    private byte[] encodeMeta(Map<String,Mark> map)throws IOException{
        if(map.size()>INDEX_LIMIT)throw new IOException("Индекс заполнен");var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){out.writeInt(MAGIC);out.writeInt(map.size());
            for(var kv:map.entrySet()){Mark m=kv.getValue();out.writeUTF(kv.getKey());out.writeUTF(m.stamp);uuid(out,m.id);out.writeBoolean(m.favorite);out.writeBoolean(m.fight!=null);
                if(m.fight!=null){uuid(out,m.fight.account);out.writeUTF(m.fight.server);uuid(out,m.fight.fightId);}if(bytes.size()+32>META_LIMIT)throw new IOException("Индекс заполнен");}
            out.write(sha().digest(bytes.toByteArray()));
        }return bytes.toByteArray();
    }
    private String loadMarks()throws IOException{Path main=root.resolve(METADATA),backup=root.resolve(BACKUP);
        if(Files.exists(main,NOFOLLOW_LINKS)){try{marks=decodeMeta(metaBytes(main));return "";}catch(IOException ignored){}
            if(Files.exists(backup,NOFOLLOW_LINKS)){try{marks=decodeMeta(metaBytes(backup));return "Индекс восстановлен из резервной копии";}catch(IOException ignored){}}
            marks=Map.of();return "Индекс повреждён; файлы снимков сохранены";
        }if(Files.exists(backup,NOFOLLOW_LINKS)){try{marks=decodeMeta(metaBytes(backup));return "Индекс восстановлен из резервной копии";}catch(IOException ignored){marks=Map.of();return "Индекс повреждён; файлы снимков сохранены";}}
        marks=Map.of();return "";
    }
    @FunctionalInterface
    private interface MetadataEdit { void edit(Path target, Map<String,Mark> changed, String warning) throws IOException; }
    private void withMetadata(MetadataEdit edit)throws IOException{
        directory(true);Path target=root.resolve(METADATA),lock=root.resolve(METADATA+".lock");
        try(var guard=new GalleryFiles.Guards(root);FileChannel c=FileChannel.open(lock,CREATE,WRITE,NOFOLLOW_LINKS)){
            GalleryFiles.ensureSingle(lock,true);
            try(FileLock l=c.tryLock()){
                if(l==null)throw new IOException("Индекс занят");String warning=loadMarks();
                if(warning.startsWith("Индекс повреждён"))throw new IOException(warning);
                edit.edit(target,new HashMap<>(marks),warning);
            }
        }catch(OverlappingFileLockException ex){throw new IOException("Индекс занят",ex);}
    }
    private void backup(Path target,String warning)throws IOException{
        if(!directory(false))throw new IOException("Каталог изменён");
        if(Files.exists(target,NOFOLLOW_LINKS)&&warning.isEmpty())atomicWrite(root.resolve(BACKUP),metaBytes(target));
    }
    private void writeMarks(Consumer<Map<String,Mark>> edit)throws IOException{
        withMetadata((target,changed,warning)->{
            edit.accept(changed);byte[] next=encodeMeta(changed);
            backup(target,warning);atomicWrite(target,next);marks=changed;
        });
    }
    private void atomicWrite(Path target,byte[] bytes)throws IOException{
        Path tmp=Files.createTempFile(root,".gallery-",".tmp");boolean committed=false;
        try{try(var channel=FileChannel.open(tmp,WRITE,NOFOLLOW_LINKS)){java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(bytes);while(b.hasRemaining())channel.write(b);channel.force(true);}
            if(!directory(false))throw new IOException("Каталог изменён");
            if(Files.exists(target,NOFOLLOW_LINKS)&&!Files.isRegularFile(target,NOFOLLOW_LINKS))throw new IOException("Недопустимый индекс");
            Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);committed=true;
        }finally{if(!committed&&directory(false))Files.deleteIfExists(tmp);}
    }
    private void finishClose(){
        closed=true;
        for(Reply r:pendingSaves)try{r.accept(null);}catch(RuntimeException ignored){}
        newShots=Map.of();
    }
    @Override public void close(){
        final WatchService w;
        synchronized(this){closing=true;w=watch;}
        scanner.shutdownNow();
        if(w!=null)try{w.close();}catch(IOException ignored){}
        // Stop accepting jobs but drain accepted metadata writes before the game JVM exits.
        io.shutdown();
        if(Thread.currentThread()==writerThread)return;

        final long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        boolean interrupted=false;
        while(!io.isTerminated()&&until-System.nanoTime()>0){
            try{io.awaitTermination(Math.max(1,until-System.nanoTime()),TimeUnit.NANOSECONDS);}
            catch(InterruptedException ex){interrupted=true;}
        }
        if(!io.isTerminated()){
            io.shutdownNow();
            System.getLogger(GalleryLibrary.class.getName()).log(System.Logger.Level.WARNING,
                    "Gallery shutdown timed out; pending favorites or fight links may not have been saved.");
            finishClose();
        }
        if(interrupted)Thread.currentThread().interrupt();
    }
}
