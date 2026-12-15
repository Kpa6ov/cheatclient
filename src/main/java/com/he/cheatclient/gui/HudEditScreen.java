// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.render.HudWidget;
import com.he.cheatclient.module.render.MediaPlayer;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import java.util.*;
import static org.lwjgl.glfw.GLFW.*;

/** The panel overlays a 1:1 canvas. Collapsing it never changes saved positions. */
public class HudEditScreen extends Screen {
    private static final int PANEL = 152, ROW = 18;
    private static final int INSPECT_TOP = 48, FOOTER = 47;
    private static boolean collapsed;
    private final Screen parent;
    private final List<Module> elements;
    private final HudHistory history;
    private final List<Button> buttons = new ArrayList<>();
    private boolean typing, inspecting, additive, dragging;
    private int scroll, maxScroll, mx, my;
    private int inspectScroll, inspectMax, clipTop, clipBottom = Integer.MAX_VALUE;
    private Module inspectOwner;
    private int inspectCount;
    private static final String[] ANCHOR_ROWS = {"Верхняя", "Средняя", "Нижняя"};
    private static final String[] ANCHOR_COLS = {"слева", "по центру", "справа"};
    private String query = "", notice = "";
    private long noticeUntil;
    private final Set<Integer> held = new HashSet<>();
    private record Button(int x, int y, int w, int clipTop, int clipBottom, Runnable action) {
        boolean hit(double px, double py) {
            return px >= x && px < x+w && py >= Math.max(y,clipTop) && py < Math.min(y+ROW-1,clipBottom);
        }
    }

    public HudEditScreen(Screen parent) {
        super(Text.literal("HUD"));
        this.parent = parent;
        elements = CheatClient.MODULES.all().stream().filter(ModuleManager::isHudElement).toList();
        history = new HudHistory(elements);
        HudEditor.setOpen(true);
    }

    @Override protected void init() {
        // This instance may be reopened from Nametags' settings.
        HudEditor.setOpen(true);
    }

    private void button(DrawContext c, int x, int y, int w, String label, boolean on, Runnable action) {
        if (y + ROW - 1 <= clipTop || y >= clipBottom) return;
        Button b = new Button(x,y,w,clipTop,clipBottom,action);
        buttons.add(b);
        boolean over = b.hit(mx,my);
        Theme.rounded(c,x,y,w,ROW-1,4,on ? Theme.alpha(Theme.ACCENT, over ? 65 : 38)
                : over ? Theme.HEADER : Theme.SURFACE);
        UiFont.SMALL_BOLD.drawCenteredY(c,textRenderer,UiFont.SMALL_BOLD.trim(textRenderer,label,w-4),
                x+w/2,y+8,on ? Theme.ACCENT : over ? Theme.TEXT : Theme.TEXT_DIM);
    }

    private void pair(DrawContext c, int y, String left, Runnable first, String right, Runnable second) {
        button(c,8,y,67,left,false,first);
        button(c,77,y,67,right,false,second);
    }

    private void title(DrawContext c, int y, String text) {
        UiFont.SMALL_BOLD.drawBaseline(c,textRenderer,UiFont.SMALL_BOLD.trim(textRenderer,text,134),
                9,UiFont.SMALL_BOLD.baselineInBox(y,ROW),Theme.TEXT);
    }

    private void number(DrawContext c,int y,String label,int value,int step,java.util.function.IntConsumer set) {
        button(c,8,y,20,"−",false,() -> history.edit(() -> set.accept(value-step)));
        button(c,124,y,20,"+",false,() -> history.edit(() -> set.accept(value+step)));
        UiFont.SMALL.drawCenteredY(c,textRenderer,label+"  "+value,76,y+8,Theme.TEXT);
    }

