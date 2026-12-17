package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import java.util.ArrayDeque;
import java.util.function.Consumer;

/** Design-space drawing and hit geometry share the same transform. */
public final class CenterUi {
    public interface Host {
        void hit(int x,int y,int w,int h,Runnable action);
        void contentHeight(int height);
        void tab(int tab);
        void openFight(CenterData.Fight fight);
        void exportFight(CenterData.Fight fight);
        void openHud();
        void openTheme();
        void field(String key,int x,int y,int w,int h,String value,String placeholder,Consumer<String> setter);
        default void tooltip(String text) {}
    }
    private record Rect(int x,int y,int w,int h) {
        Rect intersect(Rect b) {
            int l=Math.max(x,b.x),t=Math.max(y,b.y);
            int r=Math.min(x+w,b.x+b.w),bottom=Math.min(y+h,b.y+b.h);
            return new Rect(l,t,Math.max(0,r-l),Math.max(0,bottom-t));
        }
        boolean contains(double a,double b) { return a>=x && b>=y && a<x+w && b<y+h; }
    }
    private final DrawContext ctx;
    private final Host host;
    private final int x,y,w,h,ox,oy;
    private final double mx,my;
    private final float scale;
    private final ArrayDeque<Rect> clips=new ArrayDeque<>();

    public CenterUi(DrawContext ctx,Host host,int x,int y,int w,int h,double mx,double my,float scale,int ox,int oy) {
        this.ctx=ctx;this.host=host;this.x=x;this.y=y;this.w=w;this.h=h;
        this.mx=mx;this.my=my;this.scale=scale;this.ox=ox;this.oy=oy;
    }
    public int x(){return x;} public int y(){return y;} public int w(){return w;} public int h(){return h;}
    public int mx(){return (int)Math.floor(mx);} public int my(){return (int)Math.floor(my);}
    public int x(int design){return ox+Math.round(design*scale);} public int y(int design){return oy+Math.round(design*scale);}
    public float scale(){return scale;} public DrawContext context(){return ctx;} public int accent(){return Theme.ACCENT;}
    public void fill(int x,int y,int w,int h,int color) {
        if(w>0 && h>0) ctx.fill(x(x),y(y),x(x+w),y(y+h),color);
    }
    public void box(int x,int y,int w,int h,int r,int color) {
        if(w>0 && h>0) Theme.rounded(ctx,x(x),y(y),x(x+w)-x(x),y(y+h)-y(y),Math.round(Math.min(r, Theme.preset==Theme.Preset.MONO?2:r)*scale),color);
    }
    public void panel(int x,int y,int w,int h,int radius,int fill,int outline) {
        box(x,y,w,h,radius,fill);
        int gui=MinecraftClient.getInstance().getWindow().getScaleFactor();
        int r=Math.round((Theme.preset==Theme.Preset.MONO?Math.min(radius,2):radius)*scale);
        Theme.hairline(ctx,x(x),y(y),x(x+w)-x(x),y(y+h)-y(y),r,Math.round(gui*scale),outline);
    }
    public void chevronDown(int x,int y,int color) {
        float old=UiFont.scale(); UiFont.setScale(scale);
        try { UiFont.CROSS_ICON.drawCenteredY(ctx,MinecraftClient.getInstance().textRenderer,"\ue5cf",
                    x(x),y(y),color); }
        finally { UiFont.setScale(old); }
    }

