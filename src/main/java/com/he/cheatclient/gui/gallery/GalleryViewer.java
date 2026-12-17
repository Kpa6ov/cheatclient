package com.he.cheatclient.gui.gallery;

import com.he.cheatclient.gallery.GalleryActions;
import com.he.cheatclient.gallery.GalleryLibrary;
import com.he.cheatclient.gallery.GalleryTextures;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static com.he.cheatclient.gui.gallery.ViewerLayout.Control.*;
import static org.lwjgl.glfw.GLFW.*;

/** The navigation order is frozen on entry; image data is never retained in that list. */
public final class GalleryViewer extends Screen {
    private final GalleryLibrary library;
    private final GalleryActions actions;
    private final List<UUID> order;
    private final Consumer<UUID> onReturn;
    private final ViewerLayout.Viewport view = new ViewerLayout.Viewport();
    private final float[] hover = new float[ViewerLayout.Control.values().length];
    private GalleryTextures textures;
    private int index;
    private boolean expanded, dragging, dragged, escapeDown, closing;
    private double pressX, pressY;
    private long lastFrame, messageUntil;
    private String message = "";
    private String titleSource, titleCached = "";
    private UiFont titleFace;
    private int titleBudget, titleDensity;
    private float titleScale;

    public GalleryViewer(GalleryLibrary library, GalleryActions actions, List<GalleryLibrary.Entry> filtered,
                         UUID selected, Consumer<UUID> onReturn) {
        super(Text.literal("Просмотр скриншота"));
        this.library = Objects.requireNonNull(library);
        this.actions = Objects.requireNonNull(actions);
        this.onReturn = Objects.requireNonNull(onReturn);
        this.order = filtered.stream().map(GalleryLibrary.Entry::id).distinct().toList();
        this.index = order.isEmpty() ? -1 : Math.max(0, order.indexOf(selected));
    }

    private UUID selected() { return index < 0 ? null : order.get(index); }
    private GalleryLibrary.Entry entry() { return index < 0 ? null : library.find(selected()); }
    private ViewerLayout layout() {
        return new ViewerLayout(width, height, client.getWindow().getScaleFactor(), Theme.uiScale, expanded);
    }

    @Override protected void init() {
        if (textures == null) textures = new GalleryTextures(library);
        dragging = false;
    }
    @Override public void tick() { library.poll(); }
    @Override public boolean shouldPause() { return false; }
    @Override public void removed() {
        dragging = false;
        if (textures != null) { textures.close(); textures = null; }
        super.removed();
    }
    @Override public void close() {
        if (!closing) { closing = true; onReturn.accept(selected()); }
    }

    @Override public void render(DrawContext c, int mx, int my, float delta) {
        ViewerLayout l = layout();
        long now = System.nanoTime();
        float elapsed = lastFrame == 0 ? 0 : (float)Math.clamp((now-lastFrame)/150_000_000d,0d,1d);
        lastFrame = now;
        float old = UiFont.scale();
        UiFont.setScale(l.scale);
        try {
            c.fill(0,0,width,height,Theme.alpha(Theme.BACKGROUND,255));
            GalleryLibrary.Entry e = entry();
            GalleryTextures.Frame frame = e == null ? null : textures.original(e);
            ViewerLayout.Rect area = l.canvas;
            if (frame == null) {
                if(e == null) textures.clearOriginal();
                String state = e == null ? "Снимок больше недоступен" : textures.failedOriginal(e)
                        ? "Не удалось открыть изображение" : "Загрузка изображения…";
                UiFont.CENTER_13.drawCenteredY(c,textRenderer,state,area.cx(),area.cy(),Theme.TEXT_DIM);
            } else {
                ViewerLayout.Rect img = view.image(area,frame.width(),frame.height());
                c.enableScissor(area.x(),area.y(),area.right(),area.bottom());
                try {
                    c.drawTexture(RenderPipelines.GUI_TEXTURED,frame.texture(),img.x(),img.y(),0f,0f,
                            img.w(),img.h(),frame.width(),frame.height(),frame.width(),frame.height());
                } finally { c.disableScissor(); }
            }
            c.fill(0,0,width,l.toolbar.bottom(),Theme.alpha(Theme.HEADER,expanded ? 220 : 247));
            ViewerLayout.Rect t = l.title;
            String pos = (index + 1) + " / " + order.size();
            int gap=l.dp(l.compact?5:12),reserved=UiFont.CENTER_12.width(textRenderer,pos)+gap;
            UiFont titleFont=l.compact?UiFont.CENTER_13_BOLD:UiFont.CENTER_16;
            int maxName=Math.max(0,Math.min((int)(width*.4),t.w()-reserved));
            String name=displayName(titleFont,e==null?"Снимок недоступен":e.name(),maxName);
            titleFont.drawBaseline(c,textRenderer,name,t.x(),t.cy()+titleFont.capHeight()/2,Theme.TEXT);
            if(t.w()>=reserved) UiFont.CENTER_12.drawBaseline(c,textRenderer,pos,t.x()+titleFont.width(textRenderer,name)+gap,
                    t.cy()+UiFont.CENTER_12.capHeight()/2,Theme.TEXT_DIM);
            for (var b : ViewerLayout.Control.values()) {
                var rect = l.box(b);
                boolean enabled = enabled(b,e);
                float target = rect.has(mx,my) && enabled ? 1f : 0f;
                hover[b.ordinal()] += Math.clamp(target-hover[b.ordinal()],-elapsed,elapsed);
                button(c,l,b,rect,e,enabled,hover[b.ordinal()]);
            }
            if (messageUntil > now) {
                String s=UiFont.CENTER_12.trim(textRenderer,message,Math.max(1,width-l.dp(60)));
                int tw=UiFont.CENTER_12.width(textRenderer,s), cy=l.toolbar.bottom()+l.dp(20);
                Theme.rounded(c,(width-tw)/2-l.dp(9),cy-l.dp(12),tw+l.dp(18),l.dp(24),l.dp(7),Theme.alpha(Theme.HEADER,245));
                UiFont.CENTER_12.drawCenteredY(c,textRenderer,s,width/2,cy,Theme.TEXT);
            }
        } finally { UiFont.setScale(old); }
    }

