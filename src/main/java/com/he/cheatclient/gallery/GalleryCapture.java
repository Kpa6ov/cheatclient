package com.he.cheatclient.gallery;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.module.render.Notifications;
import com.he.cheatclient.statistics.Statistics;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.gui.screen.ChatScreen;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;

/** Bridges one vanilla successful save to one indexed entry and a card owned by Notifications. */
public final class GalleryCapture {
    private static final GalleryReceipt.Order ORDER = new GalleryReceipt.Order();
    private GalleryCapture() {}

    public static void install() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> Notifications.tickScreenshot());
        HudRenderCallback.EVENT.register((context, counter) -> {
            if (MinecraftClient.getInstance().currentScreen == null) Notifications.renderScreenshot(context);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            ScreenEvents.afterRender(screen).register((s, context, x, y, delta) -> {
                if (client.currentScreen == s) Notifications.renderScreenshot(context);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) ->
                !(s instanceof ChatScreen) || client.currentScreen != s || client.mouse.isCursorLocked() || client.getOverlay() != null
                    || !Notifications.clickScreenshot(click.x(), click.y(), click.button()));
        });
    }

    /** Must be called on the render thread; rendering merely opens a toast, never the cursor. */
    public static boolean canNotify() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options == null || client.options.hudHidden
                || client.getOverlay() != null || CheatClient.MODULES == null) return false;
        Notifications module = CheatClient.MODULES.get(Notifications.class);
        return module != null && module.isEnabled();
    }

    /** Capture scope at keypress, not on the writing thread or when the index eventually responds. */
    public static Consumer<Text> wrap(Consumer<Text> vanilla) {
        try {
            MinecraftClient client = MinecraftClient.getInstance();
            GalleryLibrary library = GalleryRuntime.library();
            if (library == null) return vanilla;
            // Do not register, index or reroute ordinary vanilla screenshots from unsupported/network roots.
            try { GalleryFiles.local(library.root()); } catch(java.io.IOException unsupported){return vanilla;}
            GalleryLibrary.FightLink link = Statistics.galleryFight(client);
            return new Receipt(client,library,link,canNotify(),vanilla);
        } catch (RuntimeException unavailable) { return vanilla; }
    }

    private static final GalleryShotFile.Names NAMES = new GalleryShotFile.Names();

    @FunctionalInterface public interface PngEncoder {
        boolean encode(java.nio.channels.WritableByteChannel channel) throws java.io.IOException;
    }
    /** This object travels in the unmodified vanilla capture through its GPU and IO callbacks. */
    public static final class Receipt implements Consumer<Text> {
        private final GalleryLibrary library;
        private final GalleryShotFile.Reservation reserved;
        private final Consumer<Text> finished;
        private GalleryShotFile.Output published;
        private Path vanillaTarget;
        Receipt(MinecraftClient client,GalleryLibrary library,GalleryLibrary.FightLink link,boolean eligible,Consumer<Text> vanilla) {
            this.library=library;

            reserved=NAMES.reserve(net.minecraft.util.Util.getFormattedCurrentTime());
            finished=GalleryReceipt.<Text,GalleryLibrary.Entry>wrap(ORDER,eligible,vanilla,m->savedPath(m,library.root()),
                (path,done)->{
                    GalleryShotFile.Output output=published;
                    if(output==null || output.fileId()==null || !path.equals(output.path())){done.accept(null);return;}
                    library.savedExact(path,link,output.sha(),output.fileId(),done);
                },client::execute,entry->Notifications.screenshot(library,entry));
        }
        public String preferredName() { return reserved.name(0); }
        /** Only called inside vanilla's normal IO worker and error/NativeImage.close boundary. */
        public void write(java.io.File suggested,PngEncoder encode)throws java.io.IOException {
            Path original=suggested.toPath().toAbsolutePath().normalize();
            if (!library.root().toAbsolutePath().normalize().equals(original.getParent()))
                throw new java.io.IOException("Неверная папка снимков");
            vanillaTarget=original;
            published=GalleryShotFile.write(original.getParent(),reserved,encode::encode);
        }
        @Override public void accept(Text message) {
            if(published!=null && vanillaTarget.equals(savedPath(message,library.root()))) {
                // Preserve vanilla translation, underlining and open-file action with the actual winner.
                Path file=published.path();
                Text name=Text.literal(file.getFileName().toString()).formatted(net.minecraft.util.Formatting.UNDERLINE)
                    .styled(style->style.withClickEvent(new ClickEvent.OpenFile(file.toFile().getAbsoluteFile())));
                finished.accept(Text.translatable("screenshot.success",name));
            } else {
                // A failed write is NOT a successful save, and never attaches to an existing path.
                finished.accept(message);
            }
        }
    }

    /** Strict typed success from this single invocation; a translated filename or a timestamp is not evidence. */
    static Path savedPath(Text text, Path root) {
        if (text == null || root == null || !(text.getContent() instanceof TranslatableTextContent translated)
                || !"screenshot.success".equals(translated.getKey())) return null;
        Object[] args = translated.getArgs();
        if (args.length != 1 || !(args[0] instanceof Text arg)
                || !(arg.getStyle().getClickEvent() instanceof ClickEvent.OpenFile open)) return null;
        try {
            Path path = Path.of(open.path());
            if (!path.isAbsolute() || !path.equals(path.normalize()) || path.getParent() == null
                    || !path.getParent().equals(root.toAbsolutePath().normalize())
                    || !path.getFileName().toString().equals(arg.getString())) return null;
            return path;
        } catch (InvalidPathException unavailable) { return null; }
    }

    public enum Action { OPEN, COPY, SAVE, DISMISS }
    /** The same painted transform supplies all pointer hit targets, including the entry animation. */
    public record Rect(float x, float y, float w, float h) {
        boolean contains(double a, double b) { return a >= x && a < x+w && b >= y && b < y+h; }
    }

    static final int WIDTH=353, HEIGHT=120;
    static final long LIFETIME=5_000_000_000L;
    static final class Layout {
        final float left, top, scale;
        Layout(int w,int h,double density,float zoom,long age) {
            float preferred = Math.clamp(zoom,.65f,1.5f)/(float)Math.max(1.,density);
            scale=Math.max(.001f,Math.min(preferred, Math.min(w/(WIDTH+44f),h/(HEIGHT+44f))));
            double slide=1.-Math.clamp(age/200_000_000d,0.,1.);
            left=w-(WIDTH+22)*scale+(float)(20*slide*slide*scale);
            top=22*scale;
        }
        Rect local(Action action) {
            return switch(action) {
                case OPEN -> new Rect(14,76,233,31);
                case COPY -> new Rect(255,76,38,31);
                case SAVE -> new Rect(301,76,38,31);
                case DISMISS -> new Rect(309,22,30,31);
            };
        }
        Rect hit(Action a) { Rect r=local(a);return new Rect(left+r.x*scale,top+r.y*scale,r.w*scale,r.h*scale); }
    }

    /** A single screenshot card replaces the previous screenshot card, without touching unrelated notifications. */
    public static final class Toast implements AutoCloseable {
        private final GalleryLibrary library;
        private final GalleryLibrary.Entry entry;
        private final GalleryTextures textures;
        private final long started=System.nanoTime();
        private boolean closed;
        private Layout painted;
        private Screen paintedScreen;
        private int paintedW,paintedH;
        public Toast(GalleryLibrary library,GalleryLibrary.Entry entry) {
            this.library=library; this.entry=entry; textures=new GalleryTextures(library);
        }
        public UUID id() { return entry.id(); }
        public boolean expired() { return closed || System.nanoTime()-started >= LIFETIME; }
        public Rect rect(Action action) { return painted==null ? null : painted.hit(action); }

        public boolean click(double x,double y,int button) {
            MinecraftClient client=MinecraftClient.getInstance();
            if (expired() || !canNotify() || button!=0 || painted==null || paintedScreen==null
                    || !(paintedScreen instanceof ChatScreen) || paintedScreen!=client.currentScreen || client.mouse.isCursorLocked()
                    || paintedW!=client.getWindow().getScaledWidth() || paintedH!=client.getWindow().getScaledHeight()) return false;
            for (Action a:Action.values()) if (painted.hit(a).contains(x,y)) {
                if (a==Action.DISMISS) Notifications.clearScreenshot();
                else {
                    GalleryLibrary.Entry now=library.find(id());
                    if (now==null || !now.stamp().equals(entry.stamp())) {
                        Notifications.clearScreenshot(); Notifications.push("Снимок недоступен"); return true;
                    }
                    if(a==Action.OPEN) {
                        Screen parent=client.currentScreen;
                        Notifications.clearScreenshot();
                        GalleryRuntime.open(parent, id());
                    } else {
                        var result = a==Action.COPY ? GalleryRuntime.actions().copy(now) : GalleryRuntime.actions().saveAs(now);
                        result.whenComplete((v,err)->client.execute(()->{
                            if(canNotify()) Notifications.push(err!=null || v==null ? "Не удалось выполнить действие со снимком" : v.message());
                        }));
                    }
                }
                return true;
            }
            return false;
        }

        public void render(DrawContext c) {
            if(expired()) return;
            MinecraftClient client=MinecraftClient.getInstance();
            int w=client.getWindow().getScaledWidth(), h=client.getWindow().getScaledHeight();
            long age=System.nanoTime()-started;
            Layout l=new Layout(w,h,client.getWindow().getScaleFactor(),Theme.uiScale,age);
            painted=l;paintedScreen=client.currentScreen;paintedW=w;paintedH=h;
            double mx=client.mouse.getScaledX(client.getWindow()), my=client.mouse.getScaledY(client.getWindow());
            var matrices=c.getMatrices();
            float fontScale=UiFont.scale();
            matrices.pushMatrix();
            try {
                matrices.translate(l.left,l.top); matrices.scale(l.scale,l.scale);
                UiFont.setScale(1f);
                Theme.rounded(c,0,0,WIDTH,HEIGHT,13,Theme.alpha(Theme.BACKGROUND,247));
                Theme.border(c,0,0,WIDTH,HEIGHT,13,Theme.mix(Theme.BORDER,Theme.TEXT,.14f));
                Theme.rounded(c,14,13,83,52,7,Theme.SURFACE_ALT);
                GalleryTextures.Frame frame=textures.thumbnail(entry);
                if (frame!=null && frame.width()>0 && frame.height()>0) {
                    // Center-crop to 83:52; no stretch. Five horizontal slices clip the rounded image corners.
                    float f=Math.max(83f/frame.width(),52f/frame.height());
                    float sx=(frame.width()-83f/f)/2f,sy=(frame.height()-52f/f)/2f;
                    int[] cuts={0,1,3,5,47,49,51,52}, insets={5,3,1,0,1,3,5};
                    for(int i=0;i<insets.length;i++){
                        int inset=insets[i],y=cuts[i],sw=83-inset*2,sh=cuts[i+1]-y;
                        c.drawTexture(RenderPipelines.GUI_TEXTURED,frame.texture(),14+inset,13+y,
                            Math.max(0,sx+inset/f),Math.max(0,sy+y/f),sw,sh,
                            Math.max(1,Math.round(sw/f)),Math.max(1,Math.round(sh/f)),frame.width(),frame.height());
                    }
                }
                text(c,UiFont.TITLE_BOLD,"Скриншот сохранён",107,33,197,Theme.TEXT);
                text(c,UiFont.CENTER_12,entry.name(),107,51,197,Theme.TEXT_DIM);
                for(Action a:Action.values()) {
                    Rect r=l.local(a);int x=(int)r.x,y=(int)r.y,rw=(int)r.w,rh=(int)r.h;
                    boolean hover=client.currentScreen instanceof ChatScreen && !client.mouse.isCursorLocked() && l.hit(a).contains(mx,my);
                    if(a!=Action.DISMISS || hover) {
                        int fill=a==Action.OPEN?Theme.ACCENT:Theme.SURFACE_ALT;
                        Theme.rounded(c,x,y,rw,rh,8,hover?Theme.mix(fill,Theme.TEXT,.13f):fill);
                        if(a!=Action.OPEN)Theme.border(c,x,y,rw,rh,8,hover?Theme.ACCENT:Theme.BORDER);
                    }
                    int fg=a==Action.OPEN?contrast(Theme.ACCENT):hover?Theme.ACCENT:Theme.TEXT;
                    if(a==Action.OPEN){
                        int tw=UiFont.CENTER_13_BOLD.width(client.textRenderer,"Открыть галерею");
                        int ix=x+(rw-tw-22)/2;
                        icon(c,a,ix,y+rh/2-7,fg);
                        text(c,UiFont.CENTER_13_BOLD,"Открыть галерею",ix+22,UiFont.CENTER_13_BOLD.baselineInBox(y,rh),rw-22,fg);
                    } else icon(c,a,x+(rw-14)/2,y+(rh-14)/2,fg);
                }
                int remaining=Math.round((WIDTH-8)*Math.clamp(1f-age/(float)LIFETIME,0,1));
                if (remaining>0)c.fill(4,HEIGHT-3,4+remaining,HEIGHT-1,Theme.ACCENT);
            } finally {UiFont.setScale(fontScale); matrices.popMatrix();}
        }
        private static int contrast(int rgb){
            double y=.2126*linear(rgb>>16)+.7152*linear(rgb>>8)+.0722*linear(rgb);
            return y>.18?0xff171322:0xfff9f9ff;
        }
        private static double linear(int c){double n=(c&255)/255.;return n<=.04045?n/12.92:Math.pow((n+.055)/1.055,2.4);}
        private static void text(DrawContext c,UiFont font,String txt,int x,int baseline,int width,int color) {
            var tr=MinecraftClient.getInstance().textRenderer;
            font.drawBaseline(c,tr,font.trim(tr,txt,width),x,baseline,color);
        }
        private static void icon(DrawContext c,Action a,int x,int y,int col) {
            if(a==Action.OPEN) {
                for(int dy:new int[]{0,8})for(int dx:new int[]{0,8})Theme.border(c,x+dx,y+dy,6,6,1,col);
            } else if(a==Action.COPY) {
                Theme.border(c,x+1,y+1,9,10,2,col);Theme.rounded(c,x+4,y+4,10,10,2,Theme.SURFACE_ALT);Theme.border(c,x+4,y+4,10,10,2,col);
            } else if(a==Action.SAVE) {
                c.fill(x+6,y,x+8,y+9,col);
                for(int i=0;i<4;i++){c.fill(x+2+i,y+5+i,x+4+i,y+7+i,col);c.fill(x+10-i,y+5+i,x+12-i,y+7+i,col);}
                c.fill(x,y+10,x+2,y+14,col);c.fill(x+12,y+10,x+14,y+14,col);c.fill(x+1,y+12,x+13,y+14,col);
            } else for(int i=0;i<10;i++){c.fill(x+2+i,y+2+i,x+4+i,y+4+i,col);c.fill(x+11-i,y+2+i,x+13-i,y+4+i,col);}
        }
        @Override public void close() {
            if (!closed) {closed=true; painted=null; paintedScreen=null; textures.close();}
        }
    }
}
