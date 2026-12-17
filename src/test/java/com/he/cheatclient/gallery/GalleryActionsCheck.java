package com.he.cheatclient.gallery;

import java.awt.datatransfer.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.imageio.ImageIO;
import com.he.cheatclient.gallery.GalleryLibrary.Entry;

public final class GalleryActionsCheck {
    private static int n;
    static void ck(boolean ok,String msg){n++;if(!ok)throw new AssertionError(msg);}
    static void refused(Task op,String why)throws Exception{boolean failed=false;try{op.run();}catch(IOException e){failed=true;}ck(failed,why);}
    interface Task {void run()throws Exception;}
    static GalleryActions.Result get(CompletableFuture<GalleryActions.Result> f)throws Exception{return f.get(15,TimeUnit.SECONDS);}
    static GalleryActions.Result yes(CompletableFuture<GalleryActions.Result> f)throws Exception{var v=get(f);ck(v.succeeded()==1&&v.failed()==0,v.toString());return v;}
    static GalleryActions.Result no(CompletableFuture<GalleryActions.Result> f)throws Exception{var v=get(f);ck(v.succeeded()==0&&v.failed()>0,v.toString());return v;}
    static void until(java.util.function.BooleanSupplier condition)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);while(!condition.getAsBoolean()){
            if(System.nanoTime()>end)throw new AssertionError("timed out waiting for index");Thread.sleep(10);
        }
    }
    static Entry entry(GalleryLibrary library,String name)throws Exception{
        until(()->library.snapshot().entries().stream().anyMatch(e->e.name().equals(name)));return library.snapshot().entries().stream().filter(e->e.name().equals(name)).findFirst().orElseThrow();
    }
    static byte[] image(String fmt,int argb)throws Exception{
        BufferedImage im=new BufferedImage(4,3,fmt.equals("png")?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
        for(int x=0;x<4;x++)for(int y=0;y<3;y++)im.setRGB(x,y,argb);
        var out=new ByteArrayOutputStream();if(!ImageIO.write(im,fmt,out))throw new AssertionError(fmt);return out.toByteArray();
    }
    static final class Picker implements GalleryActions.Dialogs {
        List<Path> inputs=List.of();Path save;
        public List<Path> imports(){return inputs;}
        public Path save(String suggested){return save;}
    }
    static void settleClose(Path game,Path dest,byte[] png)throws Exception{
        CountDownLatch pickerEntered=new CountDownLatch(1),pickerRelease=new CountDownLatch(1);
        var chooser=new GalleryActions.Dialogs(){
            public List<Path> imports(){return List.of();}
            public Path save(String suggested){
                pickerEntered.countDown();
                for(;;)try{if(pickerRelease.await(8,TimeUnit.SECONDS))break;else throw new AssertionError("picker release");}
                catch(InterruptedException ignored){} // model native chooser that can't be interrupted
                return dest;
            }
        };
        try(var lib=new GalleryLibrary(game);var a=new GalleryActions(lib,chooser,im->{})){
            lib.refresh();Entry e=entry(lib,"Широкий.jpg");
            var picking=a.saveAs(e);ck(pickerEntered.await(5,TimeUnit.SECONDS),"picker started");
            var queued=a.copy(e);
            try{a.close();ck(get(queued).succeeded()==0,"queued work discarded");}finally{pickerRelease.countDown();}
            no(picking);ck(!Files.exists(dest),"picker returning after shutdown does not write");
        }
        try(var lib=new GalleryLibrary(game)){
            lib.refresh();Entry e=entry(lib,"Широкий.jpg");
            CountDownLatch entered=new CountDownLatch(1),finish=new CountDownLatch(1);
            try(var a=new GalleryActions(lib,new Picker(),im->{
                entered.countDown();
                try{if(!finish.await(5,TimeUnit.SECONDS))throw new IOException("timed out");}
                catch(InterruptedException ex){throw new IOException("commit was interrupted",ex);}
            })){
                var copying=a.copy(e);ck(entered.await(5,TimeUnit.SECONDS),"commit started");
                var close=new CompletableFuture<Void>();Thread.ofPlatform().daemon().start(()->{try{a.close();close.complete(null);}catch(Throwable ex){close.completeExceptionally(ex);}});
                try{Thread.sleep(150);ck(!close.isDone(),"shutdown waits for active commit");}finally{finish.countDown();}
                yes(copying);close.get(5,TimeUnit.SECONDS);no(a.copy(e));
            }
        }
    }
    static void blockedRollback(Path base,byte[] original,byte[] foreign)throws Exception{
        Path game=Files.createDirectory(base.resolve("Профиль конфликт при откате"));
        try(var lib=new GalleryLibrary(game);var a=new GalleryActions(lib,new Picker(),img->{})){
            Path root=Files.createDirectory(lib.root()),src=root.resolve("Исходный.png"),dst=root.resolve("Новый.png");
            Files.write(src,original);lib.refresh();Entry e=entry(lib,"Исходный.png");lib.favorite(e,true);
            until(()->lib.find(e.id()).favorite());Entry marked=lib.find(e.id());
            Path index=root.resolve(".cheatclient-gallery-v1"),backup=root.resolve(".prior-index");
            refused(()->lib.relocate(marked,src,dst,before->{
                var lease=a.relocationLease(marked,src,dst,null,()->lib.checkedPath(marked),before);
                Files.move(index,backup);Files.createDirectory(index);
                Files.write(src,foreign,StandardOpenOption.CREATE_NEW); // non-cooperating writer occupying old name
                return lease;
            }),"no-clobber rollback must signal incomplete index");
            ck(Arrays.equals(Files.readAllBytes(src),foreign)&&Arrays.equals(Files.readAllBytes(dst),original),"rollback conflict retained both files");
            try(var bins=Files.list(root.resolve(".gallery-trash"))){
                Path hint=bins.filter(p->p.getFileName().toString().startsWith("relocation-")).findFirst().orElseThrow();
                var meta=new Properties();try(var in=Files.newInputStream(hint)){meta.load(in);}
                ck(meta.getProperty("id").equals(e.id().toString())&&meta.getProperty("favorite").equals("true")&&
                        meta.getProperty("sha256").equals(GalleryFiles.digest(original))&&meta.getProperty("currentName").equals(dst.getFileName().toString())&&
                        meta.getProperty("nativeFileIdentity").length()==48,"durable conflict manifest ties old metadata to correct retained file");
            }
        }
    }
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("gallery-19-копии-"), game=Files.createDirectory(temp.resolve("Профиль №12")),ext=Files.createDirectory(temp.resolve("Исходники"));
        Path src=ext.resolve("Один.png"), web=ext.resolve("Прозрачный.webp"),jpg=ext.resolve("Широкий.jpg"),fake=ext.resolve("Не тот.webp");
        byte[] png=image("png",0x77012345),jpeg=image("jpeg",0xff759855),webp=Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4TBUAAAAvAkAAEAdQCAJJW7zt71L94oiI/gcA");
        Files.write(src,png);Files.write(web,webp);Files.write(jpg,jpeg);Files.write(fake,png);
        Picker picker=new Picker();var clipboard=new java.awt.datatransfer.Clipboard("isolated-gallery-test");var busy=new AtomicBoolean();var now=new AtomicLong(100);
        try(GalleryLibrary lib=new GalleryLibrary(game);GalleryActions actions=new GalleryActions(lib,picker,img->{
            if(busy.get())throw new IOException("Буфер обмена занят");clipboard.setContents(GalleryActions.transferable(img),null);},now::get)){
            ck(get(actions.importImages()).succeeded()==0,"cancel import");
            picker.inputs=List.of(src,web,jpg,fake);var imports=get(actions.importImages());ck(imports.succeeded()==3&&imports.failed()==1,imports.toString());
            ck(Arrays.equals(Files.readAllBytes(src),png)&&Arrays.equals(Files.readAllBytes(web),webp)&&Arrays.equals(Files.readAllBytes(jpg),jpeg),"inputs untouched");
            ck(Arrays.equals(Files.readAllBytes(lib.root().resolve(web.getFileName())),webp),"WebP exact bytes");
            Entry e=entry(lib,"Прозрачный.webp");ck(e.width()==3&&e.height()==2,"real WebP");
            yes(actions.copy(e));ck(clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)&&!clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor),"actual image transferable");
            BufferedImage image=(BufferedImage)clipboard.getData(DataFlavor.imageFlavor);ck(image.getRGB(0,0)==0x7e04104b,"decoded transparent BGRA");
            busy.set(true);no(actions.copy(e));ck(clipboard.getData(DataFlavor.imageFlavor)==image,"busy leaves clipboard");busy.set(false);
            ck(get(actions.saveAs(e)).failed()==0,"save cancelled");picker.save=ext.resolve("Копия");yes(actions.saveAs(e));ck(Arrays.equals(Files.readAllBytes(ext.resolve("Копия.webp")),webp),"save bytes");
            picker.save=src;no(actions.saveAs(e));ck(Arrays.equals(Files.readAllBytes(src),png),"format mismatch preserved");
            picker.save=web;no(actions.saveAs(e));ck(Arrays.equals(Files.readAllBytes(web),webp),"same-extension existing preserved");
            picker.inputs=List.of(src);yes(actions.importImages());entry(lib,"Один (2).png");
            picker.inputs=List.of(lib.root().resolve("Один.png"));no(actions.importImages());
            for(String name:List.of("..","CON","com1.png","LPT¹.jpg",".aux",".hidden","bad ","bad.","a/b","a\\b","f:fork","foo\u202espoof","<a>","NUL.backup.png","CONOUT$.png","a*")){
                refused(()->GalleryFiles.name(name),name);
            }
            Entry original=entry(lib,"Один.png");UUID oldId=original.id();
            GalleryLibrary.FightLink fight=new GalleryLibrary.FightLink(UUID.randomUUID(),"test.invalid",UUID.randomUUID());
            lib.favorite(original,true);until(()->lib.find(oldId).favorite());lib.attach(lib.find(oldId),fight);until(()->fight.equals(lib.find(oldId).fight()));
            original=lib.find(oldId);
            if(GalleryFiles.WINDOWS){
                no(actions.rename(original,"Один (2)")); ck(Files.exists(lib.root().resolve("Один.png")),"conflicting rename kept both");
                Path lockPath=lib.root().resolve(".cheatclient-gallery-v1.lock");
                try(var c=FileChannel.open(lockPath,StandardOpenOption.CREATE,StandardOpenOption.WRITE);var l=c.lock()){
                    no(actions.rename(original,"Индекс-занят"));
                    ck(Files.exists(lib.root().resolve(original.name()))&&!Files.exists(lib.root().resolve("Индекс-занят.png")),"held index lock refused before rename");
                }
                GalleryLibrary.Entry rollbackEntry=original;Path rollbackSrc=lib.root().resolve(original.name()),rollbackDst=lib.root().resolve("Rollback.png");
                Path index=lib.root().resolve(".cheatclient-gallery-v1"),backup=lib.root().resolve(".check-index-preserve");
                refused(()->lib.relocate(rollbackEntry,rollbackSrc,rollbackDst,before->{
                    var lease=GalleryFiles.beginMove(rollbackSrc,rollbackDst,null,()->lib.checkedPath(rollbackEntry),before);
                    Files.move(index,backup);Files.createDirectory(index); // emulate index replacement failure after the native move
                    return lease;
                }),"metadata failure must be returned");
                try{
                    ck(Files.exists(rollbackSrc)&&!Files.exists(rollbackDst)&&Arrays.equals(Files.readAllBytes(rollbackSrc),png),"index failure rolled back same bytes");
                }finally{if(Files.isDirectory(index))Files.delete(index);if(Files.exists(backup))Files.move(backup,index);}
                yes(actions.rename(original,"Переименован"));Entry renamed=entry(lib,"Переименован.png");ck(renamed.id().equals(oldId)&&renamed.favorite()&&fight.equals(renamed.fight()),"metadata follows rename");
                no(actions.copy(original));no(actions.rename(renamed,"sneaky.jpg"));no(actions.rename(renamed,"NUL"));
                Path rp=lib.root().resolve(renamed.name());
                try(FileChannel locked=FileChannel.open(rp,StandardOpenOption.READ,com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE)){
                    no(actions.rename(renamed,"locked"));ck(Arrays.equals(Files.readAllBytes(rp),png),"Windows active lock");
                }
                Entry other=entry(lib,"Широкий.jpg"),stale=entry(lib,"Один (2).png");
                lib.favorite(other,true);until(()->lib.find(other.id()).favorite()); // stale UI metadata, same exact qualified image
                Files.write(lib.root().resolve(stale.name()),jpeg);
                var del=get(actions.trash(List.of(renamed,other,stale,renamed)));ck(del.succeeded()==2&&del.failed()==1&&del.undo().size()==2,del.toString());
                ck(!Files.exists(rp)&&!Files.exists(lib.root().resolve("Широкий.jpg"))&&Arrays.equals(Files.readAllBytes(lib.root().resolve(stale.name())),jpeg),"partial batch");
                try(var paths=Files.walk(lib.root().resolve(".gallery-trash"))){List<Path> meta=paths.filter(p->p.endsWith("recovery.properties")).toList();ck(meta.size()==2,"2 manifests");
                    boolean found=false;for(Path m:meta){Properties p=new Properties();try(InputStream in=Files.newInputStream(m)){p.load(in);}
                        if(other.id().toString().equals(p.getProperty("id")))ck(p.getProperty("favorite").equals("true"),"latest metadata of frozen entry");
                        if(oldId.toString().equals(p.getProperty("id"))){found=true;ck(fight.fightId().toString().equals(p.getProperty("fight"))&&p.getProperty("favorite").equals("true"),"recoverable metadata");}}
                    ck(found,"recorded ID");}
                Files.write(rp,png,StandardOpenOption.CREATE_NEW); // exact same bytes, unrelated file identity
                GalleryActions.Undo nextTry;
                try(var c=FileChannel.open(lockPath,StandardOpenOption.CREATE,StandardOpenOption.WRITE);var l=c.lock()){
                    var undoBusy=no(actions.undo(del.undo()));nextTry=undoBusy.undo();
                    ck(nextTry!=null&&nextTry.size()==2&&!Files.exists(lib.root().resolve("Широкий.jpg"))&&
                            !Files.exists(lib.root().resolve("Переименован (2).png")),"undo busy preserves both original trash entries");
                }
                var restored=get(actions.undo(nextTry));ck(restored.succeeded()==2&&restored.failed()==0,restored.toString());
                Entry restoredImage=entry(lib,"Переименован (2).png");ck(restoredImage.id().equals(oldId)&&restoredImage.favorite()&&fight.equals(restoredImage.fight()),"restored identity");
                ck(Files.exists(rp)&&Arrays.equals(Files.readAllBytes(lib.root().resolve(restoredImage.name())),png),"restore no overwrite");
                no(actions.undo(del.undo()));var purge=yes(actions.trash(List.of(restoredImage)));now.addAndGet(5_000_000_000L);no(actions.undo(purge.undo()));
                try(var rows=Files.walk(lib.root().resolve(".gallery-trash"))){ck(rows.anyMatch(p->p.getFileName().toString().equals("image.png")),"expired leaves file");}
                Path victim=ext.resolve("lease.png"),dest=ext.resolve("lease-destination.png");Files.write(victim,png);
                GalleryFiles.move(victim,dest,()->refusalOnRename(victim));
                ck(!Files.exists(victim)&&Arrays.equals(Files.readAllBytes(dest),png),"native identity lease");
                Path race=ext.resolve("racing.png");
                refused(()->GalleryFiles.move(dest,race,()->Files.write(race,jpeg,StandardOpenOption.CREATE_NEW)),"no overwrite race");
                ck(Arrays.equals(Files.readAllBytes(race),jpeg)&&Arrays.equals(Files.readAllBytes(dest),png),"both files survive race");
                Path nested=Files.createDirectories(temp.resolve("nested").resolve("pinned").resolve("deep")),target=nested.resolve("guarded.png");
                GalleryFiles.move(dest,target,()->{
                    try{Files.move(nested.getParent(),temp.resolve("alternate-parent"));throw new AssertionError("ancestor not pinned");}
                    catch(FileSystemException expected){ck(Files.isDirectory(nested),"ancestor lease");}
                });
                Path denied=ext.resolve("отказ.png");Files.write(denied,png);
                var view=Files.getFileAttributeView(denied,java.nio.file.attribute.AclFileAttributeView.class);
                var prior=view.getAcl();var updated=new ArrayList<>(prior);
                var user=Files.getOwner(denied);updated.add(0,java.nio.file.attribute.AclEntry.newBuilder().setType(java.nio.file.attribute.AclEntryType.DENY)
                        .setPrincipal(user).setPermissions(java.nio.file.attribute.AclEntryPermission.READ_DATA).build());
                try{view.setAcl(updated);picker.inputs=List.of(denied);no(actions.importImages());ck(!Files.exists(lib.root().resolve(denied.getFileName())),"denied import no partial");}
                finally{view.setAcl(prior);}
                ck(Arrays.equals(Files.readAllBytes(denied),png),"denied source intact");
                ck(Arrays.equals(Files.readAllBytes(target),png),"nested rename exact bytes");
            } else {no(actions.rename(original,"Не трогать"));ck(Files.exists(lib.root().resolve(original.name())),"other OS safely refused");}
            Path hard=ext.resolve("hard.png");Files.createLink(hard,src);picker.inputs=List.of(hard);no(actions.importImages());ck(Arrays.equals(Files.readAllBytes(src),png),"hardlink original intact");
            actions.close();no(actions.copy(e));settleClose(game,ext.resolve("Shutdown.jpg"),png);if(GalleryFiles.WINDOWS)blockedRollback(temp,png,image("png",0xffaabbcc));System.out.println("PASS "+n+" checks; temporary Windows/FS="+GalleryFiles.WINDOWS+"; image-only private JVM clipboard, no system clipboard/dialog/user gallery touched.");
        }finally{
            // The folder is unique and created by this invocation, and traversed without following symlinks.
            try(var s=Files.walk(temp)){for(Path p:s.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        }
    }
    static void refusalOnRename(Path p)throws IOException{
        try{Files.move(p,p.resolveSibling("replaced.png"));throw new AssertionError("concurrent replace should not succeed");}
        catch(FileSystemException expected){ck(Files.exists(p),"under held native lease");}
    }
}