    // The title may be a long Unicode file name. Preserve surrogate pairs and only measure it again
    // when the image or the pixel grid changes, not once per rendered frame.
    private String displayName(UiFont font,String source,int budget) {
        float s=UiFont.scale(); int density=client.getWindow().getScaleFactor();
        if(source.equals(titleSource) && font==titleFace && budget==titleBudget && s==titleScale && density==titleDensity)
            return titleCached;
        titleSource=source; titleFace=font; titleBudget=budget; titleScale=s; titleDensity=density;
        if(font.width(textRenderer,source)<=budget) return titleCached=source;
        int room=budget-font.width(textRenderer,"…");
        if(room<0) return titleCached="";
        int low=0, high=source.codePointCount(0,source.length());
        while(low<high){
            int mid=(low+high+1)>>>1;
            String prefix=source.substring(0,source.offsetByCodePoints(0,mid));
            if(font.width(textRenderer,prefix)<=room)low=mid; else high=mid-1;
        }
        return titleCached=source.substring(0,source.offsetByCodePoints(0,low))+"…";
    }

    private boolean enabled(ViewerLayout.Control b,GalleryLibrary.Entry e) {
        return switch(b) {
            case PREV,NEXT -> order.size()>1;
            case STAR,COPY,SAVE,PLUS,MINUS,FIT -> e!=null;
            default -> true;
        };
    }

    private void button(DrawContext c,ViewerLayout l, ViewerLayout.Control b, ViewerLayout.Rect r,
                        GalleryLibrary.Entry e,boolean enabled,float hover) {
        if (b == PERCENT) {
            UiFont.CENTER_13.drawCenteredY(c,textRenderer,Math.round(view.zoom*100)+"%",r.cx(),r.cy(),Theme.TEXT);
            return;
        }
        boolean on=b==STAR && e!=null && e.favorite() || b==EXPAND && expanded;
        int color=enabled?(on?(b==STAR?0xffffd370:Theme.ACCENT):Theme.TEXT):Theme.TEXT_DIM;
        int bg=Theme.mix(Theme.SURFACE_ALT,Theme.HEADER,0.28f);
        Theme.rounded(c,r.x(),r.y(),r.w(),r.h(),l.dp(9),Theme.alpha(bg,b==PREV||b==NEXT?205:245));
        Theme.hairline(c,r.x(),r.y(),r.w(),r.h(),l.dp(9),1,Theme.mix(Theme.BORDER,Theme.ACCENT,hover));
        String glyph=switch(b) {
            case STAR -> on?"\ue838":"\ue83a";
            case COPY -> "\ue14d";
            case SAVE -> "\ue2c4";
            case EXIT -> "\ue5cd";
            case PREV -> "\ue5cb";
            case NEXT -> "\ue5cc";
            case MINUS -> "−";
            case PLUS -> "+";
            case FIT -> "Вписать";
            case EXPAND -> expanded?"\ue5d1":"\ue5d0";
            default -> "";
        };
        UiFont font=b==FIT?UiFont.CENTER_12:b==PLUS||b==MINUS?UiFont.CLOSE:UiFont.CROSS_ICON;
        font.drawCenteredY(c,textRenderer,glyph,r.cx(),r.cy(),color);
    }