    @Override public void render(DrawContext c,int mouseX,int mouseY,float delta) {
        mx=mouseX;
        my=mouseY;
        buttons.clear();
        UiFont.setScale(1f);
        if (!HudEditor.previewOnly) {
            c.fill(0,0,width,height,0x44000000);
            HudEditor.renderGrid(c);
        }
        boolean covered = !collapsed && mx < PANEL;
        HudEditor.render(c, covered ? -100 : mx, my, GuiMetrics.of(1f));
        if (HudEditor.previewOnly) return;
        HudEditor.renderGuides(c);
        if (collapsed) {
            button(c,4,4,56,"HUD  ►",true,() -> collapsed=false);
            if (System.currentTimeMillis() < noticeUntil)
                UiFont.SMALL_BOLD.drawShadow(c,textRenderer,notice,65,8,Theme.TEXT);
            return;
        }
        Theme.rounded(c,3,3,PANEL-6,height-6,7,Theme.alpha(Theme.BACKGROUND,249));
        Theme.border(c,3,3,PANEL-6,height-6,7,Theme.BORDER);
        button(c,8,8,67,"HUD  ▼",true,() -> collapsed=true);
        button(c,77,8,67,"Сетка G",HudEditor.isGridVisible(),HudEditor::toggleGrid);
        if (inspecting && !HudEditor.selected.isEmpty()) inspector(c);
        else list(c);
        if (!inspecting) {
            pair(c,height-80,"Слева",() -> pack(false),"Справа",() -> pack(true));
            pair(c,height-62,"Исходная",history::reset,"Просмотр P",this::preview);
        }
        pair(c,height-44,"Отмена",() -> history.step(false),"Повтор",() -> history.step(true));
        button(c,8,height-26,136,"Готово  ·  Esc",true,this::close);
        if (System.currentTimeMillis() < noticeUntil)
            UiFont.SMALL_BOLD.drawShadow(c,textRenderer,notice,PANEL+5,8,Theme.TEXT);
    }

    private void list(DrawContext c) {
        inspecting=false;
        inspectOwner=null;
        inspectCount=0;
        button(c,8,29,136,query.isEmpty() ? typing ? "|" : "Поиск виджетов" : query+(typing?"|":""),
                typing,() -> typing=true);
        var filtered = elements.stream().filter(e -> e.name.toLowerCase(Locale.ROOT)
                .contains(query.toLowerCase(Locale.ROOT))).toList();
        int rows = Math.max(1,(height-(HudEditor.selected.size()>1 ? 151 : 132))/ROW);
        maxScroll = Math.max(0,filtered.size()-rows);
        scroll = Math.clamp(scroll,0,maxScroll);
        for (int i=0; i<rows && i+scroll<filtered.size(); i++) {
            Module e=filtered.get(i+scroll);
            int y=49+i*ROW;
            boolean selected=HudEditor.selected.contains(e);
            String label = switch (e.name) {
                case "FpsWidget" -> "FPS";
                case "TpsWidget" -> "TPS";
                default -> e.name.replace("Widget","");
            };
            button(c,8,y,101,label,selected,() -> {
                if (e instanceof com.he.cheatclient.module.extras.Nametags) {
                    OverheadSettingsLink.open(client);
                    return;
                }
                if (HudBox.of(e)==null) { history.edit(e::toggle); return; }
                if (!additive) HudEditor.selected.clear();
                if (!HudEditor.selected.add(e)) HudEditor.selected.remove(e);
                inspecting=!additive && !HudEditor.selected.isEmpty();
            });
            button(c,111,y,33,e.isEnabled()?"Вкл":"Выкл",e.isEnabled(),() -> history.edit(() -> {
                e.toggle();
                if (!e.isEnabled()) HudEditor.selected.remove(e);
            }));
        }
        if (maxScroll>0) {
            int thumb = Math.max(8,rows*ROW*rows/filtered.size());
            int y=49+(rows*ROW-thumb)*scroll/maxScroll;
            c.fill(145,y,147,y+thumb,Theme.ACCENT);
        }
        if (rows>=filtered.size() && height-100>=49+filtered.size()*ROW && HudEditor.selected.isEmpty())
            title(c,height-100,"Shift + клик · группа");
        if (HudEditor.selected.size()>1)
            button(c,8,height-100,136,"Выровнять группу",true,() -> inspecting=true);
    }