    public void line(int x1,int y1,int x2,int y2,int color) {
        int a=x(x1),b=y(y1),c=x(x2),d=y(y2);
        if(b==d){ctx.fill(Math.min(a,c),b,Math.max(a,c)+1,b+1,color);return;}
        if(a==c){ctx.fill(a,Math.min(b,d),a+1,Math.max(b,d)+1,color);return;}
        int dx=Math.abs(c-a),dy=-Math.abs(d-b),sx=a<c?1:-1,sy=b<d?1:-1,err=dx+dy;
        while(true){
            ctx.fill(a,b,a+1,b+1,color);
            if(a==c && b==d) break;
            int e=2*err;
            if(e>=dy){err+=dy;a+=sx;}
            if(e<=dx){err+=dx;b+=sy;}
        }
    }
    private static UiFont font(int size) {
        if(size<=10)return UiFont.SMALL;
        if(size<=11)return UiFont.TAB;
        if(size<=12)return UiFont.CENTER_12;
        if(size<=13)return UiFont.CENTER_13;
        if(size<=14)return UiFont.TITLE;
        if(size<=16)return UiFont.CENTER_16;
        if(size<=18)return UiFont.CENTER_18;
        if(size<=21)return UiFont.CENTER_20;
        if(size<=24)return UiFont.CROSS_TITLE;
        if(size<=29)return UiFont.CENTER_28;
        return UiFont.CENTER_34;
    }
    private static String display(String value) {
        if(value==null || value.isEmpty())return "";
        StringBuilder b=new StringBuilder(Math.min(value.length(),256));
        value.codePoints().limit(256).forEach(cp->{
            if(Character.isISOControl(cp) || Character.getType(cp)==Character.FORMAT)b.append(' ');
            else if(cp>=0xd800 && cp<=0xdfff)b.append('\uFFFD');
            else b.appendCodePoint(cp);
        });
        if(value.codePointCount(0,value.length())>256)b.append('…');
        return b.toString();
    }
    public int textWidth(String value,int size) {
        float old=UiFont.scale(); UiFont.setScale(scale);
        try{return (int)Math.ceil(font(size).width(MinecraftClient.getInstance().textRenderer,display(value))/scale);}
        finally{UiFont.setScale(old);}
    }
    public void text(int x,int y,String msg,int maxW,int size,int color){draw(x,y,msg,maxW,size,color,0);}
    public void center(int x,int y,String msg,int maxW,int size,int color){draw(x,y,msg,maxW,size,color,1);}
    public void right(int x,int y,String msg,int maxW,int size,int color){draw(x,y,msg,maxW,size,color,2);}
    private void draw(int x,int y,String msg,int maxW,int size,int color,int align) {
        if(maxW<=0)return;
        float old=UiFont.scale();UiFont.setScale(scale);
        try{
            UiFont font=font(size);
            var tr=MinecraftClient.getInstance().textRenderer;
            String value=display(msg);
            int budget=x(x+maxW)-x(x);
            int tw=font.width(tr,value);
            if(tw>budget){
                if(font.width(tr,"…")>budget)return;
                int cp=value.codePointCount(0,value.length()),lo=0,hi=cp;
                while(lo<hi){
                    int mid=(lo+hi+1)/2;
                    if(font.width(tr,value.substring(0,value.offsetByCodePoints(0,mid))+"…")<=budget)lo=mid;
                    else hi=mid-1;
                }
                value=value.substring(0,value.offsetByCodePoints(0,lo))+"…";
                tw=font.width(tr,value);
            }
            int left=x(x)+(align==1?(budget-tw)/2:align==2?budget-tw:0);
            font.draw(ctx,tr,value,left,y(y),color);
        }finally{UiFont.setScale(old);}
    }
    public void pushClip(int x,int y,int w,int h){
        Rect a=new Rect(x,y,Math.max(0,w),Math.max(0,h));
        if(!clips.isEmpty())a=a.intersect(clips.peek());
        clips.push(a);ctx.enableScissor(x(a.x),y(a.y),x(a.x+a.w),y(a.y+a.h));
    }
    public void popClip(){if(!clips.isEmpty()){ctx.disableScissor();clips.pop();}}
    public boolean hover(int x,int y,int w,int h){
        Rect r=new Rect(x,y,w,h);
        return (clips.isEmpty()?r:r.intersect(clips.peek())).contains(mx,my);
    }
    public void hit(int x,int y,int w,int h,Runnable action){
        Rect r=new Rect(x,y,w,h);
        if(!clips.isEmpty())r=r.intersect(clips.peek());
        if(r.w>0 && r.h>0)host.hit(r.x,r.y,r.w,r.h,action);
    }
    public void click(int x,int y,int w,int h,Runnable action){hit(x,y,w,h,action);}
    public void button(int x,int y,int w,int h,String label,Runnable action){
        panel(x,y,w,h,7,hover(x,y,w,h)?Theme.mix(Theme.SURFACE_ALT,Theme.ACCENT,.15f):Theme.SURFACE_ALT,Theme.BORDER);
        center(x+8,y+(h-16)/2,label,w-16,13,Theme.TEXT);
        hit(x,y,w,h,action);
    }
    public void contentHeight(int value){host.contentHeight(value);}
    public void tab(int value){host.tab(value);}
    public void openFight(CenterData.Fight fight){host.openFight(fight);}
    public void exportFight(CenterData.Fight fight){host.exportFight(fight);}
    public void openHud(){host.openHud();}
    public void openTheme(){host.openTheme();}
    public void tooltip(String text){host.tooltip(text);}
    public void field(String key,int x,int y,int w,int h,String value,String placeholder,Consumer<String> setter){
        Rect r=new Rect(x,y,w,h);
        if(!clips.isEmpty()&&!r.equals(r.intersect(clips.peek())))return;
        host.field(key,x,y,w,h,value,placeholder,setter);
    }
}