    private void move(int step) {
        if(order.size()<2) return;
        for(int i=1;i<=order.size();i++) {
            int other=ViewerLayout.wrap(index,step*i,order.size());
            if(other==index) return;
            if(library.find(order.get(other))==null) continue;
            index=other; dragging=false; view.fit(); textures.clearOriginal(); messageUntil=0; return;
        }
    }

    private void zoom(double factor,double x,double y) {
        GalleryLibrary.Entry e=entry();
        if(e!=null)view.scale(factor,layout().canvas,e.width(),e.height(),x,y);
    }

    private void feedback(CompletableFuture<GalleryActions.Result> future) {
        var mc=client;
        future.whenComplete((result,err)->mc.execute(()->{
            if(mc.currentScreen!=this || closing) return;
            message=err!=null||result==null?"Действие не выполнено":result.message();
            messageUntil=System.nanoTime()+3_000_000_000L;
        }));
    }

    private void activate(ViewerLayout.Control b,ViewerLayout l) {
        var e=entry();
        if(!enabled(b,e))return;
        switch(b) {
            case EXIT -> close();
            case PREV -> move(-1);
            case NEXT -> move(1);
            case EXPAND -> {expanded=!expanded;dragging=false;}
            case STAR -> library.favorite(e,!e.favorite());
            case COPY -> feedback(actions.copy(e));
            case SAVE -> feedback(actions.saveAs(e));
            case MINUS -> zoom(.8,l.canvas.cx(),l.canvas.cy());
            case PLUS -> zoom(1.25,l.canvas.cx(),l.canvas.cy());
            case FIT -> view.fit();
            default -> {}
        }
    }

    @Override public boolean mouseClicked(Click click,boolean doubled) {
        if(click.button()!=0||closing)return true;
        var l=layout();var b=l.hit(click.x(),click.y());
        if(b!=null){activate(b,l);return true;}
        if(!l.toolbar.has(click.x(),click.y()) && !l.box(PERCENT).has(click.x(),click.y())
                && l.canvas.has(click.x(),click.y()) && entry()!=null) {
            dragging=true;dragged=false;pressX=click.x();pressY=click.y();
        }
        return true;
    }
    @Override public boolean mouseDragged(Click click,double dx,double dy) {
        if(click.button()==0 && dragging){
            if(Math.hypot(click.x()-pressX,click.y()-pressY)>=layout().scale*4) dragged=true;
            var e=entry();
            if(e!=null && dragged)view.drag(dx,dy,layout().canvas,e.width(),e.height());
        }
        return true;
    }
    @Override public boolean mouseReleased(Click click) {
        if(click.button()==0 && dragging){
            dragging=false;
            if(!dragged && Math.hypot(click.x()-pressX,click.y()-pressY)<layout().scale*4){
                if(view.zoom>1)view.fit();else zoom(2,click.x(),click.y());
            }
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        var l=layout();
        if(!closing && l.canvas.has(x,y) && !l.toolbar.has(x,y) && vertical!=0)
            zoom(Math.pow(1.18,Math.clamp(vertical,-8d,8d)),x,y);
        return true;
    }
    @Override public boolean keyPressed(KeyInput input){
        if(closing)return true;
        switch(input.key()){
            case GLFW_KEY_ESCAPE -> escapeDown=true; // close on release, so a held Esc cannot dismiss the parent
            case GLFW_KEY_LEFT -> move(-1);
            case GLFW_KEY_RIGHT -> move(1);
            case GLFW_KEY_EQUAL,GLFW_KEY_KP_ADD -> activate(PLUS,layout());
            case GLFW_KEY_MINUS,GLFW_KEY_KP_SUBTRACT -> activate(MINUS,layout());
            case GLFW_KEY_0,GLFW_KEY_KP_0 -> view.fit();
            default -> { return super.keyPressed(input); }
        }
        return true;
    }
    @Override public boolean keyReleased(KeyInput input) {
        if(input.key()==GLFW_KEY_ESCAPE && escapeDown){escapeDown=false;close();return true;}
        return super.keyReleased(input);
    }
}
