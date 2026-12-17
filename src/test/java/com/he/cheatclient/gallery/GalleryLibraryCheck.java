package com.he.cheatclient.gallery;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

/** Uses only generated images in a fresh temporary profile. */
public final class GalleryLibraryCheck {
    private static int assertions;
    private static void ok(boolean b,String m){assertions++;if(!b)throw new AssertionError(m);}
    private static void until(BooleanSupplier f,String m)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(65);
        while(!f.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(8);ok(f.getAsBoolean(),m);}
    private static byte[] png(int marker)throws IOException{
        var buf=new ByteArrayOutputStream();BufferedImage image=new BufferedImage(4,3,BufferedImage.TYPE_INT_ARGB);
        image.setRGB(1,1,0x33a0b0c0);ImageIO.write(image,"png",buf);byte[] plain=buf.toByteArray();int off=plain.length-12;
        var out=new ByteArrayOutputStream();out.write(plain,0,off);var data=new DataOutputStream(out);
        data.writeInt(3);byte[] chunk={'t','E','X','t','q',0,(byte)('A'+marker)};out.write(chunk);CRC32 crc=new CRC32();crc.update(chunk);data.writeInt((int)crc.getValue());out.write(plain,off,12);
        return out.toByteArray();
    }
    private static GalleryLibrary.Entry by(GalleryLibrary l,String n){return l.snapshot().entries().stream().filter(e->e.name().equals(n)).findFirst().orElse(null);}
    public static void main(String[] args)throws Exception{
        Path parent=Files.createTempDirectory("gallery16-fixture-");
        try{test(parent);durability(parent);exactIdentity(parent);}finally{try(var files=Files.walk(parent)){for(Path p:files.sorted(Comparator.reverseOrder()).toList()){
            if(!p.toAbsolutePath().normalize().startsWith(parent))throw new AssertionError("fixture traversal");Files.deleteIfExists(p);}}}
        System.out.println("GalleryLibraryCheck PASS assertions="+assertions+" generated_files=640 no_user_files=true");
    }
    private static void exactIdentity(Path parent)throws Exception{
        Path game=Files.createDirectory(parent.resolve("exact-identity")),dir=Files.createDirectory(game.resolve("screenshots"));
        Path original=dir.resolve("same.png"),originalBackup=game.resolve("original-preserved.bin");
        byte[] image=png(0);Files.write(original,image);
        GalleryLibrary.Entry e;
        var physical=GalleryFiles.readImage(original);
        try(var before=new GalleryLibrary(game)){
            before.refresh();until(()->!before.snapshot().loading(),"first file indexed");
            e=before.snapshot().entries().getFirst();before.favorite(e,true);
            until(()->before.find(e.id()).favorite(),"original marked favorite");
        }
        Files.move(original,originalBackup);Files.write(original,image);
        var times=Files.getFileAttributeView(original,java.nio.file.attribute.BasicFileAttributeView.class);
        times.setTimes(physical.attrs().lastModifiedTime(),physical.attrs().lastAccessTime(),physical.attrs().creationTime());
        ok(!Files.isSameFile(original,originalBackup)&&Arrays.equals(image,Files.readAllBytes(original)),"different filesystem object, identical compressed bytes");
        try(var after=new GalleryLibrary(game)){
            after.refresh();until(()->!after.snapshot().loading(),"exact replacement loaded after restart");
            GalleryLibrary.Entry replacement=after.snapshot().entries().getFirst();
            ok(!replacement.id().equals(e.id())&&!replacement.favorite(),"identical bytes and timestamps never inherit old metadata");
            var passed=new CompletableFuture<GalleryLibrary.Entry>();
            after.savedExact(original,null,e.stamp().substring(0,64),physical.identity(),passed::complete);
            ok(passed.get(8,TimeUnit.SECONDS)==null,"F2 receipt refuses same-byte foreign file identity");
        }
    }
    private record EntryForTest(GalleryLibrary.Entry entry,UUID fight){}
    private static GalleryFiles.MoveLease fixtureLease(GalleryFiles.Verify back){
        return new GalleryFiles.MoveLease(){public void rollback()throws IOException{back.check();}public void close(){}};
    }
    private static void durability(Path parent)throws Exception{
        Path game=Files.createDirectory(parent.resolve("durability")),root=Files.createDirectory(game.resolve("screenshots"));
        Path original=root.resolve("original.png"),dest=root.resolve("new.png"),idx=root.resolve(".cheatclient-gallery-v1"),lock=root.resolve(".cheatclient-gallery-v1.lock");
        byte[] source=png(0);Files.write(original,source);var lib=new GalleryLibrary(game);lib.refresh();until(()->!lib.snapshot().loading(),"first durable scan");
        GalleryLibrary.Entry e=lib.snapshot().entries().getFirst();AtomicBoolean reverse=new AtomicBoolean();
        boolean failed=false;
        try{lib.relocate(e,original,dest,before->{
            before.record(new GalleryFiles.FileIdentity("ae".repeat(24)));
            Path intent=root.resolve(".cheatclient-gallery-v1.move");
            if(!Files.isRegularFile(intent))throw new IOException("required pre-move record");
            Files.move(original,dest);Files.createDirectory(idx);
            return fixtureLease(()->{reverse.set(true);Files.move(dest,original);});
        });}
        catch(IOException ex){failed=true;}
        ok(failed&&reverse.get()&&Files.isDirectory(idx)&&Arrays.equals(source,Files.readAllBytes(original))&&!Files.exists(dest),"atomic index publish failure reverses move, preserves obstruction");
        ok(!Files.exists(root.resolve(".cheatclient-gallery-v1.move")),"finished rollback retired write-ahead record");
        Files.delete(idx);
        var field=GalleryLibrary.class.getDeclaredField("io");field.setAccessible(true);
        var ex=(ThreadPoolExecutor)field.get(lib);CountDownLatch entered=new CountDownLatch(1);
        ex.execute(()->{entered.countDown();try{Thread.sleep(350);}catch(InterruptedException ignored){}});
        ok(entered.await(5,TimeUnit.SECONDS),"writer busy");
        UUID account=UUID.randomUUID();var fight=new GalleryLibrary.FightLink(account,"test.invalid",UUID.randomUUID());
        lib.favorite(e,true);lib.attach(e,fight);ok(ex.getQueue().size()==2,"writes accepted but pending");
        lib.close();
        try(var reopened=new GalleryLibrary(game)){
            reopened.refresh();until(()->!reopened.snapshot().loading(),"durable reopening");
            var marked=reopened.find(e.id());if(marked==null||!marked.favorite()||!fight.equals(marked.fight()))System.out.println("durability debug before="+e+" closed="+lib.snapshot()+" reopen="+reopened.snapshot()+" hasMeta="+Files.exists(idx));ok(marked!=null&&marked.favorite()&&fight.equals(marked.fight()),"orderly close flushed accepted writes");
            try(var f=java.nio.channels.FileChannel.open(lock,StandardOpenOption.CREATE,StandardOpenOption.WRITE);var l=f.lock()){
                AtomicBoolean didMove=new AtomicBoolean();
                failed=false;try{reopened.relocate(marked,original,dest,before->{didMove.set(true);Files.move(original,dest);return fixtureLease(()->Files.move(dest,original));});}
                catch(IOException expected){failed=true;}
                ok(failed&&!didMove.get()&&!Files.exists(dest)&&Arrays.equals(source,Files.readAllBytes(original)),"index contention never touches source");
            }
        }
        try(var after=new GalleryLibrary(game)){after.refresh();until(()->!after.snapshot().loading(),"restart after contention");
            var r=after.find(e.id());ok(r!=null&&r.name().equals("original.png")&&r.favorite()&&fight.equals(r.fight()),"source bytes, ID and marks preserved across restart");
            Path staged=Files.createDirectories(root.resolve(".gallery-trash").resolve(UUID.randomUUID().toString())).resolve("image.png");Files.move(original,staged);Files.write(original,png(1));
            after.refresh();until(()->by(after,"original.png")!=null&&!by(after,"original.png").id().equals(r.id()),"replacement scanned");
            EntryForTest afterOverwrite=new EntryForTest(by(after,"original.png"),UUID.randomUUID());
            after.favorite(afterOverwrite.entry(),true);
            after.attach(afterOverwrite.entry(),new GalleryLibrary.FightLink(account,"replacement.invalid",afterOverwrite.fight()));
            until(()->after.find(afterOverwrite.entry().id()).fight()!=null,"replacement's own mark committed");
            after.relocate(r,staged,dest,before->{Files.move(staged,dest);return fixtureLease(()->Files.move(dest,staged));});
            ok(after.find(afterOverwrite.entry().id()).favorite()&&after.find(afterOverwrite.entry().id()).fight().fightId().equals(afterOverwrite.fight()),"undo did not erase replacement marks");
            ok(after.find(r.id()).fight().equals(fight)&&Arrays.equals(source,Files.readAllBytes(dest)),"old image restored under alternate name");
            try(var reloaded=new GalleryLibrary(game)){reloaded.refresh();until(()->!reloaded.snapshot().loading(),"both marks persisted");
                ok(reloaded.find(afterOverwrite.entry().id()).fight().fightId().equals(afterOverwrite.fight())&&reloaded.find(r.id()).fight().equals(fight),"both marks survived restart");}
        }
    }
    private static void test(Path parent)throws Exception{
        Path game=Files.createDirectory(parent.resolve("Профиль")),other=Files.createDirectory(parent.resolve("Профиль 2"));
        Path dir=game.resolve("screenshots"),outside=Files.createDirectory(parent.resolve("outside"));
        byte[] a=png(0),b=png(1);ok(a.length==b.length,"same length");
        try(var lib=new GalleryLibrary(game)){
            lib.refresh();until(()->!lib.snapshot().loading(),"absent directory");ok(lib.snapshot().entries().isEmpty(),"empty");
            Files.createDirectory(dir);Files.write(dir.resolve("Победа.png"),a);Files.write(dir.resolve("broken.png"),new byte[]{1,2});
            Files.write(dir.resolve("pending.png"),Arrays.copyOf(a,a.length-16));
            lib.refresh();until(()->by(lib,"Победа.png")!=null,"initial");
            ok(lib.snapshot().entries().size()==1,"partial, corrupt images ignored");
            var e=by(lib,"Победа.png");ok(e.width()==4&&e.height()==3&&e.fight()==null&&!e.favorite(),"exact dimensions, no invented data");
            ok(Arrays.equals(lib.read(e),a),"verified bytes");boolean fail=false;
            try{lib.snapshot().entries().clear();}catch(UnsupportedOperationException ex){fail=true;}ok(fail,"immutable entries");
            UUID account=UUID.randomUUID(),fight=UUID.randomUUID();var link=new GalleryLibrary.FightLink(account,"example.invalid:25565",fight);
            lib.favorite(e,true);until(()->lib.find(e.id()).favorite(),"favorite");
            lib.attach(e,link);until(()->link.equals(lib.find(e.id()).fight()),"fight attached");
            Files.write(dir.resolve("pending.png"),a);lib.refresh();until(()->by(lib,"pending.png")!=null,"finished write");
            Path moved=dir.resolve("Moved.png");lib.relocate(e,dir.resolve(e.name()),moved,before->{Files.move(dir.resolve(e.name()),moved);return fixtureLease(()->Files.move(moved,dir.resolve(e.name())));});
            var me=lib.find(e.id());ok(me.name().equals("Moved.png")&&me.favorite()&&me.fight().equals(link),"rename retains metadata from latest mark, not stale UI");
            try(var reopened=new GalleryLibrary(game)){reopened.refresh();until(()->reopened.find(e.id())!=null,"restart");ok(reopened.find(e.id()).fight().equals(link),"restore exact fight");
            }
            Files.createDirectory(other.resolve("screenshots"));Files.write(other.resolve("screenshots").resolve(me.name()),a);
            try(var elsewhere=new GalleryLibrary(other)){elsewhere.refresh();until(()->!elsewhere.snapshot().loading(),"second profile");
                var o=by(elsewhere,me.name());ok(!o.id().equals(me.id())&&o.fight()==null&&!o.favorite(),"scope isolation");}
            var time=Files.getLastModifiedTime(moved);Files.write(moved,b);Files.setLastModifiedTime(moved,time);
            fail=false;try{lib.read(me);}catch(IOException ex){fail=true;}ok(fail,"same size + restored mtime invalidates read");
            lib.refresh();until(()->by(lib,me.name())!=null&&!by(lib,me.name()).id().equals(me.id()),"same-size overwrite indexed separately");
            ok(by(lib,me.name()).fight()==null&&!by(lib,me.name()).favorite(),"no old marks on alien bytes");
            Path hard=dir.resolve("hard.png");Files.write(outside.resolve("secret.png"),a);
            try{Files.createLink(hard,outside.resolve("secret.png"));lib.refresh();}catch(UnsupportedOperationException|FileSystemException ignored){}
            var committed=new CompletableFuture<GalleryLibrary.Entry>();lib.saved(moved,link,committed::complete);var saved=committed.get(30,TimeUnit.SECONDS);
            ok(saved!=null&&lib.isNew(saved)&&link.equals(saved.fight()),"exact save + scope");
            ok(by(lib,"hard.png")==null,"hardlink not indexed");
            var notAFile=new CompletableFuture<GalleryLibrary.Entry>();lib.saved(outside.resolve("secret.png"),link,notAFile::complete);ok(notAFile.get(30,TimeUnit.SECONDS)==null,"outside denied");
            var mismatch=new CompletableFuture<GalleryLibrary.Entry>();lib.saved(moved,link,"0".repeat(64),mismatch::complete);ok(mismatch.get(30,TimeUnit.SECONDS)==null,"reject different saved bytes");
            var mtime=new CompletableFuture<GalleryLibrary.Entry>();lib.saved(moved,link,saved.stamp().substring(0,64),saved.stamp()+"x",mtime::complete);ok(mtime.get(30,TimeUnit.SECONDS)==null,"reject replaced F2 identity");
            Files.delete(moved);lib.refresh();until(()->lib.find(saved.id())==null,"external delete");
            final int many=640;long clock=System.nanoTime();
            for(int i=0;i<many;i++)Files.write(dir.resolve("s-"+i+".png"),a);
            try(var concurrent=new GalleryLibrary(game)){
                concurrent.refresh();until(()->!concurrent.snapshot().entries().isEmpty(),"incremental first screen");
                var f2=new CompletableFuture<GalleryLibrary.Entry>();concurrent.saved(dir.resolve("s-639.png"),null,f2::complete);
                ok(f2.get(8,TimeUnit.SECONDS)!=null&&concurrent.snapshot().loading(),"F2 not queued behind cold scan");
            }
            lib.refresh();until(()->lib.snapshot().entries().size()==many+1,"large collection");
            System.out.printf(Locale.ROOT,"large indexed %d in %.2fs%n",many,(System.nanoTime()-clock)/1e9);
            List<GalleryLibrary.Entry> group=List.copyOf(lib.snapshot().entries().subList(5,24));lib.favorites(group,true);
            until(()->group.stream().allMatch(row->lib.find(row.id()).favorite()),"group favorites");
            var bad=Arrays.copyOf(a,a.length);bad[bad.length-2]^=1;fail=false;try{GalleryImage.decode(bad,64);}catch(IOException ex){fail=true;}ok(fail,"invalid CRC");
            var huge=a.clone();ByteBuffer.wrap(huge).putInt(16,0x40000000);CRC32 crc=new CRC32();crc.update(huge,12,17);ByteBuffer.wrap(huge).putInt(29,(int)crc.getValue());
            fail=false;try{GalleryImage.inspect(huge);}catch(IOException ex){fail=true;}ok(fail,"pixel bomb dimensions rejected");
        }
        // Keep both copies unreadable: never erase damaged metadata on the next favorite click.
        Files.write(dir.resolve(".cheatclient-gallery-v1"),new byte[]{12,34});Files.write(dir.resolve(".cheatclient-gallery-v1.bak"),new byte[]{56,78});
        try(var damaged=new GalleryLibrary(game)){damaged.refresh();until(()->!damaged.snapshot().loading(),"damaged index scan");
            ok(damaged.snapshot().error().contains("Индекс повреждён")&&damaged.snapshot().entries().size()==641,"index damage does not remove screenshots");
            var e=damaged.snapshot().entries().getFirst();damaged.favorite(e,true);until(()->damaged.snapshot().error().contains("Не удалось сохранить"),"damaged metadata not overwritten");
            var cf=new CompletableFuture<GalleryLibrary.Entry>();damaged.saved(dir.resolve(e.name()),new GalleryLibrary.FightLink(UUID.randomUUID(),"",UUID.randomUUID()),cf::complete);
            ok(cf.get(30,TimeUnit.SECONDS)!=null,"valid saved screenshot still available despite mark write failure");
            ok(Arrays.equals(Files.readAllBytes(dir.resolve(".cheatclient-gallery-v1")),new byte[]{12,34}),"damaged file kept");
        }
        var stop=new GalleryLibrary(game);AtomicInteger callbacks=new AtomicInteger();stop.refresh();
        for(int i=0;i<32;i++)stop.saved(dir.resolve("s-"+i+".png"),null,unused->callbacks.incrementAndGet());
        stop.close();until(()->callbacks.get()==32,"pending save callbacks completed when closed");
    }
}