    private void inspector(DrawContext c) {
        button(c,8,29,89,"‹  Виджеты",false,() -> {
            inspecting=false;
            HudEditor.selected.clear();
        });
        button(c,99,29,45,"Вид  P",false,this::preview);
        int count=HudEditor.selected.size();
        Module owner=count==1 ? HudEditor.selected.iterator().next() : null;
        if (owner!=inspectOwner || count!=inspectCount) inspectScroll=0;
        inspectOwner=owner;
        inspectCount=count;

        int top=INSPECT_TOP, bottom=height-FOOTER;
        if (bottom<=top) {
            inspectMax=0;
            return;
        }
        clipTop=top;
        clipBottom=bottom;
        c.enableScissor(7,top,145,bottom);
        int end;
        try {
            end=inspectorContents(c,owner,top-inspectScroll);
        } finally {
            c.disableScissor();
            clipTop=0;
            clipBottom=Integer.MAX_VALUE;
        }
        int content=Math.max(0,end-top+inspectScroll);
        int viewport=bottom-top;
        inspectMax=Math.max(0,content-viewport);
        inspectScroll=Math.clamp(inspectScroll,0,inspectMax);
        if (inspectMax>0) {
            int thumb=Math.min(viewport,Math.max(8,viewport*viewport/content));
            int ty=top+(viewport-thumb)*inspectScroll/inspectMax;
            c.fill(146,top,148,bottom,Theme.alpha(Theme.TEXT_DIM,38));
            c.fill(146,ty,148,ty+thumb,Theme.ACCENT);
        }
    }

    private int inspectorContents(DrawContext c, Module owner, int y) {
        if (owner==null) {
            title(c,y,"Выбрано  "+HudEditor.selected.size());
            pair(c,y+ROW,"По левому",() -> align(true,false),"По верху",() -> align(false,false));
            pair(c,y+2*ROW,"В столбец",() -> align(true,true),"В строку",() -> align(false,true));
            title(c,y+3*ROW,"Shift + клик · выбор");
            title(c,y+4*ROW,"Стрелки · сдвиг");
            return y+5*ROW;
        }
        HudBox b=HudBox.of(owner);
        if (b==null) return y;
        HudAppearance style=b.style();
        title(c,y,owner.name.replace("Widget",""));
        y+=ROW;
        if (owner instanceof MediaPlayer player) {
            y=mediaOptions(c,y,player,b);
            y+=4;
        } else {
            y=positionOptions(c,y,b);
            boolean regular=owner instanceof HudWidget widget && !widget.hasOwnScale();
            NumberSetting scale=style.zoom!=null ? style.zoom :
                    owner.settings.get(regular?"Widget Scale":"Scale") instanceof NumberSetting n ? n : null;
            if (scale!=null) {
                int factor=regular?100:1;
                number(c,y,"Масштаб %",Math.round(scale.get().floatValue()*factor),5,
                        v -> b.resize(() -> scale.set(v/(double)factor)));
                y+=ROW;
            }
        }
        title(c,y,"Карточка");
        y+=ROW;
        number(c,y,"Фон %",style.opacity.get().intValue(),5,v -> style.opacity.set((double)v));
        number(c,y+ROW,"Радиус",style.radius.get().intValue(),1,v -> style.radius.set((double)v));
        number(c,y+2*ROW,"Контур",style.border.get().intValue(),1,v -> style.border.set((double)v));
        int[] colors={0, Theme.ACCENT, 0xFF080B10, 0xFF213949, 0xFF452638, 0xFF183B31};
        int swatches=y+3*ROW;
        if (swatches+ROW>clipTop && swatches<clipBottom) {
            for (int i=0;i<colors.length;i++) {
                int color=colors[i], x=8+i*23;
                button(c,x,swatches,21,i==0?"Т":"",style.tint.get()==color,
                        () -> history.edit(() -> style.tint.set(color)));
                if (i!=0) Theme.rounded(c,x+3,swatches+3,15,11,3,color);
                if (style.tint.get()==color) Theme.border(c,x,swatches,21,17,4,Theme.ACCENT);
            }
        }
        toggle(c,y+4*ROW,"Блокировка  L",style.locked);
        button(c,8,y+5*ROW,136,owner.isEnabled()?"Выключить":"Включить", owner.isEnabled(),
                () -> history.edit(owner::toggle));
        return y+6*ROW;
    }

