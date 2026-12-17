package com.he.cheatclient.gallery;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import net.minecraft.util.Identifier;

/** Actual decoding, test-only in-memory render surface. No game or user screenshots. */
public final class GalleryThumbnailCheck {
    private static int assertions;
    private static void ok(boolean b,String m){assertions++;if(!b)throw new AssertionError(m);}
    private static final class Surface implements GalleryTextures.Surface{
        final Thread render=Thread.currentThread();final ConcurrentLinkedQueue<Runnable> posted=new ConcurrentLinkedQueue<>();
        final Set<Identifier> live=new HashSet<>();int uploads,destructions,peak,maxPosted;
        public void execute(Runnable r){if(render==Thread.currentThread())throw new AssertionError("decode ran on main thread");
            posted.add(r);maxPosted=Math.max(maxPosted,posted.size());}
        public GalleryTextures.Frame upload(GalleryTextures.Pixels p){if(render!=Thread.currentThread())throw new AssertionError("upload not on render thread");
            ok(p.width()==7&&p.height()==3&&p.abgr()[0]==0x800000ff,"WebP pixels incl alpha");
            Identifier id=Identifier.of("test","photo_"+(++uploads));live.add(id);peak=Math.max(peak,live.size());return new GalleryTextures.Frame(id,p.width(),p.height());}
        public void destroy(GalleryTextures.Frame f){if(render!=Thread.currentThread()||!live.remove(f.texture()))throw new AssertionError("double free or wrong thread");destructions++;}
        void drain(){for(Runnable r;(r=posted.poll())!=null;)r.run();}
    }
    private static long end(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(40);}
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("gallery16-tiles-");try{run(temp);}finally{try(var files=Files.walk(temp)){for(Path p:files.sorted(Comparator.reverseOrder()).toList()){
            if(!p.toAbsolutePath().normalize().startsWith(temp))throw new AssertionError("out of fixture");Files.deleteIfExists(p);}}}
        System.out.println("GalleryThumbnailCheck PASS assertions="+assertions);
    }
    private static void run(Path profile)throws Exception{
        Path dir=Files.createDirectory(profile.resolve("screenshots"));byte[] webp=Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4TBYAAAAvBoAAEA8wE4f4n4sjAYYW7vcX0f8w");
        ok(GalleryImage.format(webp).equals("webp"),"WebP");
        var image=GalleryImage.decode(webp,8192);ok(image.getRGB(0,0)==0x80ff0000&&image.getRGB(4,1)==0xc80f1317,"verified colors");
        var thumb=GalleryImage.decode(webp,3);ok(thumb.getWidth()==3&&thumb.getHeight()==1,"bounded WebP subsampling");
        boolean fail=false;try{GalleryImage.inspect(Arrays.copyOf(webp,webp.length-1));}catch(IOException ex){fail=true;}ok(fail,"truncated WebP");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(11,7,BufferedImage.TYPE_INT_RGB),"jpeg",bytes);
        GalleryImage.Info jpeg=GalleryImage.inspect(bytes.toByteArray());ok(jpeg.width()==11&&jpeg.height()==7,"jpg codec");
        for(int i=0;i<97;i++)Files.write(dir.resolve(i+".webp"),webp);
        Surface s=new Surface();
        try(var lib=new GalleryLibrary(profile);var tx=new GalleryTextures(lib,s)){
            lib.refresh();for(long limit=end();lib.snapshot().loading()&&System.nanoTime()<limit;)Thread.sleep(10);
            List<GalleryLibrary.Entry> list=lib.snapshot().entries();ok(list.size()==97,"real index");
            for(var e:list)tx.thumbnail(e);
            Thread.sleep(150);ok(s.posted.size()<=3&&s.uploads==0,"bounded handoff, no off-thread upload");
            // Navigate away before upload: request s0..96, then strictly keep the last tile. Ready callbacks must not register stale textures.
            tx.beginFrame();var target=list.getLast();tx.thumbnail(target);tx.endFrame();s.drain();
            GalleryTextures.Frame f=null;for(long limit=end();f==null&&System.nanoTime()<limit;){Thread.sleep(2);s.drain();tx.beginFrame();f=tx.thumbnail(target);tx.endFrame();}
            ok(f!=null&&s.live.size()==1,"only visible target uploaded");
            for(var e:list){f=null;for(long limit=end();f==null&&System.nanoTime()<limit;){s.drain();f=tx.thumbnail(e);if(f==null)Thread.sleep(1);}ok(f!=null,"all visible photos decoded");}
            ok(s.peak<=48&&s.destructions>40,"bounded resident LRU");
            GalleryTextures.reloadAll();ok(s.live.isEmpty(),"resource reload freed every tile");
            tx.thumbnail(target);Thread.sleep(150);tx.close();s.drain();ok(s.live.isEmpty()&&s.uploads==s.destructions,"pending close never recreates textures");
        }s.drain();System.out.println("textures uploads="+s.uploads+" freed="+s.destructions+" peak="+s.peak+" queued_main_peak="+s.maxPosted);
    }
}