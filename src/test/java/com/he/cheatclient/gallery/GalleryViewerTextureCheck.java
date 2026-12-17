package com.he.cheatclient.gallery;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

/** Real PNG decode on worker, manually advanced render queue; never touches a real GPU or profile. */
public final class GalleryViewerTextureCheck {
    private static void req(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    private static void await(BooleanSupplier done)throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
        while(!done.getAsBoolean()){if(System.nanoTime()>end)throw new AssertionError("worker deadline");Thread.sleep(4);}
    }
    private static class Surface implements GalleryTextures.Surface {
        final Thread render=Thread.currentThread();
        final BlockingQueue<Runnable> jobs=new LinkedBlockingQueue<>();
        int uploads,destroys,live,maxLive,rgba;
        public void execute(Runnable job){jobs.add(job);}
        public GalleryTextures.Frame upload(GalleryTextures.Pixels p){
            req(Thread.currentThread()==render,"wrong upload thread");uploads++;maxLive=Math.max(maxLive,++live);
            rgba=p.abgr()[0];return new GalleryTextures.Frame(null,p.width(),p.height());
        }
        public void destroy(GalleryTextures.Frame f){req(Thread.currentThread()==render&&live>0,"invalid destroy");live--;destroys++;}
        void one()throws Exception {Runnable r=jobs.poll(12,TimeUnit.SECONDS);req(r!=null,"missing completion");r.run();}
        void pending()throws Exception {await(()->!jobs.isEmpty());}
        void drain(){for(Runnable r;(r=jobs.poll())!=null;)r.run();}
    }
    public static void main(String[] args)throws Exception {
        Path temp=Files.createTempDirectory("gallery-viewer-check-");
        Path screens=Files.createDirectory(temp.resolve("screenshots"));
        Path a=screens.resolve("портрет.png"),b=screens.resolve("панорама.png");
        create(a,37,93,0x80613019);create(b,159,38,0xff152433);
        try(GalleryLibrary library=new GalleryLibrary(temp)){
            library.refresh();await(()->library.snapshot().entries().size()==2);
            var portrait=library.snapshot().entries().stream().filter(e->e.name().equals(a.getFileName().toString())).findFirst().orElseThrow();
            var wide=library.snapshot().entries().stream().filter(e->e.name().equals(b.getFileName().toString())).findFirst().orElseThrow();
            Surface surface=new Surface();
            try(GalleryTextures tex=new GalleryTextures(library,surface)){
                req(tex.original(portrait)==null,"initially loading");surface.pending();
                // Stale render completion exists but must not upload after rapid navigation.
                for(int i=0;i<100;i++){tex.original(i%2==0?wide:portrait);}
                tex.original(wide);
                await(()->{surface.drain();return tex.original(wide)!=null;});
                var shown=tex.original(wide);
                req(shown.width()==159&&shown.height()==38&&surface.uploads==1&&surface.live==1,"latest image");
                req(surface.rgba==0xff332415,"wide ABGR");
                req(tex.original(portrait)==null&&surface.live==0,"eager release of previous GPU slot");
                surface.one();
                var now=tex.original(portrait);req(now.width()==37&&now.height()==93&&surface.rgba==0x80193061,"portrait exact alpha");
                GalleryTextures.reloadAll();req(surface.live==0,"resource reload releases slot");
                tex.original(portrait);surface.pending();GalleryTextures.reloadAll();surface.one();
                req(surface.live==0&&surface.uploads==2,"no stale upload after reload");
                tex.original(portrait);surface.pending();
                Files.delete(a);library.refresh();await(()->library.find(portrait.id())==null);surface.one();
                req(surface.live==0&&tex.original(portrait)==null,"removed file never resurrected");
                tex.original(wide);surface.pending();tex.close();surface.one();
                req(surface.live==0&&surface.uploads==surface.destroys&&surface.maxLive==1,"no stale upload after close");
            }
            System.out.printf("GalleryViewerTextureCheck PASS: 100 fast switches, PNG RGBA verified, uploads=%d destroys=%d maxLive=%d; reload, vanished file and close during decode completion%n",surface.uploads,surface.destroys,surface.maxLive);
        }finally{
            Files.deleteIfExists(a);Files.deleteIfExists(b);
            // Only the two unique test files are deleted. Do not recurse or erase unknown metadata.
            try{Files.delete(screens);Files.delete(temp);}catch(DirectoryNotEmptyException ignored){}
        }
    }
    private static void create(Path p,int w,int h,int argb)throws Exception{
        BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0,0,argb);req(ImageIO.write(img,"png",p.toFile()),"PNG writer missing");
    }
}