    private int mediaOptions(DrawContext c,int y,MediaPlayer player,HudBox b) {
        title(c,y,"Оформление");
        y+=ROW;
        layoutChoice(c,8,y,42,"Classic",player,b);
        layoutChoice(c,52,y,50,"Compact",player,b);
        layoutChoice(c,104,y,40,"Cover",player,b);
        y+=ROW;
        number(c,y,"Масштаб %",player.mediaScale.get().intValue(),5,
                v -> b.resize(() -> player.mediaScale.set((double)v)));
        y+=ROW;
        int fitted=player.effectiveScalePercent();
        if (fitted<player.mediaScale.get().intValue()) {
            title(c,y,"Вписано до "+fitted+"%");
            y+=ROW;
        }
        // Put positioning above secondary playback options so small windows need less scrolling.
        y=positionOptions(c,y,b);
        title(c,y,"Музыка");
        y+=ROW;
        if (player.layout.is("Classic")) {
            toggle(c,y,"Эквалайзер",player.equalizer);
            y+=ROW;
        }
        toggle(c,y,"Обложка",player.showCover);
        number(c,y+ROW,"Угол обложки",player.coverRadius.get().intValue(),1,
                v -> player.coverRadius.set((double)v));
        toggle(c,y+2*ROW,"Цвет из обложки",player.albumColors);
        toggle(c,y+3*ROW,"Прогресс",player.showProgress);
        toggle(c,y+4*ROW,"Время",player.showTime);
        toggle(c,y+5*ROW,"Без музыки скрыть",player.hideWithoutMusic);
        toggle(c,y+6*ROW,"Плавная смена",player.smoothTrack);
        toggle(c,y+7*ROW,"Сворачивать на паузе",player.autoCollapse);
        return y+8*ROW;
    }

    private void layoutChoice(DrawContext c,int x,int y,int width,String layout,MediaPlayer player,HudBox b) {
        button(c,x,y,width,layout,player.layout.is(layout),
                () -> history.edit(() -> b.resize(() -> player.layout.set(layout))));
    }

    private void toggle(DrawContext c,int y,String label,BoolSetting setting) {
        if (y+ROW-1<=clipTop || y>=clipBottom) return;
        boolean on=setting.get();
        button(c,8,y,136,"",on,() -> history.edit(setting::toggle));
        UiFont.SMALL.drawBaseline(c,textRenderer,UiFont.SMALL.trim(textRenderer,label,105),13,
                UiFont.SMALL.baselineInBox(y,ROW),on?Theme.TEXT:Theme.TEXT_DIM);
        Theme.rounded(c,120,y+4,18,9,4,on?Theme.alpha(Theme.ACCENT,95):Theme.HEADER);
        Theme.circle(c,on?133:125,y+8.5f,3.2f,on?Theme.ACCENT:Theme.TEXT_DIM);
    }

    private int positionOptions(DrawContext c,int y,HudBox b) {
        title(c,y,"Положение");
        number(c,y+ROW,"Сдвиг X",b.dx(),1,x -> b.offset(x,b.dy()));
        number(c,y+2*ROW,"Сдвиг Y",b.dy(),1,v -> b.offset(b.dx(),v));
        int controls=y+3*ROW;
        button(c,8,controls,44,"По X",false,() -> history.edit(() -> b.center(true,false)));
        button(c,54,controls,44,"По Y",false,() -> history.edit(() -> b.center(false,true)));
        button(c,100,controls,44,"В центр",false,() -> history.edit(() -> b.center(true,true)));
        title(c,y+4*ROW,"Привязка");
        int gridY=y+5*ROW;
        int active=b.anchorIndex();
        for (int i=0;i<9;i++) {
            int index=i;
            int x=8+22*(i%3);
            int top=gridY+ROW*(i/3);
            button(c,x,top,20,"",active==i,() -> history.edit(() -> b.anchor(index)));
            if (top+ROW>clipTop && top<clipBottom) {
                boolean over=mx>=x && mx<x+20 && my>=Math.max(top,clipTop) && my<Math.min(top+ROW-1,clipBottom);
                Theme.rounded(c,x+7,top+5,6,6,2,
                        active==i || over ? Theme.ACCENT : Theme.TEXT_DIM);
            }
        }
        String row=active<0?"Прежняя":ANCHOR_ROWS[active/3];
        String col=active<0?"позиция":ANCHOR_COLS[active%3];
        UiFont.SMALL.drawCenteredY(c,textRenderer,row,106,gridY+17,Theme.TEXT);
        UiFont.SMALL.drawCenteredY(c,textRenderer,col,106,gridY+32,Theme.TEXT_DIM);
        return gridY+3*ROW;
    }

