package com.he.cheatclient.gui.gallery;

import com.he.cheatclient.gallery.*;
import com.he.cheatclient.gallery.GalleryLibrary.Entry;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import java.time.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static org.lwjgl.glfw.GLFW.*;
import static com.he.cheatclient.gui.gallery.GalleryLayout.R;
import static com.he.cheatclient.gui.UiFont.*;

public final class GalleryScreen extends Screen {
    enum Layer {PAGE,MENU,SORT,RENAME,DELETE}
    record Hit(String key,R box,Runnable run){}
    final Screen parent; final GalleryLibrary library; final GalleryActions actions;
    final List<Hit> hits=new ArrayList<>();final Set<UUID> marked=new LinkedHashSet<>();
    GalleryTextures textures; GalleryLayout layout; GalleryListing listing; GalleryListing.Grid grid;
    GalleryLibrary.Snapshot snapshot; UUID selected; List<Entry> frozen=List.of();
    Layer layer=Layer.PAGE; boolean multi,ctrl,twice,escapeHeld,dragDensity,dragField,dragFeed,dragSide,focusPending,closing;
    int tab,sort,columns=3,page,dialogScroll,menuX,menuY,sideScroll,sideMax,grabFeed,grabSide;
    double feed,feedTarget;
    String query="",toast="";
    long battleRevision=Long.MIN_VALUE; Entry menuEntry; GalleryActions.Undo undo;final ArrayDeque<GalleryActions.Undo> olderUndo=new ArrayDeque<>();
    long toastUntil,started,frameTime,hoverAt,tabAt; String hovered="";
    final ZoneId zone=ZoneId.systemDefault();LocalDate day;
    int downX,downY;String paintedLayer="";
    private final class Edit extends TextFieldWidget {
        private int anchor;
        Edit(){super(GalleryScreen.this.textRenderer,0,0,100,24,Text.literal("Поиск снимков"));}
        @Override public void setSelectionEnd(int value){super.setSelectionEnd(value);anchor=Math.clamp(value,0,getText().length());}
    }
    Edit field; boolean focus;R editBox;int fieldLeft;
    DrawContext c;R clip;int mx,my;
    public GalleryScreen(Screen parent,GalleryLibrary library,UUID focusId){
        super(Text.literal("Галерея скриншотов"));this.parent=parent;this.library=Objects.requireNonNull(library);
        this.actions=GalleryRuntime.actions();selected=focusId;focusPending=focusId!=null;
    }
    @Override public boolean shouldPause(){return false;}
    @Override public void close(){if(client!=null)client.setScreen(parent);}
    @Override protected void init(){
        if(textures==null)textures=new GalleryTextures(library);
        String retainedName=layer==Layer.RENAME&&field!=null?field.getText():null;
        field=new Edit();
        field.setMaxLength(160);field.setDrawsBackground(false);
        field.setTextPredicate(s->s.codePoints().noneMatch(n->Character.isISOControl(n)||Character.getType(n)==Character.FORMAT));
        field.setText(retainedName!=null?retainedName:layer==Layer.RENAME&&menuEntry!=null?GalleryListing.stem(menuEntry.name()):query);field.setFocused(focus);
        field.setChangedListener(s->{if(layer==Layer.PAGE){query=s;listing=null;feed=feedTarget=0;hits.clear();}});
        library.refresh();hits.clear();started=System.nanoTime();frameTime=started;
        escapeHeld=InputUtil.isKeyPressed(client.getWindow(),GLFW_KEY_ESCAPE);closing=false;
    }
    @Override public void removed(){if(textures!=null){textures.close();textures=null;}hits.clear();focus=false;
        if(field!=null)field.setFocused(false);dragDensity=dragField=dragFeed=dragSide=false;super.removed();}
    private void update(){
        library.poll();var snap=library.snapshot();LocalDate today=LocalDate.now(zone);long br=GalleryLinks.battleRevision();
        if(listing==null||snapshot==null||snap.version()!=snapshot.version()||!today.equals(day)||br!=battleRevision&&!query.isBlank()){
            var prev=listing; snapshot=snap;day=today;
            listing=new GalleryListing(snap.entries(),tab,sort,query,zone,today,e->{
                String title=GalleryLinks.battleTitle(e);return title==null?"":e.fight().server()+" "+title+" "+GalleryLinks.battleLabel(e);});
            marked.retainAll(listing.positions.keySet());groupsMarked.clear();
            if((selected==null||!listing.positions.containsKey(selected))&&(!focusPending||!snap.loading()&&!snap.entries().isEmpty())){
                int index=prev==null||selected==null?0:prev.positions.getOrDefault(selected,0);
                selected=listing.items.isEmpty()?null:listing.items.get(Math.min(index,listing.items.size()-1)).id();
                sideScroll=0;
            }
            grid=null;
        }else snapshot=snap; battleRevision=br;
    }
    private void select(Entry e){if(!e.id().equals(selected))sideScroll=0;selected=e.id();focusPending=false;}
    private Entry active(){Integer i=selected==null?null:listing.positions.get(selected);return i==null?null:listing.items.get(i);}
    private void switchTab(int value){tab=value;tabAt=System.nanoTime();listing=null;feed=feedTarget=0;clearMulti();setFocus(false);}
    private void sort(int value){sort=value;listing=null;feed=feedTarget=0;layer=Layer.PAGE;}
    private void clearMulti(){multi=false;marked.clear();groupsMarked.clear();}
    private void toggle(Entry e){multi=true;if(!marked.remove(e.id()))marked.add(e.id());select(e);}
    private void setFocus(boolean yes){focus=yes;if(field!=null)field.setFocused(yes);}
    private void message(String text,GalleryActions.Undo token){
        long now=System.nanoTime();toast=text;
        if(token!=null){if(undo!=null&&undo.remainingNanos()>0)olderUndo.addFirst(undo);undo=token;}
        olderUndo.removeIf(t->t.remainingNanos()==0);
        toastUntil=now+5_000_000_000L;
    }
    private void run(CompletableFuture<GalleryActions.Result> op){
        var mc=client;op.whenComplete((v,ex)->mc.execute(()->{
            if(ex!=null||v==null)message("Действие не выполнено",null);else message(v.message(),v.undo());
            library.refresh();hits.clear();
        }));
    }
    @Override public void render(DrawContext context,int mouseX,int mouseY,float delta){
        if(textures==null)return;var l=GalleryLayout.fit(width,height,client.getWindow().getScaleFactor(),Theme.uiScale,columns);
        if(!l.equals(layout)){layout=l;grid=null;}page=Math.clamp(page,0,l.pageMax());update();
        if(grid==null)grid=new GalleryListing.Grid(listing,l);
        if(focusPending&&selected!=null&&listing.positions.containsKey(selected)){
            int top=grid.top(selected);if(top<feedTarget||top+l.photoH()>feedTarget+l.feedH())feed=feedTarget=Math.max(0,top-20);
            focusPending=false;
        }
        int max=Math.max(0,grid.height-l.feedH());feedTarget=Math.clamp(feedTarget,0,max);feed=Math.clamp(feed,0,max);
        long now=System.nanoTime();double dt=Math.clamp((now-frameTime)/1e6,0,50);frameTime=now;feed+=(feedTarget-feed)*(1-Math.exp(-dt/45));if(Math.abs(feedTarget-feed)<.4)feed=feedTarget;
        c=context;mx=l.d(mouseX);my=l.d(mouseY);clip=new R(0,0,l.w(),l.h());hits.clear();paintedLayer=layer.name();
        float old=UiFont.scale();UiFont.setScale(l.scale());
        textures.beginFrame();try{
            c.fill(0,0,width,height,opaque(Theme.BACKGROUND));
            if(l.w()<300||l.h()<185){text(new R(0,0,l.w(),l.h()),NAME,"Увеличьте окно",Theme.TEXT,1);return;}
            chrome();feed();bottom();inspector();
            if(undo!=null&&undo.remainingNanos()==0)undo=null;while(undo==null&&!olderUndo.isEmpty()){var prior=olderUndo.removeFirst();if(prior.remainingNanos()>0)undo=prior;}
            int footerY=l.sideW()==0?l.side(page).bottom()+4:l.foot(page).bottom()+2;
            boolean warning=!snapshot.error().isBlank();
            text(new R(l.x()+2,footerY,l.outer()-4,29),CENTER_12,warning?snapshot.error():"ПКМ  Действия     ·     Esc  Назад",warning?Theme.WARNING:Theme.TEXT_DIM,0);
            if(layer!=Layer.PAGE){hits.clear();overlay();}
            if(now<toastUntil&&layer==Layer.PAGE)notice();else if(now>=toastUntil){toast="";undo=null;}
            String next="";for(int i=hits.size()-1;i>=0;i--)if(hits.get(i).box.has(mx,my)){next=hits.get(i).key;break;}
            if(!next.equals(hovered)){hovered=next;hoverAt=now;}
            long elapsed=now-started;if(elapsed<150_000_000L)c.fill(0,0,width,height,Theme.alpha(Theme.BACKGROUND,(int)(65*(1-elapsed/150e6))));
        }finally{textures.endFrame();UiFont.setScale(old);c=null;}
    }
    static int opaque(int color){return color|0xff000000;}
    int pane(){return opaque(Theme.SURFACE);}int surface(){return opaque(Theme.SURFACE_ALT);}
    int stroke(){return Theme.mix(opaque(Theme.BORDER),Theme.TEXT,.065f);}
    int tint(){return Theme.mix(pane(),Theme.ACCENT,.15f);}
    int dp(int d){return layout.px(d);}int span(int at,int len){return dp(at+len)-dp(at);}
    void box(R r,int radius,int fill,int edge){if(r.w()<1||r.h()<1||!visible(r))return;
        Theme.rounded(c,dp(r.x()),dp(r.y()),span(r.x(),r.w()),span(r.y(),r.h()),Math.max(radius>0?1:0,dp(radius)),fill);
        if(edge!=0)Theme.hairline(c,dp(r.x()),dp(r.y()),span(r.x(),r.w()),span(r.y(),r.h()),Math.max(1,dp(radius)),1,edge);}
    boolean visible(R r){R a=r.crop(clip);return a.w()>0&&a.h()>0;}
    void text(R r,UiFont f,String s,int color,int align){if(s==null||s.isEmpty()||!visible(r))return;
        int w=span(r.x(),r.w());if(w<1)return;String t=f.trim(textRenderer,s,w);
        int x=dp(r.x())+(align==1?(w-f.width(textRenderer,t))/2:align==2?w-f.width(textRenderer,t):0);
        if(f==ICONS||f==CROSS_ICON||f==CROSS_LOGO)f.drawCenteredY(c,textRenderer,t,x+f.width(textRenderer,t)/2,dp(r.cy()),color);
        else f.drawBaseline(c,textRenderer,t,x,f.baselineInBox(dp(r.y()),span(r.y(),r.h())),color);}
    void rule(int x,int y,int w){c.fill(dp(x),dp(y),dp(x+w),Math.max(dp(y)+1,dp(y+1)),stroke());}
    void hit(String id,R r,Runnable fn){R a=r.crop(clip);if(a.w()>0&&a.h()>0)hits.add(new Hit(id,a,fn));}
    void clip(R r,Runnable paint){R prev=clip;clip=r.crop(clip);if(clip.w()>0&&clip.h()>0){
        c.enableScissor(dp(clip.x()),dp(clip.y()),dp(clip.right()),dp(clip.bottom()));
        try{paint.run();}finally{c.disableScissor();clip=prev;}}else clip=prev;}
    private void button(String id,R r,String glyph,String label,int style,Runnable fn){
        boolean hot=layer==Layer.PAGE||layer.name().equals(paintedLayer);hot&=r.crop(clip).has(mx,my)&&fn!=null;
        int edge=style==1||style==2||style==4?0:stroke(),bg=style==1?Theme.ACCENT:style==2?0:style==3?tint():surface();
        if(hot){float t=id.equals(hovered)?(float)Math.clamp((System.nanoTime()-hoverAt)/120_000_000d,0,1):0;bg=Theme.mix(bg==0?pane():bg,Theme.ACCENT,.12f*t);if(style!=1&&style!=2)edge=Theme.ACCENT;}
        if(bg!=0)box(r,style==4?6:8,bg,edge);
        int fg=style==1?GalleryLayout.onAccent(Theme.ACCENT):style==3?Theme.ACCENT:style==4?Theme.DANGER:style==2?Theme.TEXT_DIM:Theme.TEXT;
        if(fn==null)fg=Theme.alpha(fg,100);
        int iw=glyph.isEmpty()?0:label.isEmpty()?r.w():Math.min(27,r.w()/3);
        if(iw>0)text(new R(r.x()+(label.isEmpty()?0:3),r.y(),iw,r.h()),CROSS_ICON,glyph,fg,1);
        if(!label.isEmpty())text(new R(r.x()+iw+4,r.y(),Math.max(0,r.w()-iw-8),r.h()),style==1?CENTER_13_BOLD:CENTER_12,label,fg,iw>0?0:1);
        if(fn!=null)hit(id,r,fn);
    }
    private void chrome(){var l=layout;var b=l.bar(page);int y=l.y()-page;
        box(new R(l.x(),y,50,50),13,tint(),Theme.alpha(Theme.ACCENT,85));text(new R(l.x(),y,50,50),CROSS_LOGO,"\ue410",Theme.ACCENT,1);
        int brandW=l.w()<=650?l.outer()-65:l.outer()-321;
        text(new R(l.x()+63,y,brandW,29),CROSS_TITLE,"Галерея скриншотов",Theme.TEXT,0);
        text(new R(l.x()+63,y+28,brandW,20),CENTER_12,"CheatClient   /   Screenshot Gallery",Theme.TEXT_DIM,0);
        int actY=l.w()<=650?y+55:y+6;int end=l.x()+l.outer();
        button("import",new R(end-218,actY,162,36),"\ue2c6","Добавить снимки",1,()->run(actions.importImages()));
        button("close",new R(end-42,actY,42,36),"\ue5cd","",0,this::close);
        R p=new R(b.x()-1,b.y()-1,b.w()+2,b.h()+l.feedH()+51);
        box(p,16,pane(),stroke());rule(b.x(),b.bottom()-1,b.w());
        int x=b.x()+12,ty=b.y()+12;int[] ww={83,126,118};String[] nm={"Все","Избранное","Сражения"};
        String[] icon={"\ue9b0","\ue83a","\uea30"};boolean tiny=b.w()<380;
        for(int i=0;i<3;i++){int j=i,w=tiny?(b.w()-24)/3:ww[i];R r=new R(x,ty,w,34);
            int bc=tab==i?tint():pane();if(tab==i||r.has(mx,my)){float phase=tabAt==0?1f:(float)Math.clamp((System.nanoTime()-tabAt)/150_000_000d,0,1);box(r,7,tab==i?Theme.mix(pane(),bc,phase):surface(),0);}
            int bw=Math.min(34,Math.max(17,dpBack(SMALL.width(textRenderer,""+listing.counts[i]))+9));
            if(!tiny)text(new R(x+6,ty,17,34),ICONS,icon[i],tab==i?Theme.ACCENT:Theme.TEXT_DIM,1);
            int inset=tiny?3:26;text(new R(x+inset,ty,w-inset-bw-4,34),CENTER_12,nm[i],tab==i?Theme.ACCENT:Theme.TEXT_DIM,0);
            R badge=new R(r.right()-bw-2,ty+7,bw,20);box(badge,4,Theme.alpha(Theme.TEXT,12),0);
            text(badge,SMALL,""+listing.counts[i],Theme.TEXT_DIM,1);hit("tab:"+i,r,()->switchTab(j));x+=w+3;}
        if(l.barH()>65){ty+=40;x=b.x()+12;}else x=Math.max(x,b.right()-361);
        int right=b.right()-12;boolean split=l.barH()>65&&b.w()>=515&&l.w()>650;int sw=Math.min(145,Math.max(88,(right-x-49)/2)),qw=Math.max(30,right-x-sw-48);
        if(split){qw=143;sw=129;}
        R q=new R(split?right-qw:x,split?ty-40:ty,qw,34);box(q,8,opaque(Theme.BACKGROUND),focus&&layer==Layer.PAGE?Theme.ACCENT:stroke());
        text(new R(q.x()+3,q.y(),24,34),ICONS,"\ue8b6",Theme.TEXT_DIM,1);
        R qb=new R(q.x()+29,q.y(),qw-35,34);if(layer==Layer.PAGE)paintField(qb,"Поиск снимков");else text(qb,NAME,query.isEmpty()?"Поиск снимков":query,Theme.TEXT_DIM,0);
        hit("query",q,()->{setFocus(true);pointField(false);dragField=true;});
        R sr=new R(split?b.x()+12:q.right()+6,ty,sw,34);
        box(sr,8,surface(),sr.has(mx,my)?Theme.ACCENT:stroke());
        text(new R(sr.x()+8,ty,sw-33,34),CENTER_12,new String[]{"Сначала новые","Сначала старые","По названию"}[sort],Theme.TEXT,0);
        text(new R(sr.right()-22,ty,18,34),ICONS,"\ue5cf",Theme.TEXT_DIM,1);hit("sort",sr,()->{layer=Layer.SORT;menuX=sr.x();menuY=sr.bottom()+4;});
        button("multi",new R(split?sr.right()+6:right-34,ty,34,34),"\ue834","",multi?3:0,()->{if(multi)clearMulti();else multi=true;});
    }
    int dpBack(int n){return Math.round(n/layout.scale());}
    private void feed(){
        var l=layout;var view=l.feed(page);int scroll=(int)feed;
        clip(view,()->{
            if(listing.items.isEmpty()){
                int y=view.y()+Math.max(14,Math.min(75,(view.h()-125)/2));
                text(new R(view.x()+12,y,view.w()-24,36),CROSS_LOGO,"\ue410",Theme.ACCENT,1);
                boolean error=snapshot.error()!=null&&!snapshot.error().isBlank();
                String title=snapshot.loading()?"Загрузка…":error?"Не удалось прочитать библиотеку":"Снимков нет";
                text(new R(view.x()+12,y+40,view.w()-24,26),CENTER_16,title,Theme.TEXT,1);
                text(new R(view.x()+12,y+66,view.w()-24,22),CENTER_12,error?snapshot.error():"Проверь поиск или добавь свои изображения.",Theme.TEXT_DIM,1);
                button("clear",new R(view.cx()-69,y+98,138,33),"",error?"Повторить":"Все снимки",0,()->{switchTab(0);setQuery("");library.refresh();});return;
            }
            int left=view.x()+l.pad(),right=view.right()-l.pad(),rh=l.rowH(),ph=l.photoH();
            // Skip entire groups and rows above the viewport; never request offscreen textures.
            int first=grid.first(scroll+Math.max(0,-view.y()));
            for(int g=first;g<listing.groups.size();g++){
                var gr=listing.groups.get(g);int groupY=view.y()+grid.starts[g]-scroll;if(groupY>=clip.bottom())break;
                int n=gr.end()-gr.start(),headerY=groupY+18;R header=new R(left,headerY,right-left,22);
                if(visible(header)){
                    int titleW=Math.min(header.w()-85,dpBack(CENTER_16.width(textRenderer,gr.title()))+4);
                    text(new R(left+2,headerY,titleW,22),CENTER_16,gr.title(),Theme.TEXT,0);
                    text(new R(left+titleW+10,headerY+1,60,22),CENTER_12,""+n,Theme.TEXT_DIM,0);
                    boolean full=allMarked(gr);
                    button("day:"+gr.start(),new R(right-89,headerY-1,89,23),"",full?"Снять выбор":"Выбрать",2,()->markGroup(gr,full));}
                int base=groupY+54,rows=(n+l.cols()-1)/l.cols();
                int start=Math.max(0,(clip.y()-base)/rh);
                for(int row=start;row<rows;row++){int yy=base+row*rh;if(yy>=clip.bottom())break;
                    for(int col=0;col<l.cols();col++){
                        int idx=gr.start()+row*l.cols()+col;if(idx>=gr.end())break;
                        int avail=right-left-(l.cols()-1)*l.gap();
                        int xx=left+col*l.gap()+col*avail/l.cols(),nxt=left+col*l.gap()+(col+1)*avail/l.cols();
                        tile(listing.items.get(idx),new R(xx,yy,nxt-xx,ph));}}
            }
            if(grid.height>view.h()){int thumb=Math.max(18,view.h()*view.h()/grid.height);
                int offset=(int)Math.round((view.h()-thumb)*feed/(grid.height-view.h()));
                R tr=new R(view.right()-5,view.y()+offset,4,thumb);
                box(tr,2,Theme.alpha(Theme.TEXT_DIM,125),0);hit("scroll",new R(tr.x()-4,tr.y(),8,thumb),()->{dragFeed=true;grabFeed=downY-tr.y();});}
        });
    }
    private Map<Integer,Boolean> groupsMarked=new HashMap<>();
    private boolean allMarked(GalleryListing.Group g){if(marked.size()<g.end()-g.start())return false;
        return groupsMarked.computeIfAbsent(g.start(),i->listing.items.subList(g.start(),g.end()).stream().allMatch(e->marked.contains(e.id())));}
    private void markGroup(GalleryListing.Group group,boolean clear){multi=true;
        for(var e:listing.items.subList(group.start(),group.end())){if(clear)marked.remove(e.id());else marked.add(e.id());}groupsMarked.clear();}
    private void tile(Entry e,R r){boolean markedHere=multi?marked.contains(e.id()):e.id().equals(selected);
        R whole=new R(r.x(),r.y(),r.w(),r.h()+25);boolean hover=whole.crop(clip).has(mx,my)&&layer==Layer.PAGE;
        if(!visible(whole))return;
        if(markedHere||hover)box(new R(r.x()-3,r.y()-3,r.w()+6,r.h()+6),12,markedHere?Theme.ACCENT:Theme.TEXT_DIM,0);
        photo(e,r);
        hit("tile:"+e.id(),whole,()->{if(ctrl||multi){toggle(e);groupsMarked.clear();}else {boolean same=e.id().equals(selected);select(e);if(twice&&same)openViewer(e);}});
        if(e.favorite()||hover)overlayButton("favorite:"+e.id(),new R(r.right()-34,r.y()+7,26,26),e.favorite()?"\ue838":"\ue83a",e.favorite()?0xffffd370:Theme.TEXT,()->library.favorite(e,!e.favorite()));
        if(hover||multi)overlayButton("check:"+e.id(),new R(r.x()+7,r.y()+7,26,26),marked.contains(e.id())?"\ue5ca":"\ue835",marked.contains(e.id())?Theme.ACCENT:Theme.TEXT,()->{toggle(e);groupsMarked.clear();});
        if(e.fight()!=null)overlayButton("fight:"+e.id(),new R(r.x()+7,r.bottom()-32,25,25),"\uea30",Theme.TEXT,()->battle(e));
        if(library.isNew(e)){R freshBox=new R(r.right()-52,r.bottom()-26,44,19);box(freshBox,4,Theme.ACCENT,0);text(freshBox,SMALL_BOLD,"Новый",GalleryLayout.onAccent(Theme.ACCENT),1);}
        int timeW=layout.w()>650&&r.w()>98?36:0;
        text(new R(r.x()+2,r.bottom()+4,r.w()-timeW-4,21),NAME,GalleryListing.stem(e.name()),markedHere?Theme.ACCENT:Theme.TEXT,0);
        if(timeW>0)text(new R(r.right()-timeW,r.bottom()+4,timeW,21),TAB,GalleryListing.CLOCK.format(GalleryListing.date(e,zone)),Theme.TEXT_DIM,2);
    }
    void overlayButton(String key,R r,String glyph,int fg,Runnable fn){box(r,6,0xda12131c,0x33ffffff);text(r,CROSS_ICON,glyph,fg,1);hit(key,r,fn);}
    void photo(Entry e,R r){box(r,10,opaque(Theme.BACKGROUND),0);if(!visible(r))return;
        var f=textures.thumbnail(e);
        if(f!=null&&f.width()>0&&f.height()>0&&r.w()>0&&r.h()>0){
            int rw=f.width(),rh=f.height();double ar=(double)r.w()/r.h();
            int regionW=Math.max(1,Math.min(rw,(int)Math.round(rh*ar))), regionH=Math.max(1,Math.min(rh,(int)Math.round(rw/ar)));
            c.drawTexture(RenderPipelines.GUI_TEXTURED,f.texture(),dp(r.x()),dp(r.y()),(rw-regionW)/2f,(rh-regionH)/2f,span(r.x(),r.w()),span(r.y(),r.h()),regionW,regionH,rw,rh);
            // Cover only the four corners, giving images the same silhouette as the reference cards.
            int rr=Math.min(9,Math.min(r.w()/2,r.h()/2));for(int y=0;y<rr;y++){
                int dx=(int)Math.round(rr-Math.sqrt(Math.max(0,rr*rr-(rr-y-.5)*(rr-y-.5))));
                if(dx<=0)continue;for(int yy:new int[]{r.y()+y,r.bottom()-y-1}){
                    c.fill(dp(r.x()),dp(yy),dp(r.x()+dx),dp(yy+1),pane());
                    c.fill(dp(r.right()-dx),dp(yy),dp(r.right()),dp(yy+1),pane());}}
        }else text(r,textures.failedThumbnail(e)?CENTER_12:CROSS_LOGO,textures.failedThumbnail(e)?"Ошибка чтения":"\ue410",Theme.TEXT_DIM,1);
        Theme.hairline(c,dp(r.x()),dp(r.y()),span(r.x(),r.w()),span(r.y(),r.h()),Math.max(1,dp(9)),1,0x26ffffff);
    }
    private void bottom(){var b=layout.foot(page);int x=b.x()+12,r=b.right()-12;rule(b.x(),b.y(),b.w());
        if(!multi){
            int slider=b.w()<455?65:88;
            text(new R(x,b.y(),Math.max(60,b.w()-slider-(b.w()<455?34:133)),b.h()),CENTER_12,"Показано "+listing.items.size()+" из "+listing.counts[0]+" · "+GalleryListing.size(listing.bytes),Theme.TEXT_DIM,0);
            if(layout.w()<=650)return; // HTML mobile breakpoint fixes two columns and hides the range.
            if(b.w()>=455)text(new R(r-slider-102,b.y(),92,b.h()),CENTER_12,"Миниатюры",Theme.TEXT_DIM,2);
            R track=new R(r-slider,b.cy()-2,slider,4);box(track,2,stroke(),0);
            int k=track.x()+(4-columns)*(track.w()-10)/2+5;box(new R(k-5,b.cy()-5,10,10),5,Theme.ACCENT,0);
            hit("density",new R(track.x()-2,b.cy()-13,slider+4,26),()->{dragDensity=true;density(downX);});
        }else{
            int cap=b.w()<400?36:b.w()<470?76:98,yy=b.cy()-15;
            text(new R(x,yy,b.w()<470?69:94,30),NAME_BOLD,"Выбрано "+marked.size(),Theme.TEXT,0);
            button("all",new R(x+(b.w()<470?67:95),yy,b.w()<470?52:92,30),"",b.w()<470?"Все":"Выбрать все",2,this::markAll);
            button("starGroup",new R(r-2*cap-36,yy,cap,30),"\ue83a",b.w()<400?"":"Избранное",0,marked.isEmpty()?null:this::favoriteGroup);
            button("delete",new R(r-cap-32,yy,cap,30),"\ue872",b.w()<400?"":"Удалить",4,marked.isEmpty()?null:()->confirm(listing.freeze(marked)));
            button("cancelSelection",new R(r-26,yy,26,30),"\ue5cd","",2,this::clearMulti);
        }}
    void density(int x){R b=layout.foot(page);int slider=b.w()<455?65:88,end=b.right()-12;
        columns=4-Math.clamp(Math.round((x-end+slider-5)*2f/(slider-10)),0,2);}
    void markAll(){multi=true;marked.addAll(listing.positions.keySet());groupsMarked.clear();}
    void favoriteGroup(){List<Entry> rows=listing.freeze(marked);if(rows.isEmpty())return;
        boolean to=rows.stream().anyMatch(e->!e.favorite());library.favorites(rows,to);}
    private int sideContent(Entry e){var r=layout.side(page);int pad=layout.w()<=1210?13:17;
        int heroH=(r.w()-2*pad)*9/16;
        return e==null?215:2*pad+49+heroH+16+68+144+(e.fight()==null?0:64)+78;}
    private void inspector(){var outer=layout.side(page);Entry e=active();int natural=sideContent(e);
        int height=layout.sideW()==0?natural:Math.min(outer.h(),natural);
        R r=new R(outer.x(),outer.y(),outer.w(),height);box(r,16,pane(),stroke());
        sideMax=Math.max(0,natural-height);sideScroll=Math.clamp(sideScroll,0,sideMax);
        clip(new R(r.x()+1,r.y()+1,r.w()-2,r.h()-2),()->{
            int p=layout.w()<=1210?13:17,x=r.x()+p,y=r.y()+p-sideScroll,w=r.w()-2*p;
            if(e==null){text(new R(x,y+61,w,40),CROSS_LOGO,"\ue410",Theme.ACCENT,1);
                text(new R(x,y+103,w,28),CENTER_12,"Выбери снимок в галерее",Theme.TEXT_DIM,1);return;}
            text(new R(x,y,w-78,28),CENTER_16,"Снимок",Theme.TEXT,0);
            button("sideFavorite",new R(x+w-65,y,28,28),e.favorite()?"\ue838":"\ue83a","",2,()->library.favorite(e,!e.favorite()));
            button("more",new R(x+w-28,y,28,28),"\ue5d3","",2,()->context(e,downX,downY));
            R hero=new R(x,y+44,w,w*9/16);photo(e,hero);hit("view",hero,()->openViewer(e));overlayButton("expand",new R(hero.right()-38,hero.bottom()-38,28,28),"\ue5d0",Theme.TEXT,()->openViewer(e));
            y=hero.bottom()+14;text(new R(x,y,w-36,29),CENTER_18,GalleryListing.stem(e.name()),Theme.TEXT,0);
            button("renameSide",new R(x+w-30,y,30,29),"\ue3c9","",2,()->rename(e));
            text(new R(x,y+31,w,21),TAB,e.name(),Theme.TEXT_DIM,0);rule(x,y+63,w);
            var dt=GalleryListing.date(e,zone);String ext=e.name().lastIndexOf('.')>=0?e.name().substring(e.name().lastIndexOf('.')+1).toUpperCase(Locale.ROOT):"";
            String label=e.fight()==null?null:GalleryLinks.battleLabel(e);
            String[] key={"Дата","Разрешение","Файл","Сервер"},values={GalleryListing.DATE.format(dt)+" · "+GalleryListing.CLOCK.format(dt),e.width()>0&&e.height()>0?e.width()+" × "+e.height():"—",ext+" · "+GalleryListing.size(e.bytes()),label==null?"—":e.fight().server()};
            String[] icons={"\ue8b5","\ue3c2","\ue24d","\ue1db"};
            y+=70;for(int i=0;i<key.length;i++){text(new R(x,y,18,31),ICONS,icons[i],Theme.TEXT_DIM,1);
                int left=Math.min(107,w/2);text(new R(x+25,y,left-25,31),CENTER_12,key[i],Theme.TEXT_DIM,0);
                text(new R(x+left,y,w-left,31),CENTER_12,values[i],Theme.TEXT,2);y+=31;}rule(x,y+5,w);y+=20;
            if(e.fight()!=null){
                R card=new R(x,y,w,47);boolean linked=GalleryLinks.canOpenBattle(e);box(card,8,opaque(Theme.BACKGROUND),stroke());
                text(new R(x+6,y,26,47),CROSS_ICON,"\uea30",Theme.ACCENT,1);
                String title=GalleryLinks.battleTitle(e);
                text(new R(x+40,y+3,w-72,22),CENTER_13_BOLD,title==null?"Сводка недоступна":title,Theme.TEXT,0);
                if(label!=null)text(new R(x+40,y+24,w-72,17),TAB,label,Theme.TEXT_DIM,0);
                if(linked){text(new R(x+w-30,y,24,47),CROSS_ICON,"\ue5cc",Theme.TEXT_DIM,1);hit("battle",card,()->battle(e));}
                y+=61;
            }
            button("copy",new R(x,y,w-90,38),"\ue14d","Копировать",1,()->run(actions.copy(e)));
            button("save",new R(x+w-82,y,37,38),"\ue2c4","",0,()->run(actions.saveAs(e)));
            button("trashOne",new R(x+w-38,y,38,38),"\ue872","",4,()->confirm(List.of(e)));
            text(new R(x,y+44,w,25),CENTER_12,"Двойной клик открывает просмотр.",Theme.TEXT_DIM,0);
        });
        if(sideMax>0){int thumb=Math.max(22,r.h()*r.h()/natural);
            R tr=new R(r.right()-5,r.y()+sideScroll*(r.h()-thumb)/sideMax,3,thumb);
            box(tr,2,Theme.alpha(Theme.TEXT_DIM,120),0);hit("sideScroll",new R(tr.x()-4,tr.y(),8,thumb),()->{dragSide=true;grabSide=downY-tr.y();});}
    }
    private void context(Entry e,int x,int y){select(e);menuEntry=e;menuX=x;menuY=y;layer=Layer.MENU;setFocus(false);}
    private void rename(Entry e){menuEntry=e;layer=Layer.RENAME;field.setText(GalleryListing.stem(e.name()));field.setCursorToEnd(false);field.setSelectionEnd(0);setFocus(true);}
    private void confirm(List<Entry> entries){
        // Freeze both identity *and* content revision, not just today's selected IDs.
        frozen=List.copyOf(entries);if(frozen.isEmpty())return;dialogScroll=0;setFocus(false);layer=Layer.DELETE;
    }
    private void cancelLayer(){setFocus(false);frozen=List.of();layer=Layer.PAGE;
        if(!field.getText().equals(query))field.setText(query);hits.clear();}
    private void setQuery(String s){query=s;field.setText(s);listing=null;feed=feedTarget=0;}
    private void openViewer(Entry e){
        if(!library.current(e)){message("Снимок изменился. Обновляю список.",null);library.refresh();return;}
        select(e);cancelLayer();
        client.setScreen(new GalleryViewer(library,actions,listing.items,e.id(),id->{
            if(id!=null){selected=id;focusPending=true;}client.setScreen(this);
        }));
    }
    private void battle(Entry e){if(!library.current(e)||!GalleryLinks.canOpenBattle(e)){message("Сводка недоступна",null);return;}
        select(e);cancelLayer();GalleryLinks.openBattle(this,e);}
    private void overlay(){var l=layout;boolean modal=layer==Layer.RENAME||layer==Layer.DELETE;
        if(modal)c.fill(0,0,width,height,0xc0060611);
        if(layer==Layer.MENU||layer==Layer.SORT){
            record Cmd(String key,String icon,String text,boolean danger,Runnable action){}
            List<Cmd> cmds=new ArrayList<>();Entry e=menuEntry;
            if(layer==Layer.SORT){
                String[] labels={"Сначала новые","Сначала старые","По названию"};
                for(int i=0;i<3;i++){int j=i;cmds.add(new Cmd("sort:"+i,i==sort?"\ue5ca":"",""+labels[i],false,()->sort(j)));}
            }else if(e==null||!library.current(e)){cancelLayer();return;}
            else{
                cmds.add(new Cmd("menu:view","\ue5d0","Открыть",false,()->openViewer(e)));
                cmds.add(new Cmd("menu:copy","\ue14d","Скопировать",false,()->run(actions.copy(e))));
                cmds.add(new Cmd("menu:save","\ue2c4","Сохранить как…",false,()->run(actions.saveAs(e))));
                cmds.add(new Cmd("menu:rename","\ue3c9","Переименовать",false,()->rename(e)));
                if(GalleryLinks.canOpenBattle(e))cmds.add(new Cmd("menu:battle","\uea30","Сводка боя",false,()->battle(e)));
                cmds.add(new Cmd("menu:favorite","\ue83a",e.favorite()?"Убрать из избранного":"В избранное",false,()->library.favorite(e,!e.favorite())));
                boolean batch=multi&&marked.contains(e.id())&&marked.size()>1;
                cmds.add(new Cmd("menu:delete","\ue872",batch?"Удалить выбранные ("+marked.size()+")":"Удалить",true,()->confirm(batch?listing.freeze(marked):List.of(e))));
            }
            int row=Math.min(33,(l.h()-14)/cmds.size());
            R menu=GalleryLayout.clampMenu(menuX,menuY,layer==Layer.SORT?169:222,10+row*cmds.size(),l.w(),l.h());box(menu,12,surface(),stroke());
            for(int i=0;i<cmds.size();i++){var cmd=cmds.get(i);R rr=new R(menu.x()+5,menu.y()+5+row*i,menu.w()-10,row);
                if(rr.has(mx,my))box(rr,6,tint(),0);
                if(!cmd.icon.isEmpty())text(new R(rr.x()+4,rr.y(),27,row),CROSS_ICON,cmd.icon,cmd.danger?Theme.DANGER:Theme.TEXT_DIM,1);
                text(new R(rr.x()+34,rr.y(),rr.w()-41,row),CENTER_12,cmd.text,cmd.danger?Theme.DANGER:Theme.TEXT,0);
                hit(cmd.key,rr,()->{cancelLayer();cmd.action.run();});}return;
        }
        int w=Math.min(410,l.w()-22),lines=layer==Layer.DELETE?Math.min(frozen.size(),Math.clamp((l.h()-154)/21,1,6)):0;
        int h=layer==Layer.DELETE?137+lines*21:174;
        R modalBox=GalleryLayout.clampMenu((l.w()-w)/2,(l.h()-h)/2,w,h,l.w(),l.h());
        int x=modalBox.x()+19,y=modalBox.y()+13,aw=modalBox.w()-38;box(modalBox,16,pane(),stroke());
        text(new R(x,y,aw,27),CENTER_18,layer==Layer.DELETE?"Переместить в корзину?":"Переименовать снимок",Theme.TEXT,0);
        if(layer==Layer.DELETE){
            text(new R(x,y+30,aw,22),CENTER_13,"Выбрано: "+frozen.size()+". Оригиналы останутся в корзине.",Theme.TEXT_DIM,0);
            dialogScroll=Math.clamp(dialogScroll,0,Math.max(0,frozen.size()-lines));
            for(int i=0;i<lines;i++)text(new R(x+3,y+55+21*i,aw-8,20),CENTER_12,(dialogScroll+i+1)+". "+frozen.get(i+dialogScroll).name(),Theme.TEXT,0);
            if(frozen.size()>lines)text(new R(x,y+57+lines*21,aw,17),SMALL,"Колесо: проверить весь список",Theme.TEXT_DIM,0);
        }else{
            text(new R(x,y+31,aw,22),CENTER_12,"Расширение файла будет сохранено.",Theme.TEXT_DIM,0);
            R r=new R(x,y+60,aw,38);box(r,8,opaque(Theme.BACKGROUND),Theme.ACCENT);paintField(new R(x+9,r.y(),aw-18,r.h()),"Имя снимка");
            hit("nameField",r,()->{setFocus(true);pointField(false);dragField=true;});
        }
        int yy=modalBox.bottom()-52;
        button("cancel",new R(x+aw-217,yy,93,35),"","Отмена",0,this::cancelLayer);
        button("confirm",new R(x+aw-116,yy,116,35),"",layer==Layer.DELETE?"В корзину":"Сохранить",layer==Layer.DELETE?4:1,this::acceptModal);
        if(layer==Layer.DELETE){
            for(int i=0;i<lines;i++){R row=new R(x+3,y+55+21*i,aw-8,20);String name=frozen.get(dialogScroll+i).name();
                if(row.has(mx,my)&&CENTER_12.width(textRenderer,(dialogScroll+i+1)+". "+name)>span(row.x(),row.w())){
                    filenameTip(row,name);break;
                }}
        }
    }
    /** A clipped label is not sufficient informed confirmation for files with a common prefix. */
    private void filenameTip(R row,String name){
        int w=Math.min(layout.w()-16,Math.max(240,row.w()+14));
        List<String> lines=new ArrayList<>();int start=0,limit=Math.max(1,dp(w-20));
        while(start<name.length()){int to=start;while(to<name.length()){
            int next=name.offsetByCodePoints(to,1);if(to>start&&CENTER_12.width(textRenderer,name.substring(start,next))>limit)break;to=next;}
            lines.add(name.substring(start,to));start=to;}
        int h=12+18*lines.size(),top=row.y()>=h+6?row.y()-h-4:row.bottom()+4;
        R r=GalleryLayout.clampMenu(row.x()-5,top,w,h,layout.w(),layout.h());box(r,8,surface(),Theme.ACCENT);hit("filenameTooltip",r,()->{});
        for(int i=0;i<lines.size();i++)text(new R(r.x()+9,r.y()+6+18*i,r.w()-18,18),CENTER_12,lines.get(i),Theme.TEXT,0);
    }
    private void acceptModal(){if(layer==Layer.DELETE){List<Entry> batch=frozen;cancelLayer();run(actions.trash(batch));}
        else if(layer==Layer.RENAME){String name=field.getText().strip();if(name.isEmpty())return;Entry e=menuEntry;cancelLayer();run(actions.rename(e,name));}}
    private void notice(){String s=toast==null?"":toast;int width=Math.min(layout.w()-16,Math.max(145,dpBack(CENTER_13.width(textRenderer,s))+36+(undo!=null?95:0)));
        R r=new R((layout.w()-width)/2,layout.h()-57,width,39);box(r,10,surface(),stroke());
        text(new R(r.x()+12,r.y(),r.w()-(undo==null?24:105),r.h()),CENTER_13,s,Theme.TEXT,0);
        if(undo!=null){GalleryActions.Undo token=undo;button("undo",new R(r.right()-89,r.y()+4,82,31),"","Отменить",3,()->{
            if(token!=undo||token.remainingNanos()<=0||System.nanoTime()>=toastUntil)return;undo=null;run(actions.undo(token));});}}
    private void paintField(R r,String placeholder){editBox=r;
        String s=field.getText();int caret=NAME.width(textRenderer,s.substring(0,field.getCursor()));
        int available=Math.max(1,span(r.x(),r.w()));fieldLeft=focus?Math.max(0,Math.max(Math.min(fieldLeft,caret),caret-available+2)):0;
        clip(r,()->{String value=s.isEmpty()?placeholder:s;int yy=NAME.baselineInBox(dp(r.y()),span(r.y(),r.h()));
            int left=dp(r.x())-fieldLeft;
            if(focus&&!field.getSelectedText().isEmpty()){
                int at=Math.clamp(field.anchor,0,s.length());
                int other=NAME.width(textRenderer,s.substring(0,at));c.fill(left+Math.min(other,caret),yy-(int)NAME.ascent(),left+Math.max(other,caret),yy+(int)NAME.descent(),Theme.alpha(Theme.ACCENT,74));}
            NAME.drawBaseline(c,textRenderer,value,left,yy,s.isEmpty()?Theme.TEXT_DIM:Theme.TEXT);
            if(focus&&System.nanoTime()/500_000_000L%2==0)c.fill(left+caret,yy-(int)NAME.ascent(),left+caret+1,yy+Math.max(1,(int)NAME.descent()),Theme.ACCENT);
        });}
    private void pointField(boolean extend){if(editBox==null||field==null)return;String s=field.getText();float old=UiFont.scale();UiFont.setScale(layout.scale());
        try{int wanted=dp(downX-editBox.x())+fieldLeft,p=0,prev=0;
            while(p<s.length()){int next=s.offsetByCodePoints(p,1),v=NAME.width(textRenderer,s.substring(0,next));
                if(wanted<(v+prev)/2)break;prev=v;p=next;}field.setCursor(p,extend);}
        finally{UiFont.setScale(old);}}
    @Override public boolean mouseClicked(Click click,boolean doubled){
        if(layout==null||closing||!paintedLayer.equals(layer.name()))return true;
        downX=layout.d(click.x());downY=layout.d(click.y());ctrl=(click.modifiers()&(GLFW_MOD_CONTROL|GLFW_MOD_SUPER))!=0;twice=doubled;
        var current=library.snapshot();if(snapshot==null||current.version()!=snapshot.version()){
            // A click is about the object actually painted; never reinterpret an old location in a new list.
            if(layer==Layer.PAGE||layer==Layer.MENU){hits.clear();return true;}}
        if(click.button()==1&&layer==Layer.PAGE){
            for(var h:hits)if(h.key.startsWith("tile:")&&h.box.has(downX,downY)){
                var e=library.find(UUID.fromString(h.key.substring(5)));if(e!=null){context(e,downX,downY);hits.clear();}return true;}return true;}
        if(click.button()!=0)return true;dragDensity=dragField=dragFeed=dragSide=false;
        for(int i=hits.size()-1;i>=0;i--){Hit h=hits.get(i);if(!h.box.has(downX,downY))continue;
            if(!h.key.equals("query")&&!h.key.equals("nameField")&&layer!=Layer.RENAME)setFocus(false);
            h.run.run();hits.clear();return true;}
        if(layer==Layer.MENU||layer==Layer.SORT)cancelLayer();else if(layer==Layer.PAGE)setFocus(false);
        return true;
    }
    @Override public boolean mouseReleased(Click click){dragDensity=dragField=dragFeed=dragSide=false;return true;}
    @Override public boolean mouseDragged(Click click,double dx,double dy){
        if(layout==null||click.button()!=0)return true;downX=layout.d(click.x());downY=layout.d(click.y());
        if(dragField)pointField(true);
        if(layer==Layer.PAGE&&dragDensity)density(downX);
        if(layer==Layer.PAGE&&dragFeed&&grid!=null){
            R b=layout.feed(page);int th=Math.max(18,b.h()*b.h()/Math.max(1,grid.height));
            feedTarget=feed=Math.clamp((downY-b.y()-grabFeed)/(double)Math.max(1,b.h()-th),0.,1.)*Math.max(0,grid.height-b.h());}
        if(layer==Layer.PAGE&&dragSide){R b=layout.side(page);int n=sideContent(active()),h=Math.min(b.h(),n),th=Math.max(22,h*h/Math.max(1,n));
            sideScroll=(int)Math.round(Math.clamp((downY-b.y()-grabSide)/(double)Math.max(1,h-th),0.,1.)*sideMax);}
        hits.clear();return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(layout==null||!Double.isFinite(vertical)||vertical==0)return true;int by=-(int)Math.copySign(Math.max(28,Math.min(240,Math.abs(vertical)*58)),vertical);
        if(layer==Layer.DELETE){dialogScroll+=Integer.signum(by)*2;return true;}if(layer!=Layer.PAGE)return true;
        if(layout.feed(page).has(layout.d(x),layout.d(y))&&grid!=null){
            double old=feedTarget;feedTarget=Math.clamp(old+by,0,Math.max(0,grid.height-layout.feedH()));if(old!=feedTarget){hits.clear();return true;}}
        if(layout.side(page).has(layout.d(x),layout.d(y))&&sideMax>0){int old=sideScroll;sideScroll=Math.clamp(sideScroll+by,0,sideMax);if(old!=sideScroll){hits.clear();return true;}}
        page=Math.clamp(page+by,0,layout.pageMax());hits.clear();return true;
    }
    @Override public boolean keyPressed(KeyInput in){
        if(in.isEscape()){if(!escapeHeld){escapeHeld=true;
            if(layer!=Layer.PAGE)cancelLayer();else if(multi)clearMulti();else if(focus)setFocus(false);else closing=true;hits.clear();}return true;}
        if(closing)return true;
        if(layer==Layer.RENAME||layer==Layer.PAGE&&focus){if(in.isEnter()){
            if(layer==Layer.RENAME)acceptModal();else setFocus(false);}else field.keyPressed(in);hits.clear();return true;}
        if(layer!=Layer.PAGE||grid==null||listing==null)return true;
        boolean ctl=(in.modifiers()&(GLFW_MOD_CONTROL|GLFW_MOD_SUPER))!=0;
        if(ctl&&in.key()==GLFW_KEY_A)markAll();else if(ctl&&in.key()==GLFW_KEY_F)setFocus(true);
        else if(in.key()==GLFW_KEY_DELETE){Entry a=active();if(multi)confirm(listing.freeze(marked));else if(a!=null)confirm(List.of(a));}
        else if(in.isEnter()&&active()!=null)openViewer(active());
        else if(in.key()==GLFW_KEY_TAB)switchTab(Math.floorMod(tab+((in.modifiers()&GLFW_MOD_SHIFT)==0?1:-1),3));
        else if(in.key()==GLFW_KEY_PAGE_DOWN||in.key()==GLFW_KEY_PAGE_UP){int sign=in.key()==GLFW_KEY_PAGE_DOWN?1:-1;int nextPage=Math.clamp(page+sign*layout.h()/2,0,layout.pageMax());if(page!=nextPage)page=nextPage;else feedTarget+=sign*layout.feedH()*.8;}
        else if(in.key()==GLFW_KEY_HOME){feedTarget=0;if(ctl)page=0;}else if(in.key()==GLFW_KEY_END){feedTarget=grid.height;if(ctl)page=layout.pageMax();}
        hits.clear();return true;
    }
    @Override public boolean keyReleased(KeyInput input){if(input.isEscape()){escapeHeld=false;if(closing){closing=false;close();}}return true;}
    @Override public boolean charTyped(CharInput input){if(focus&&(layer==Layer.PAGE||layer==Layer.RENAME))field.charTyped(input);return true;}
}
