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
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import java.util.*;
import static com.he.cheatclient.gui.HudPanel.ROW;
import static org.lwjgl.glfw.GLFW.*;

/** The panel overlays a 1:1 canvas. Collapsing it never changes saved positions. */
public class HudEditScreen extends Screen {
    private static final int INSPECT_TOP = 48, FOOTER = 47;
    private static final HudPanel panel = new HudPanel();
    private static boolean collapsed;
    private final HudPanel.Escape escape = new HudPanel.Escape();
    private final Anim gripHover = new Anim(0f,120f);
    private HudPanel.Grab panelDrag;
    private int canvasButton = -1;
    private final Screen parent;
    private final List<Module> elements;
    private final HudHistory history;
    private final List<Button> buttons = new ArrayList<>();
    private boolean typing, inspecting, additive, dragging;
    private int scroll, maxScroll, mx, my;
    private String widgetHelp="";
    private Module restoreStatisticsOwner;
    private com.he.cheatclient.setting.ColorSetting fightColorEdit;
    private com.he.cheatclient.setting.KeybindSetting widgetKeyCapture;
    private int inspectScroll, inspectMax, fixedContentHeight, clipTop, clipBottom = Integer.MAX_VALUE;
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
        // Screen.resize calls init too. setOpen resets selection and clean preview.
        finishGesture();
        buttons.clear();
        if (!HudEditor.isOpen()) {
            HudEditor.setOpen(true);
            if (restoreStatisticsOwner!=null) {
                HudEditor.selected.add(restoreStatisticsOwner);
                restoreStatisticsOwner=null;
                inspecting=true;
            }
            // Nametags returns here on key-down. Don't treat its held Esc as another exit.
            if (InputUtil.isKeyPressed(client.getWindow(),GLFW_KEY_ESCAPE)) escape.blockUntilRelease();
        }
    }

    private void button(DrawContext c, int x, int y, int w, String label, boolean on, Runnable action) {
        if (y + ROW - 1 <= clipTop || y >= clipBottom) return;
        Button b = new Button(x,y,w,clipTop,clipBottom,action);
        buttons.add(b);
        boolean over = b.hit(mx,my);
        Theme.rounded(c,x,y,w,ROW-1,Math.min(4,Theme.RADIUS),on ? Theme.alpha(Theme.ACCENT, over ? 65 : 38)
                : over ? Theme.HEADER : Theme.SURFACE);
        UiFont.SMALL_BOLD.drawCenteredY(c,textRenderer,UiFont.SMALL_BOLD.trim(textRenderer,label,w-4),
                x+w/2,y+(ROW-1)/2,on ? Theme.ACCENT : over ? Theme.TEXT : Theme.TEXT_DIM);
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
        UiFont.SMALL.drawCenteredY(c,textRenderer,UiFont.SMALL.trim(textRenderer,label+"  "+value,92),
                76,y+(ROW-1)/2,Theme.TEXT);
    }

    @Override public void render(DrawContext c,int mouseX,int mouseY,float delta) {
        HudPanel.Frame frame=panel.frame(width,height,collapsed);
        widgetHelp="";
        mx=mouseX-frame.x();
        my=mouseY-frame.y();
        buttons.clear();
        UiFont.setScale(1f);
        if (!HudEditor.previewOnly) {
            c.fill(0,0,width,height,0x44000000);
            HudEditor.renderGrid(c);
        }
        boolean covered=panelDrag!=null || frame.contains(mouseX,mouseY);
        HudEditor.render(c,covered ? -100 : mouseX,mouseY,GuiMetrics.of(1f));
        if (HudEditor.previewOnly) return;
        HudEditor.renderGuides(c);

        // DrawContext transforms scissor bounds with the same matrix as the local button rectangles.
        var matrices=c.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(frame.x(),frame.y());
            drawPanel(c,frame,frame.grip(mouseX,mouseY));
        } finally {
            matrices.popMatrix();
        }
        String hint="";
        if (System.currentTimeMillis()<noticeUntil) hint=notice;
        else if (frame.collapsed() && !collapsed) hint="Увеличьте окно";
        else if (covered && panelDrag==null && my<27) {
            if (frame.collapsed()) hint="Развернуть панель · H";
            else if (frame.grip(mouseX,mouseY)) hint="Перетащи панель за шапку";
            else if (mx>=110) hint="Свернуть панель · H";
        }
        if (hint.isEmpty()) hint=widgetHelp;
        if (!hint.isEmpty()) drawHint(c,frame,hint);
    }

    private void drawHint(DrawContext c,HudPanel.Frame frame,String text) {
        int left=frame.x(), right=width-left-frame.w();
        int space=Math.max(left,right);
        if (space<24) return;
        String line=UiFont.SMALL.trim(textRenderer,text,space-18);
        int w=UiFont.SMALL.width(textRenderer,line)+10;
        int x=right>=left ? left+frame.w()+4 : left-4-w;
        int y=Math.clamp(frame.y()+(frame.collapsed()?0:8),0,Math.max(0,height-ROW));
        Theme.rounded(c,x,y,w,ROW,Math.min(4,Theme.RADIUS),Theme.alpha(Theme.BACKGROUND,249));
        UiFont.SMALL.drawBaseline(c,textRenderer,line,x+5,UiFont.SMALL.baselineInBox(y,ROW),Theme.TEXT);
    }

    private void drawPanel(DrawContext c,HudPanel.Frame frame,boolean gripping) {
        int w=frame.w(), h=frame.h();
        if (frame.collapsed()) {
            Theme.rounded(c,0,0,w,h,Math.min(4,Theme.RADIUS),Theme.alpha(Theme.BACKGROUND,249));
            if (w>=4 && h==ROW-1) button(c,0,0,w,"HUD + H",true,this::togglePanel);
            return;
        }
        int radius=Math.min(7,Theme.RADIUS);
        Theme.rounded(c,3,3,w-6,h-6,radius,Theme.alpha(Theme.BACKGROUND,249));
        Theme.border(c,3,3,w-6,h-6,radius,panelDrag!=null ? Theme.ACCENT : Theme.BORDER);
        gripHover.target(gripping || panelDrag!=null ? 1f : 0f);
        int grip=Theme.mix(Theme.TEXT_DIM,Theme.ACCENT,gripHover.value());
        for (int col=0;col<2;col++) for (int row=0;row<3;row++)
            Theme.circle(c,12+4*col,12+4*row,1,grip);
        UiFont.SMALL_BOLD.drawCenteredY(c,textRenderer,"HUD",37,8+(ROW-1)/2,Theme.ACCENT);
        button(c,58,8,50,"Сетка G",HudEditor.isGridVisible(),HudEditor::toggleGrid);
        button(c,110,8,34,"− H",false,this::togglePanel);
        if (inspecting && !HudEditor.selected.isEmpty()) inspector(c,h);
        else list(c,frame);
        if (!inspecting) {
            pair(c,h-80,"Слева",() -> pack(false),"Справа",() -> pack(true));
            pair(c,h-62,"Исходная",history::reset,"Просмотр P",this::preview);
        }
        pair(c,h-44,"Отмена",() -> history.step(false),"Повтор",() -> history.step(true));
        if (inspecting) button(c,8,h-26,136,"Готово  ·  Esc",true,this::backToList);
        else {
            String finish="Завершить настройку HUD";
            if (UiFont.SMALL_BOLD.width(textRenderer,finish)>132) finish="Завершить  ·  Esc";
            button(c,8,h-26,136,finish,true,this::close);
        }
    }

    private void list(DrawContext c,HudPanel.Frame frame) {
        inspecting=false;
        inspectOwner=null;
        inspectCount=0;
        button(c,8,29,136,query.isEmpty() && !typing ? "Поиск виджетов" :
                        UiFont.SMALL_BOLD.tail(textRenderer,query+(typing?"|":""),132),
                typing,() -> typing=true);
        var filtered = elements.stream().filter(e -> e.name.toLowerCase(Locale.ROOT)
                .contains(query.toLowerCase(Locale.ROOT))).toList();
        int rows=frame.rows();
        maxScroll = Math.max(0,filtered.size()-rows);
        scroll = Math.clamp(scroll,0,maxScroll);
        for (int i=0; i<rows && i+scroll<filtered.size(); i++) {
            Module e=filtered.get(i+scroll);
            int y=HudPanel.LIST_TOP+i*ROW;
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
            int y=HudPanel.LIST_TOP+(rows*ROW-thumb)*scroll/maxScroll;
            c.fill(145,y,147,y+thumb,Theme.ACCENT);
        }
        if (HudEditor.selected.size()>1)
            button(c,8,frame.h()-100,136,"Выровнять группу",true,() -> inspecting=true);
        else title(c,frame.h()-100,"Shift + клик · группа");
    }

    /** These two MediaPlayer rows can change without changing the inspected module. */
    private record MediaRows(int fit, boolean equalizer) {
        static MediaRows of(MediaPlayer player) {
            int fitted=player.effectiveScalePercent();
            return new MediaRows(fitted<player.mediaScale.get().intValue()?fitted:0,player.layout.is("Classic"));
        }
        int extraHeight() { return (fit>0?ROW:0)+(equalizer?ROW:0); }
    }

    private void inspector(DrawContext c,int panelHeight) {
        button(c,8,29,89,"‹  Виджеты",false,this::backToList);
        button(c,99,29,45,"Вид  P",false,this::preview);
        int count=HudEditor.selected.size();
        Module owner=count==1 ? HudEditor.selected.iterator().next() : null;
        if (owner!=inspectOwner || count!=inspectCount) inspectScroll=fixedContentHeight=0;
        inspectOwner=owner;
        inspectCount=count;

        int top=INSPECT_TOP, bottom=panelHeight-FOOTER;
        if (bottom<=top) {
            inspectMax=0;
            return;
        }
        // Clamp before drawing and registering the first frame's buttons after a resize.
        int viewport=bottom-top;
        MediaRows media=owner instanceof MediaPlayer player ? MediaRows.of(player) : null;
        int extra=media==null ? 0 : media.extraHeight();
        inspectScroll=Math.clamp(inspectScroll,0,Math.max(0,fixedContentHeight+extra-viewport));
        clipTop=top;
        clipBottom=bottom;
        c.enableScissor(7,top,145,bottom);
        int end;
        try {
            end=inspectorContents(c,owner,top-inspectScroll,media);
        } finally {
            c.disableScissor();
            clipTop=0;
            clipBottom=Integer.MAX_VALUE;
        }
        int content=Math.max(0,end-top+inspectScroll);
        fixedContentHeight=content-extra;
        inspectMax=Math.max(0,content-viewport);
        inspectScroll=Math.clamp(inspectScroll,0,inspectMax);
        if (inspectMax>0) {
            int thumb=Math.min(viewport,Math.max(8,viewport*viewport/content));
            int ty=top+(viewport-thumb)*inspectScroll/inspectMax;
            c.fill(146,top,148,bottom,Theme.alpha(Theme.TEXT_DIM,38));
            c.fill(146,ty,148,ty+thumb,Theme.ACCENT);
        }
    }

    private int inspectorContents(DrawContext c, Module owner, int y, MediaRows media) {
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
        var centerKey=com.he.cheatclient.gui.statistics.StatisticsCenterEntry.binding(owner);
        if (centerKey!=null) {
            widgetHelp(y,"Открывает экран статистики, не включая виджет.");
            button(c,8,y,136,"Подробная статистика",false,() -> {
                restoreStatisticsOwner=owner;
                com.he.cheatclient.gui.statistics.StatisticsCenterEntry.open(client,this);
            });
            y+=ROW;
            keyOption(c,y,"Центр",centerKey);
            y+=ROW;
        }
        if (owner instanceof MediaPlayer player) {
            y=mediaOptions(c,y,player,b,media);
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
        if (owner instanceof com.he.cheatclient.module.render.StatisticsHud stats) {
            widgetHelp(y,SettingHints.of(stats.layout.name));
            button(c,8,y,136,"Вид: "+stats.layout.get(),false,() -> history.edit(() -> b.resize(stats.layout::cycle)));
            y+=ROW;
            widgetHelp(y,SettingHints.of(stats.currentOnly.name));
            toggle(c,y,"Текущий сервер",stats.currentOnly);
            y+=ROW;
            for (int i=0;i<stats.rows.length;i++) {
                widgetHelp(y,SettingHints.of(stats.rows[i].name));
                toggle(c,y,com.he.cheatclient.module.render.StatisticsHud.label(i),stats.rows[i]);
                y+=ROW;
            }
        }
        if (owner instanceof com.he.cheatclient.module.render.FightTracker fight) {
            button(c,8,y,136,"Вид: "+fight.layout.get(),false,() -> history.edit(() -> b.resize(fight.layout::cycle)));
            y+=ROW;
            keyOption(c,y,"Запись боя",fight.recordBind);
            y+=ROW;
            toggle(c,y,"Поменять стороны",fight.swapped);
            toggle(c,y+ROW,"Головы",fight.heads);
            toggle(c,y+2*ROW,"Ники",fight.names);
            toggle(c,y+3*ROW,"Время",fight.time);
            y+=4*ROW;
            for (int i=0;i<fight.rows.length;i++) {
                toggle(c,y,com.he.cheatclient.module.render.FightTracker.label(i),fight.rows[i]);
                y+=ROW;
            }
            y=fightColor(c,y,"Цвет игрока",fight.selfColor);
            y=fightColor(c,y,"Цвет противника",fight.opponentColor);
            y=fightColor(c,y,"Цвет тотемов",fight.totemColor);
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

    private void widgetHelp(int y,String hint) {
        if (hint!=null && mx>=8 && mx<144 && my>=Math.max(y,clipTop) && my<Math.min(y+ROW-1,clipBottom))
            widgetHelp=hint;
    }

    private void keyOption(DrawContext c,int y,String title,com.he.cheatclient.setting.KeybindSetting key) {
        widgetHelp(y,"Клик для назначения. Esc отменяет выбор, × снимает привязку.");
        String label=widgetKeyCapture==key?"Нажмите клавишу":title+": "+(key.isBound()?key.displayValue():"нет");
        button(c,8,y,112,label,widgetKeyCapture==key,() -> widgetKeyCapture=key);
        button(c,122,y,22,"×",false,() -> {
            key.set(GLFW_KEY_UNKNOWN);
            widgetKeyCapture=null;
        });
    }

    private int fightColor(DrawContext c,int y,String label,com.he.cheatclient.setting.ColorSetting color) {
        boolean open=fightColorEdit==color;
        button(c,8,y,107,(open?"− ":"+ ")+label,open,() -> fightColorEdit=open?null:color);
        if (y+ROW-1>clipTop && y<clipBottom) Theme.rounded(c,119,y+4,25,11,3,Theme.alpha(color.get(),255));
        y+=ROW;
        if (!open) return y;
        number(c,y,"Красный",color.red(),5,v -> color.setChannel(0,v));
        number(c,y+ROW,"Зелёный",color.green(),5,v -> color.setChannel(1,v));
        number(c,y+2*ROW,"Синий",color.blue(),5,v -> color.setChannel(2,v));
        return y+3*ROW;
    }

    private int mediaOptions(DrawContext c,int y,MediaPlayer player,HudBox b,MediaRows rows) {
        title(c,y,"Оформление");
        y+=ROW;
        layoutChoice(c,8,y,42,"Classic",player,b);
        layoutChoice(c,52,y,50,"Compact",player,b);
        layoutChoice(c,104,y,40,"Cover",player,b);
        y+=ROW;
        number(c,y,"Масштаб %",player.mediaScale.get().intValue(),5,
                v -> b.resize(() -> player.mediaScale.set((double)v)));
        y+=ROW;
        if (rows.fit()>0) {
            title(c,y,"Вписано до "+rows.fit()+"%");
            y+=ROW;
        }
        // Put positioning above secondary playback options so small windows need less scrolling.
        y=positionOptions(c,y,b);
        title(c,y,"Музыка");
        y+=ROW;
        if (rows.equalizer()) {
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

    private void finishGesture() {
        panelDrag=null;
        if (canvasButton<0) return;
        canvasButton=-1;
        dragging=false;
        HudEditor.release();
        history.end();
    }

    private void togglePanel() {
        finishGesture();
        buttons.clear();
        typing=false;
        collapsed=!collapsed;
    }

    private void backToList() {
        finishGesture();
        buttons.clear();
        typing=inspecting=collapsed=false;
        inspectOwner=null;
        inspectCount=inspectScroll=inspectMax=0;
        HudEditor.selected.clear();
        // Keep the list's query/scroll and the same undo stack, including redo.
        if (CheatClient.CONFIG!=null) CheatClient.CONFIG.save();
    }

    private void preview() {
        finishGesture();
        buttons.clear();
        HudEditor.previewOnly=!HudEditor.previewOnly;
    }

    @Override public boolean mouseClicked(Click click,boolean doubled) {
        if (escape.closing() || panelDrag!=null || canvasButton>=0) return true;
        if (HudEditor.previewOnly) { preview(); return true; }
        widgetKeyCapture=null;
        typing=false;
        additive=(click.modifiers() & GLFW_MOD_SHIFT)!=0;
        // Recompute the footprint before consulting last frame's buttons: H or resize
        // may already have exposed the canvas in the very same input batch.
        HudPanel.Frame frame=panel.frame(width,height,collapsed);
        if (frame.contains(click.x(),click.y())) {
            if (click.button()!=GLFW_MOUSE_BUTTON_LEFT) return true;
            if (frame.collapsed()) {
                if (collapsed) togglePanel();
                return true;
            }
            panelDrag=panel.grab(frame,click.x(),click.y());
            if (panelDrag==null) for (Button b : buttons) {
                if (b.hit(click.x()-frame.x(),click.y()-frame.y())) {
                    buttons.clear();
                    b.action.run();
                    break;
                }
            }
            return true;
        }
        buttons.clear();
        history.begin();
        canvasButton=click.button();
        dragging=HudEditor.select(click.x(),click.y(),additive);
        inspecting=!HudEditor.selected.isEmpty();
        if (click.button()==GLFW_MOUSE_BUTTON_RIGHT) collapsed=false;
        return true;
    }

    @Override public boolean mouseDragged(Click click,double dx,double dy) {
        if (panelDrag!=null && click.button()==GLFW_MOUSE_BUTTON_LEFT)
            panel.move(panelDrag,click.x(),click.y(),width,height);
        else if (dragging && click.button()==canvasButton) HudEditor.drag(click.x(),click.y());
        return true;
    }

    @Override public boolean mouseReleased(Click click) {
        if (panelDrag!=null && click.button()==GLFW_MOUSE_BUTTON_LEFT) {
            panel.move(panelDrag,click.x(),click.y(),width,height);
            panelDrag=null;
        } else if (canvasButton==click.button()) finishGesture();
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (panelDrag!=null || canvasButton>=0) return true;
        HudPanel.Frame frame=panel.frame(width,height,collapsed);
        if (HudEditor.previewOnly || !frame.contains(x,y)) return false;
        if (!frame.collapsed()) {
            int direction=(int)Math.signum(vertical);
            double localY=y-frame.y();
            if (inspecting && localY>=INSPECT_TOP && localY<frame.h()-FOOTER)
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
        if (widgetKeyCapture!=null) {
            if (key==GLFW_KEY_ESCAPE) {
                widgetKeyCapture=null;
                escape.blockUntilRelease();
            } else if (com.he.cheatclient.gui.statistics.StatisticsCenterEntry.validKey(key) && held.add(key)) {
                widgetKeyCapture.set(key);
                widgetKeyCapture=null;
            }
            return true;
        }
        if (key==GLFW_KEY_ESCAPE) {
            switch (escape.press(typing,HudEditor.previewOnly,inspecting)) {
                case BLUR -> typing=false;
                case PREVIEW -> preview();
                case LIST -> backToList();
                case NONE -> { }
            }
            return true;
        }
        if (escape.closing()) return true;
        boolean first=held.add(key);
        if (typing) {
            if (key==GLFW_KEY_ENTER || key==GLFW_KEY_KP_ENTER) typing=false;
            if (key==GLFW_KEY_BACKSPACE && !query.isEmpty()) query=query.substring(0,query.offsetByCodePoints(query.length(),-1));
            return true;
        }
        if (HudEditor.previewOnly) {
            if (first && key==GLFW_KEY_P) preview();
            return true;
        }
        if (first && key==GLFW_KEY_H) { togglePanel(); return true; }
        if (first && key==GLFW_KEY_P) { preview(); return true; }
        if (panelDrag!=null || canvasButton>=0) return true;
        int dx=key==GLFW_KEY_LEFT?-1:key==GLFW_KEY_RIGHT?1:0;
        int dy=key==GLFW_KEY_UP?-1:key==GLFW_KEY_DOWN?1:0;
        if (dx!=0 || dy!=0) history.edit(() -> HudArrange.nudge(dx,dy));
        if (!first) return true;
        if ((input.modifiers() & GLFW_MOD_CONTROL)!=0 && (key==GLFW_KEY_Z || key==GLFW_KEY_Y))
            history.step(key==GLFW_KEY_Y);
        if (key==GLFW_KEY_G) HudEditor.toggleGrid();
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
        if (input.key()==GLFW_KEY_ESCAPE && escape.release()) close();
        return true;
    }

    @Override public void removed() {
        finishGesture();
        buttons.clear();
        held.clear();
        escape.release();
        widgetKeyCapture=null;
        HudEditor.setOpen(false);
        if (CheatClient.CONFIG!=null) CheatClient.CONFIG.save();
    }

    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
