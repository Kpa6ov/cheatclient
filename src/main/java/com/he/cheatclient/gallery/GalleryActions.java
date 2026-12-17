package com.he.cheatclient.gallery;

import com.sun.jna.*;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.win32.StdCallLibrary;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.awt.Toolkit;
import java.awt.datatransfer.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import com.he.cheatclient.gallery.GalleryLibrary.Entry;

/** Shared by the gallery, viewer and F2 notification. Paths never come from screen text except a validated rename. */
public final class GalleryActions implements AutoCloseable {
    private static final int MAX_BATCH=1024, MAX_COLLISIONS=1000;
    public interface Dialogs {
        List<Path> imports() throws IOException;
        Path save(String suggested) throws IOException;
    }
    @FunctionalInterface public interface Clipboard { void put(BufferedImage image) throws IOException; }
    public record Result(int succeeded, int failed, String message, Undo undo) {}
    private record Removed(Entry entry,Path bin,String digest,GalleryFiles.FileIdentity fileIdentity) {}
    /** An unforgeable in-process consent token. Retaining the manifest/data on disk does not extend UI consent. */
    public static final class Undo {
        private final GalleryActions owner; private final List<Removed> rows;
        private final long start; private final AtomicBoolean claimed=new AtomicBoolean();
        private Undo(GalleryActions owner,List<Removed> rows,long start){this.owner=owner;this.rows=List.copyOf(rows);this.start=start;}
        public int size(){return rows.size();}
        public long remainingNanos(){return Math.max(0L,5_000_000_000L-Math.max(0L,owner.clock.getAsLong()-start));}
    }
    private final GalleryLibrary lib;
    private final Dialogs dialogs;
    private final Clipboard clipboard;
    private final java.util.function.LongSupplier clock;
    private final ThreadPoolExecutor worker;
    private final AtomicBoolean closed=new AtomicBoolean();
    private final Object lifecycle=new Object();
    private boolean committing;
    private volatile Thread workerThread;
    public GalleryActions(GalleryLibrary library){this(library,new Picker(),GalleryActions::systemClipboard);}
    public GalleryActions(GalleryLibrary library, Dialogs dialogs,Clipboard clipboard){this(library,dialogs,clipboard,System::nanoTime);}
    GalleryActions(GalleryLibrary library, Dialogs dialogs,Clipboard clipboard,java.util.function.LongSupplier clock){
        this.lib=Objects.requireNonNull(library);this.dialogs=Objects.requireNonNull(dialogs);this.clipboard=Objects.requireNonNull(clipboard);this.clock=clock;
        worker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(8),
                r->{Thread t=new Thread(r,"Screenshot Gallery: локальные операции");t.setDaemon(true);workerThread=t;return t;});
    }
    private static Result ok(String m){return new Result(1,0,m,null);}
    private static Result cancelled(){return new Result(0,0,"Отменено",null);}
    private static Result fail(String message){return new Result(0,1,message,null);}
    private static String explain(Throwable ex){
        if(ex instanceof FileAlreadyExistsException) return "Файл с таким именем уже существует";
        if(ex instanceof NoSuchFileException) return "Файл не найден";
        if(ex instanceof AccessDeniedException) return "Доступ к файлу запрещён";
        String s=ex.getMessage();
        return ex instanceof IOException && s!=null && !s.isBlank() && !(ex instanceof FileSystemException)
                ? s : "Не удалось выполнить локальную операцию";
    }
    private final class Job implements Runnable {
        final CompletableFuture<Result> out=new CompletableFuture<>(); final Callable<Result> op;
        Job(Callable<Result> op){this.op=op;}
        public void run(){try { alive();out.complete(op.call()); } catch(Exception|LinkageError ex){out.complete(fail(explain(ex)));}}
    }
    private void alive() throws IOException {if(closed.get()||Thread.currentThread().isInterrupted())throw GalleryFiles.deny("Галерея закрыта");}
    private CompletableFuture<Result> submit(Callable<Result> op){Job job=new Job(op);
        try{worker.execute(job);}catch(RejectedExecutionException ex){job.out.complete(fail("Очередь операций занята или закрыта"));}return job.out;
    }
    @FunctionalInterface private interface Commit<T>{T run()throws IOException;}
    private <T> T commit(Commit<T> op)throws IOException {
        synchronized(lifecycle){alive();committing=true;}
        try{return op.run();}finally{synchronized(lifecycle){committing=false;}}
    }
    @Override public void close(){
        boolean wait;
        synchronized(lifecycle){if(!closed.compareAndSet(false,true))return;wait=committing;}
        worker.shutdown();
        var pending=new ArrayList<Runnable>();worker.getQueue().drainTo(pending);
        for(Runnable r:pending) if(r instanceof GalleryActions.Job j)j.out.complete(cancelled());
        if(Thread.currentThread()==workerThread)return;
        if(wait)try{worker.awaitTermination(5,TimeUnit.SECONDS);}
        catch(InterruptedException ex){Thread.currentThread().interrupt();}
        for(Runnable r:worker.shutdownNow())if(r instanceof GalleryActions.Job j)j.out.complete(cancelled());
    }

    private Path source(Entry entry)throws IOException{
        if(entry==null)throw GalleryFiles.deny("Снимок не выбран");
        Path expected=GalleryFiles.child(lib.root(),entry.name()); Path path=lib.checkedPath(entry);
        if(!expected.equals(path))throw GalleryFiles.deny("Снимок изменился");return path;
    }
    private byte[] image(Entry e)throws IOException{
        if(e==null) throw GalleryFiles.deny("Снимок не выбран");
        return lib.read(e); // Includes directory/reparse/link guards and a check of the immutable content token.
    }
    public CompletableFuture<Result> copy(Entry entry){return submit(()->{
        BufferedImage im=GalleryImage.decode(image(entry),GalleryImage.MAX_SIDE);
        commit(()->{clipboard.put(im);return null;}); // AWT retains the image until the clipboard changes.
        return ok("Изображение скопировано");});}
    public CompletableFuture<Result> saveAs(Entry entry){return submit(()->{
        source(entry);String fn=GalleryFiles.name(entry.name());Path dest=dialogs.save(fn);if(dest==null)return cancelled();
        GalleryFiles.local(dest); if(dest.getFileName()==null)throw GalleryFiles.deny("Выберите имя файла");
        String target=dest.getFileName().toString();
        String extension=GalleryFiles.ext(fn);
        if(!target.toLowerCase(Locale.ROOT).endsWith(extension)){
            if(target.contains("."))throw GalleryFiles.deny("Выберите файл с исходным расширением");
            target+=extension;
        }
        GalleryFiles.name(target);dest=dest.resolveSibling(target);byte[] bytes=image(entry);
        Path selected=dest;commit(()->{GalleryFiles.writeNew(selected,bytes);return null;}); return ok("Копия сохранена");});}
    public CompletableFuture<Result> rename(Entry entry,String proposed){return submit(()->{
        Path file=source(entry), dest=GalleryFiles.child(lib.root(),GalleryFiles.renameTo(entry.name(),proposed));
        if(file.toString().equals(dest.toString()))return new Result(0,0,"Имя не изменилось",null);
        alive();
        relocate(entry,file,dest,null,()->source(entry));
        return ok("Снимок переименован");});}
    /** Acquire/commit the metadata lock in GalleryLibrary around one exact native move, with a reverse no-clobber move on failure. */
    private void relocate(Entry entry,Path from,Path to,GalleryFiles.FileIdentity expectedIdentity,GalleryFiles.Verify verify)throws IOException{
        commit(()->{lib.relocate(entry,from,to,before->relocationLease(entry,from,to,expectedIdentity,verify,before));return null;});
    }
    GalleryFiles.MoveLease relocationLease(Entry entry,Path from,Path to,GalleryFiles.FileIdentity expectedIdentity,
                                           GalleryFiles.Verify verify,GalleryFiles.BeforeMove before)throws IOException{
        GalleryFiles.MoveLease lease=GalleryFiles.beginMove(from,to,expectedIdentity,verify,before);
        lease.recoveryHint(()->recordBlockedRollback(entry,from,to,lease.identity()));
        return lease;
    }
    private void recordBlockedRollback(Entry entry,Path from,Path to,GalleryFiles.FileIdentity identity)throws IOException{
        Path root=lib.root(),trash=GalleryFiles.getDir(root,".gallery-trash");
        Properties details=manifest(entry,entry.stamp().substring(0,64));
        details.setProperty("operation","blocked-relocation-rollback");
        details.setProperty("priorName",root.relativize(from).toString());details.setProperty("currentName",root.relativize(to).toString());
        details.setProperty("nativeFileIdentity",identity.key());
        GalleryFiles.writeNew(trash.resolve("relocation-"+UUID.randomUUID()+".properties"),stored(details));
    }
    private static Properties manifest(Entry e,String sha){
        Properties m=new Properties();m.setProperty("schema","1");m.setProperty("id",e.id().toString());
        m.setProperty("name",e.name());m.setProperty("stamp",e.stamp());m.setProperty("size",String.valueOf(e.bytes()));
        m.setProperty("modified",String.valueOf(e.modified()));m.setProperty("favorite",String.valueOf(e.favorite()));m.setProperty("sha256",sha);
        if(e.fight()!=null){m.setProperty("account",e.fight().account().toString());m.setProperty("server",e.fight().server());m.setProperty("fight",e.fight().fightId().toString());}
        return m;
    }
    private static byte[] stored(Properties details)throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();details.store(data,null);return data.toByteArray();
    }
    private static void verifyDigest(Path file,String sha)throws IOException{
        if(!GalleryFiles.digest(GalleryFiles.read(file)).equals(sha))throw GalleryFiles.deny("Снимок изменился");
    }
    private static String batch(String verb,int good,int bad,String why) {
        return verb+": "+good+(bad==0?"":"; ошибок: "+bad+(why==null?"":" ("+why+")"));
    }
    public CompletableFuture<Result> importImages(){return submit(()->{
        List<Path> files=dialogs.imports();if(files==null||files.isEmpty())return cancelled();
        if(files.size()>MAX_BATCH)throw GalleryFiles.deny("Слишком много файлов");
        int good=0,bad=0;String why=null;
        for(Path from:files){try{
            alive();GalleryFiles.local(from);String fn=GalleryFiles.name(from.getFileName().toString());
            String ext=GalleryFiles.ext(fn);byte[] data=GalleryFiles.read(from);String format=GalleryImage.format(data);
            if(!ext.equals("."+format) && !(format.equals("jpeg")&&ext.equals(".jpg")))throw GalleryFiles.deny("Расширение не соответствует формату изображения");
            GalleryImage.decode(data,GalleryImage.MAX_SIDE).flush();
            Path root=GalleryFiles.getDir(lib.root().getParent(),"screenshots");
            if(Files.isSameFile(from.getParent(),root))throw GalleryFiles.deny("Снимок уже в этой галерее");
            boolean stored=false;
            for(int i=0;i<MAX_COLLISIONS&&!stored;i++){
                Path dst=GalleryFiles.child(root,GalleryFiles.alternate(fn,i));
                if(Files.exists(dst,LinkOption.NOFOLLOW_LINKS))continue;
                try{commit(()->{GalleryFiles.writeNew(dst,data);return null;});stored=true;}catch(FileAlreadyExistsException retry){}
            }
            if(!stored)throw GalleryFiles.deny("Не удалось выбрать свободное имя");good++;
        }catch(Exception|LinkageError ex){bad++;why=explain(ex);}}
        if(good>0)lib.refresh();return new Result(good,bad,batch("Добавлено",good,bad,why),null);
    });}

    /** Caller passes the exact visible identities displayed in its confirmation, never a live selection. */
    public CompletableFuture<Result> trash(List<Entry> confirmed){
        if(confirmed==null||confirmed.isEmpty())return CompletableFuture.completedFuture(cancelled());
        if(!GalleryFiles.WINDOWS)return CompletableFuture.completedFuture(fail("Безопасное перемещение доступно в Windows; оригиналы сохранены"));
        if(confirmed.size()>MAX_BATCH)return CompletableFuture.completedFuture(fail("Слишком много снимков в одной операции"));
        List<Entry> frozen=List.copyOf(confirmed);
        return submit(()->{
            List<Removed> moved=new ArrayList<>();int bad=0;String why=null;Set<UUID> seen=new HashSet<>();
            for(Entry entry:frozen){if(!seen.add(entry.id()))continue;try{
                alive();Path src=source(entry);
                Entry live=lib.find(entry.id());
                if(live==null||!live.stamp().equals(entry.stamp())||!live.name().equals(entry.name()))throw GalleryFiles.deny("Снимок изменился");
                Path trash=GalleryFiles.getDir(lib.root(),".gallery-trash"),bin;
                try(GalleryFiles.Guards g=new GalleryFiles.Guards(trash)){
                    bin=Files.createDirectory(trash.resolve(UUID.randomUUID().toString()));
                }
                String sha=entry.stamp().substring(0,64); // source(entry) verified this content token.
                Path saved=bin.resolve("image"+GalleryFiles.ext(entry.name()));
                var fileIdentity=commit(()->{
                    GalleryFiles.writeNew(bin.resolve("recovery.properties"),stored(manifest(live,sha)));
                    return GalleryFiles.moveExact(src,saved,null,()->source(entry));
                });
                moved.add(new Removed(live,saved,sha,fileIdentity));
            }catch(Exception|LinkageError ex){bad++;why=explain(ex);}}
            if(!moved.isEmpty())lib.refresh();
            return new Result(moved.size(),bad,batch("В корзине",moved.size(),bad,why),moved.isEmpty()?null:new Undo(this,moved,clock.getAsLong()));
        });
    }
    public CompletableFuture<Result> undo(Undo token){
        if(token==null || token.owner!=this || token.remainingNanos()==0)
            return CompletableFuture.completedFuture(fail("Время отмены истекло; снимки остаются в корзине"));
        return submit(()->{
            if(!token.claimed.compareAndSet(false,true)) return fail("Эта отмена уже обработана");
            int ok=0,bad=0;String why=null;List<Removed> retry=new ArrayList<>();
            for(Removed item:token.rows){try{
                alive();Entry e=item.entry();Path src=item.bin(),restored=null;
                for(int i=0;i<MAX_COLLISIONS&&restored==null;i++){
                    Path dst=GalleryFiles.child(lib.root(),GalleryFiles.alternate(e.name(),i));
                    if(Files.exists(dst,LinkOption.NOFOLLOW_LINKS))continue;
                    try{
                        relocate(e,src,dst,item.fileIdentity(),()->verifyDigest(src,item.digest()));restored=dst;
                    }catch(FileAlreadyExistsException occupied){}
                }
                if(restored==null)throw GalleryFiles.deny("Не удалось выбрать свободное имя");
                ok++;
            }catch(Exception|LinkageError ex){bad++;why=explain(ex);retry.add(item);}}
            if(ok>0)lib.refresh(); Undo remaining=retry.isEmpty()||token.remainingNanos()==0?null:new Undo(this,retry,token.start);
            return new Result(ok,bad,batch("Восстановлено",ok,bad,why),remaining);
        });
    }

    private static final class Picker implements Dialogs {
        static final AtomicBoolean open=new AtomicBoolean();
        public List<Path> imports()throws IOException {
            if(!open.compareAndSet(false,true))throw GalleryFiles.deny("Окно выбора уже открыто");
            try(MemoryStack s=MemoryStack.stackPush()){
                var patterns=s.mallocPointer(4);for(String ext:new String[]{"*.png","*.jpg","*.jpeg","*.webp"})patterns.put(s.UTF8(ext));patterns.flip();
                String answer=TinyFileDialogs.tinyfd_openFileDialog("Добавить снимки","",patterns,"PNG / JPEG / WebP",true);
                if(answer==null||answer.isBlank())return List.of();
                // tinyfd uses | as a list separator; Unix permits | in a name, never silently reinterpret an existing literal.
                if(!GalleryFiles.WINDOWS && answer.contains("|"))throw GalleryFiles.deny("Выберите один файл без символа |");
                String[] parts=answer.split("\\|",MAX_BATCH+1);if(parts.length>MAX_BATCH)throw GalleryFiles.deny("Слишком много файлов");
                ArrayList<Path> result=new ArrayList<>();for(String p:parts) result.add(Path.of(p));return result;
            }finally{open.set(false);}
        }
        public Path save(String suggested)throws IOException {
            if(!open.compareAndSet(false,true))throw GalleryFiles.deny("Окно выбора уже открыто");
            try(MemoryStack s=MemoryStack.stackPush()){
                String ext=GalleryFiles.ext(suggested);var patterns=s.mallocPointer(1);patterns.put(s.UTF8("*"+ext)).flip();
                String p=TinyFileDialogs.tinyfd_saveFileDialog("Сохранить копию (новый файл)",suggested,patterns,ext.substring(1).toUpperCase(Locale.ROOT));
                return p==null||p.isBlank()?null:Path.of(p);
            }finally{open.set(false);}
        }
    }

    static Transferable transferable(BufferedImage image){
        return new Transferable(){
            public DataFlavor[] getTransferDataFlavors(){return new DataFlavor[]{DataFlavor.imageFlavor};}
            public boolean isDataFlavorSupported(DataFlavor f){return DataFlavor.imageFlavor.equals(f);}
            public Object getTransferData(DataFlavor f)throws UnsupportedFlavorException{
                if(!isDataFlavorSupported(f))throw new UnsupportedFlavorException(f);return image;
            }
        };
    }
    static void systemClipboard(BufferedImage im)throws IOException{
        if(GalleryFiles.WINDOWS){WinClipboard.put(im);return;}
        try{Toolkit.getDefaultToolkit().getSystemClipboard().setContents(transferable(im),null);}
        catch(RuntimeException e){throw new IOException("Системный буфер обмена недоступен",e);}
    }

    /** Minecraft may run with java.awt.headless=true. Publish a CF_DIBV5 bitmap through Win32 without focusing a window. */
    private static final class WinClipboard {
        public interface K extends StdCallLibrary {
            K API=Native.load("kernel32",K.class);
            Pointer GlobalAlloc(int flags, com.sun.jna.platform.win32.BaseTSD.SIZE_T size);
            Pointer GlobalLock(Pointer h); boolean GlobalUnlock(Pointer h);Pointer GlobalFree(Pointer h);
        }
        public interface U extends StdCallLibrary {
            U API=Native.load("user32",U.class);
            boolean OpenClipboard(HWND owner); boolean EmptyClipboard();Pointer SetClipboardData(int format,Pointer memory);boolean CloseClipboard();
        }
        static void put(BufferedImage image)throws IOException{
            int w=image.getWidth(),h=image.getHeight(),pixels=Math.multiplyExact(Math.multiplyExact(w,h),4),total=Math.addExact(124,pixels);
            Pointer mem=K.API.GlobalAlloc(0x42,new com.sun.jna.platform.win32.BaseTSD.SIZE_T(total));
            if(mem==null)throw GalleryFiles.deny("Не удалось подготовить изображение");
            try{
                Pointer p=K.API.GlobalLock(mem);if(p==null)throw GalleryFiles.deny("Не удалось подготовить изображение");
                try{
                    p.setInt(0,124);p.setInt(4,w);p.setInt(8,-h);p.setShort(12,(short)1);p.setShort(14,(short)32);p.setInt(16,3);p.setInt(20,pixels);
                    p.setInt(40,0xff0000);p.setInt(44,0xff00);p.setInt(48,0xff);p.setInt(52,0xff000000);p.setInt(56,0x73524742);p.setInt(108,4);
                    int[] row=new int[w];for(int y=0;y<h;y++){image.getRGB(0,y,w,1,row,0,w);p.write(124L+4L*y*w,row,0,w);}
                }finally{K.API.GlobalUnlock(mem);}
                var user=User32.INSTANCE;
                HWND window=user.CreateWindowEx(0,"STATIC","",0,0,0,0,0,WinUser.HWND_MESSAGE,null,null,null);
                if(window==null)throw GalleryFiles.deny("Не удалось открыть буфер обмена");
                try{
                    if(!U.API.OpenClipboard(window))throw GalleryFiles.deny("Буфер обмена занят");
                    try{
                        if(!U.API.EmptyClipboard()||U.API.SetClipboardData(17,mem)==null)throw GalleryFiles.deny("Не удалось записать изображение в буфер");
                        mem=null; // ownership transferred to the OS
                    }finally{U.API.CloseClipboard();}
                }finally{user.DestroyWindow(window);}
            }finally{if(mem!=null)K.API.GlobalFree(mem);}
        }
    }
}