    private void align(boolean vertical,boolean distribute) {
        history.edit(() -> HudArrange.line(vertical,distribute));
    }

    private void pack(boolean right) {
        history.edit(() -> {
            if (HudEditor.boxes().isEmpty()) {
                notice="Сначала включи виджеты";
                noticeUntil=System.currentTimeMillis()+2200;
                return;
            }
            int count=HudArrange.pack(right,6);
            notice=count==0?"Раскладка применена":"Не поместилось: "+count;
            noticeUntil=System.currentTimeMillis()+2200;
        });
        collapsed=!HudEditor.boxes().isEmpty();
    }

    private void preview() {
        HudEditor.release();
        dragging=false;
        history.end();
        HudEditor.previewOnly=!HudEditor.previewOnly;
    }

    @Override public boolean mouseClicked(Click click,boolean doubled) {
        if (HudEditor.previewOnly) { preview(); return true; }
        typing=false;
        additive=(click.modifiers() & GLFW_MOD_SHIFT)!=0;
        for (Button b : buttons) if (click.button()==0 && b.hit(click.x(),click.y())) {
            b.action.run();
            return true;
        }
        if (!collapsed && click.x()<PANEL) return true;
        history.begin();
        dragging=HudEditor.select(click.x(),click.y(),additive);
        inspecting=!HudEditor.selected.isEmpty();
        if (click.button()==1) collapsed=false;
        return true;
    }

    @Override public boolean mouseDragged(Click click,double dx,double dy) {
        if (dragging) HudEditor.drag(click.x(),click.y());
        return true;
    }

    @Override public boolean mouseReleased(Click click) {
        HudEditor.release();
        dragging=false;
        history.end();
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (!HudEditor.previewOnly && !collapsed && x>=0 && x<PANEL) {
            int direction=(int)Math.signum(vertical);
            if (inspecting && y>=INSPECT_TOP && y<height-FOOTER)
                inspectScroll=Math.clamp(inspectScroll-direction*2*ROW,0,inspectMax);
            else if (!inspecting)
                scroll=Math.clamp(scroll-direction,0,maxScroll);
        }
        return true;
    }

    @Override public boolean charTyped(CharInput input) {
        if (typing && query.length()<36 && !input.asString().isBlank()) {
            query+=input.asString();
            scroll=0;
        }
        return true;
    }

    @Override public boolean keyPressed(KeyInput input) {
        int key=input.key();
        boolean first=held.add(key);
        if (typing) {
            if (key==GLFW_KEY_ESCAPE || key==GLFW_KEY_ENTER) typing=false;
            if (key==GLFW_KEY_BACKSPACE && !query.isEmpty()) query=query.substring(0,query.offsetByCodePoints(query.length(),-1));
            return true;
        }
        if (HudEditor.previewOnly) {
            if (first && (key==GLFW_KEY_ESCAPE || key==GLFW_KEY_P)) preview();
            return true;
        }
        int dx=key==GLFW_KEY_LEFT?-1:key==GLFW_KEY_RIGHT?1:0;
        int dy=key==GLFW_KEY_UP?-1:key==GLFW_KEY_DOWN?1:0;
        if (dx!=0 || dy!=0) history.edit(() -> HudArrange.nudge(dx,dy));
        if (!first) return true;
        if ((input.modifiers() & GLFW_MOD_CONTROL)!=0 && (key==GLFW_KEY_Z || key==GLFW_KEY_Y))
            history.step(key==GLFW_KEY_Y);
        if (key==GLFW_KEY_ESCAPE) close();
        if (key==GLFW_KEY_P) preview();
        if (key==GLFW_KEY_G) HudEditor.toggleGrid();
        if (key==GLFW_KEY_H) collapsed=!collapsed;
        if (key==GLFW_KEY_L) history.edit(() -> {
            for (Module owner:HudEditor.selected) {
                HudBox b=HudBox.of(owner);
                if (b!=null) b.style().locked.toggle();
            }
        });
        return true;
    }

    @Override public boolean keyReleased(KeyInput input) {
        held.remove(input.key());
        return true;
    }

    @Override public void removed() {
        HudEditor.release();
        HudEditor.setOpen(false);
        if (CheatClient.CONFIG!=null) CheatClient.CONFIG.save();
    }

    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
