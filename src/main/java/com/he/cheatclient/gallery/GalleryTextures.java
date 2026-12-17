package com.he.cheatclient.gallery;

import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryUtil;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Render-thread owner. Closing, reloading or replacing an entry invalidates every stale completion. */
public final class GalleryTextures implements AutoCloseable {
    public record Frame(Identifier texture,int width,int height) {}
    record Pixels(int width,int height,int[] abgr) {}
    interface Surface extends Executor {Frame upload(Pixels pixels);void destroy(Frame frame);}
    private static final Set<GalleryTextures> LIVE=Collections.newSetFromMap(new WeakHashMap<>());
    private static final AtomicLong SEQ=new AtomicLong();
    private static final int CAP=48, QUEUE=12, TILE=384;
    private static final class Slot{
        final GalleryLibrary.Entry entry; Runnable job; Frame frame; boolean failed; long touch=System.nanoTime();
        volatile boolean gone;long usedFrame;
        Slot(GalleryLibrary.Entry e){entry=e;}
        boolean matches(GalleryLibrary.Entry other){return other!=null&&other.id().equals(entry.id())&&entry.stamp().equals(other.stamp())&&entry.name().equals(other.name());}
    }
    private final GalleryLibrary library;private final Surface surface;
    private final ThreadPoolExecutor worker;
    private final LinkedHashMap<UUID,Slot> thumbs=new LinkedHashMap<>(64,.75f,true);
    private Slot original;private boolean closed;private long frame;
    private final Semaphore transfers=new Semaphore(3);
    public GalleryTextures(GalleryLibrary lib){this(lib,new MinecraftSurface());}
    GalleryTextures(GalleryLibrary lib,Surface surface){library=Objects.requireNonNull(lib);this.surface=surface;
        worker=new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(QUEUE),r->{Thread t=new Thread(r,"Screenshot Gallery decode");t.setDaemon(true);return t;});
        worker.allowCoreThreadTimeOut(true);synchronized(LIVE){LIVE.add(this);}}
    public static void reloadAll(){List<GalleryTextures> owners;synchronized(LIVE){owners=List.copyOf(LIVE);}owners.forEach(GalleryTextures::clear);}
    public static void closeAll(){List<GalleryTextures> owners;synchronized(LIVE){owners=List.copyOf(LIVE);}owners.forEach(GalleryTextures::close);}
    /** Optional viewport hint: cancel offscreen work immediately and expire only old ready tiles. */
    public void beginFrame(){frame++;}
    public void endFrame(){long now=System.nanoTime();for(var it=thumbs.entrySet().iterator();it.hasNext();){
        Slot s=it.next().getValue();if(s.usedFrame!=frame&&(s.frame==null||now-s.touch>4_000_000_000L)){it.remove();release(s);}
    }}
    public Frame thumbnail(GalleryLibrary.Entry e){
        if(closed||!library.current(e))return null;
        long now=System.nanoTime();for(var it=thumbs.entrySet().iterator();it.hasNext();){Slot s=it.next().getValue();if(now-s.touch<4_000_000_000L)break;it.remove();release(s);}
        Slot s=thumbs.get(e.id());if(s!=null&&!s.matches(e)){thumbs.remove(e.id());release(s);s=null;}
        if(s==null){
            // Bounded submission, no retry spin or allocation for offscreen results.
            if(worker.getQueue().remainingCapacity()==0)return null;
            while(thumbs.size()>=CAP){var it=thumbs.entrySet().iterator();Slot oldest=it.next().getValue();it.remove();release(oldest);}
            s=new Slot(e);thumbs.put(e.id(),s);if(!submit(s,TILE)){thumbs.remove(e.id());return null;}
        }s.touch=now;s.usedFrame=frame;return s.frame;
    }
    public boolean failedThumbnail(GalleryLibrary.Entry e){Slot s=e==null?null:thumbs.get(e.id());return s!=null&&s.matches(e)&&s.failed;}
    public Frame original(GalleryLibrary.Entry e){
        if(closed||!library.current(e)){clearOriginal();return null;}
        if(original==null||!original.matches(e)){clearOriginal();original=new Slot(e);if(!submit(original,GalleryImage.MAX_SIDE)){original=null;return null;}}
        return original.frame;
    }
    public boolean failedOriginal(GalleryLibrary.Entry e){return e!=null&&(!library.current(e)||(original!=null&&original.matches(e)&&original.failed));}
    private boolean submit(Slot slot,int maxSide){
        slot.job=()->{
            if(slot.gone)return;
            try{transfers.acquire();}catch(InterruptedException ex){Thread.currentThread().interrupt();return;}
            boolean handed=false;
            try{if(slot.gone)return;
                byte[] source=library.read(slot.entry);if(slot.gone)return;
                BufferedImage img=GalleryImage.decode(source,maxSide);if(slot.gone)return;
                int w=img.getWidth(),h=img.getHeight();int[] colors=img.getRGB(0,0,w,h,null,0,w);
                for(int i=0;i<colors.length;i++){int c=colors[i];colors[i]=(c&0xff00ff00)|((c&255)<<16)|((c>>>16)&255);}
                if(!slot.gone){surface.execute(()->{try{
                    if(slot.gone||closed||!library.current(slot.entry))return;
                    try{slot.frame=surface.upload(new Pixels(w,h,colors));}catch(RuntimeException ex){slot.failed=true;}
                }finally{transfers.release();}});handed=true;}
            }catch(java.io.IOException|RuntimeException ex){if(!slot.gone)surface.execute(()->{if(!slot.gone)slot.failed=true;});}finally{if(!handed)transfers.release();}
        };
        try{worker.execute(slot.job);return true;}catch(RejectedExecutionException ex){return false;}
    }
    private void release(Slot s){s.gone=true;if(s.job!=null)worker.remove(s.job);if(s.frame!=null){surface.destroy(s.frame);s.frame=null;}}
    public void clearOriginal(){if(original!=null){release(original);original=null;}}
    public void clear(){clearOriginal();thumbs.values().forEach(this::release);thumbs.clear();}
    @Override public void close(){if(closed)return;closed=true;clear();worker.shutdownNow();synchronized(LIVE){LIVE.remove(this);}}
    private static final class MinecraftSurface implements Surface {
        public void execute(Runnable r){MinecraftClient.getInstance().execute(r);}
        public void destroy(Frame frame){MinecraftClient.getInstance().getTextureManager().destroyTexture(frame.texture);}
        public Frame upload(Pixels p){
            Identifier id=Identifier.of("cheatclient","gallery/image_"+Long.toUnsignedString(SEQ.incrementAndGet()));
            NativeImage img=new NativeImage(NativeImage.Format.RGBA,p.width,p.height,false);
            NativeImageBackedTexture texture=null;
            try{MemoryUtil.memIntBuffer(img.imageId(),p.abgr.length).put(p.abgr);
                texture=new NativeImageBackedTexture(()->"Screenshot Gallery",img);
                ((AbstractTextureAccessor)texture).cheatclient$setSampler(RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
                MinecraftClient.getInstance().getTextureManager().registerTexture(id,texture);return new Frame(id,p.width,p.height);
            }catch(RuntimeException|Error ex){if(texture!=null)texture.close();else img.close();throw ex;}
        }
    }
}