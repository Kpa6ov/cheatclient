package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.statistics.CenterAnalyticsData.Bucket;
import com.he.cheatclient.gui.statistics.CenterAnalyticsData.Summary;
import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.gui.statistics.CenterData.View;

import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import static com.he.cheatclient.gui.statistics.CenterAnalyticsPlot.*;

/** Overview and analytics use one selection, one chart mode and the same latest-fight navigator. */
final class CenterAnalytics implements AutoCloseable {
    private static final String[] CARDS = {"Убийства","Смерти","K/D","Победы",
            "Точность","Дальность","Тотемы","Рекорд серии"};
    private static final String[] MODES = {"Убийства и смерти","Результаты","Урон","Удары","Тотемы"};
    private static final String[] FIRST = {"Убийства","Победы","Нанесено","Свои","Свои"};
    private static final String[] SECOND = {"Смерти","Поражения","Получено","Врага","Врага"};
    private static final String[] OUTCOMES = {"Победы","Поражения","Без результата"};
    private static final String[] DECISIONS = {"Выполнено атак","Отменено No Miss","Отменено FullCharge"};
    private static final String[] SUMMARY = {"Попадания","Промахи","Урон нанесён","Урон получен",
            "Время в боях","Средний бой"};
    private static final String MISSING = "—";
    private static final Locale RU = Locale.forLanguageTag("ru");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM",RU);
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("d MMM yyyy",RU);
    private static final int MENU_X=541, MENU_Y=160, MENU_W=158, MENU_H=30;
    private static final int ROW_HEIGHT=32, MENU_HEIGHT=ROW_HEIGHT*5+10;
    private final CenterAnalyticsAtlas atlas = new CenterAnalyticsAtlas();
    private CenterAnalyticsData data;
    private View selection;
    private int metric, menuX, menuY;
    private boolean menu;

    void render(CenterUi ui, View view, int tab) {
        if (selection != view) {
            data = CenterAnalyticsData.from(view);
            selection = view;
            labels = new Labels(data, view);
        }
        boolean analytics = tab == 3;
        int x = ui.x(), y = ui.y();
        Colors tones = palette(ui);
        for (int i=0; i<4; i++) article(ui,x+cardX(i),y,cardWidth(i),126);
        article(ui,x,y+141,LEFT_WIDTH,289);
        article(ui,x+RIGHT_CARD,y+141,WIDTH-RIGHT_CARD,289);
        CenterAnalyticsPlot plot = atlas.draw(ui,data,metric,analytics,tones);

        for (int i=0; i<4; i++) {
            int k = i + (analytics ? 4 : 0), left = x+cardX(i), width = cardWidth(i);
            ui.text(left+56,y+26,CARDS[k],width-73,13,Theme.TEXT);
            String value = labels.cards[k];
            int size = ui.textWidth(value,28) <= 124 ? 28 : 20;
            ui.text(left+17,y+(size==28 ? 60 : 64),value,124,size,Theme.TEXT);
            ui.text(left+17,y+96,labels.hints[k],width-34,11,Theme.TEXT_DIM);
            if (ui.hover(left,y,width,126) && !menu) {
                if (value.equals(MISSING)) ui.tooltip(labels.hints[k]);
                else if (ui.textWidth(value,size)>124) ui.tooltip(CARDS[k]+": "+value);
            }
        }
        trend(ui,plot,tones,x,y);
        outcomes(ui,tones,x,y);
        if (analytics) breakdown(ui,tones,x,y+445);
        else recent(ui,view,x,y+445);
        ui.text(x,y+734,labels.footnote,WIDTH,12,Theme.TEXT_DIM);
        ui.contentHeight(750);
    }

    private Labels labels;
    private static Colors palette(CenterUi ui) {
        int panel=Theme.SURFACE|0xff000000;
        boolean mono = Theme.preset==Theme.Preset.MONO;
        int accent = ui.accent();
        // Keep the two lines legible when the configured chart accent is itself red.
        int red = mono ? 0xffb3b3b3 : 0xffff808e;
        int difference = Math.abs((accent>>16&255)-(red>>16&255))
                + Math.abs((accent>>8&255)-(red>>8&255)) + Math.abs((accent&255)-(red&255));
        if (difference < 95) red = mono ? 0xff686868 : 0xffe6bc62;
        return new Colors(accent,red,mono ? 0xffefefef : 0xff63dfb3,mono ? 0xffc7c7c7 : 0xff73baff,
                mono ? 0xffa4a4a4 : 0xffffcc71,panel,Theme.mix(panel,Theme.TEXT,.12f),
                mono ? 0xff555555 : 0xff686c82);
    }
    private static void article(CenterUi ui,int x,int y,int w,int h) {
        int radius = Theme.preset==Theme.Preset.MONO ? 2 : 15;
        ui.panel(x,y,w,h,radius,Theme.SURFACE|0xff000000,Theme.BORDER);
    }
    private static void dot(CenterUi ui,int x,int y,int color) { ui.box(x,y,8,8,3,color); }

    private void trend(CenterUi ui,CenterAnalyticsPlot plot,Colors colors,int x,int y) {
        ui.text(x+19,y+169,"Динамика",280,16,Theme.TEXT);
        int sx = x+MENU_X, sy = y+MENU_Y;
        menuX=sx; menuY=sy+MENU_H+5;
        ui.panel(sx,sy,MENU_W,MENU_H,8,Theme.SURFACE_ALT|0xff000000,
                ui.hover(sx,sy,MENU_W,MENU_H)||menu ? ui.accent() : Theme.BORDER);
        ui.text(sx+12,sy+10,MODES[metric],MENU_W-35,12,Theme.TEXT);
        ui.chevronDown(sx+MENU_W-16,sy+MENU_H/2,Theme.TEXT_DIM);
        ui.hit(sx,sy,MENU_W,MENU_H,()->menu=true);
        dot(ui,x+19,y+209,colors.accent());
        ui.text(x+34,y+208,FIRST[metric],95,12,Theme.TEXT);
        int secondX = x+50+ui.textWidth(FIRST[metric],12);
        dot(ui,secondX,y+209,colors.red());
        ui.text(secondX+15,y+208,SECOND[metric],126,12,Theme.TEXT);
        ui.right(x+410,y+208,labels.period,289,12,Theme.TEXT_DIM);

        int n = data.buckets().size();
        if (plot.available) {
            if (labels.max != plot.maximum) labels.axis(plot.maximum);
            for (int i=0;i<5;i++)
                ui.right(x+4,y+BOTTOM-4-(BOTTOM-TOP)*i/4,labels.axis[i],42,11,Theme.TEXT_DIM);
        } else {
            ui.center(x+LEFT,y+302,"Нет измерений за период",RIGHT-LEFT,13,Theme.TEXT_DIM);
        }
        int marks = Math.min(n,9);
        for (int j=0; j<marks; j++) {
            int i = marks == 1 ? 0 : (int)Math.round(j*(n-1d)/(marks-1));
            int px = (int)Math.round(pointX(i,n));
            ui.center(x+px-34,y+391,labels.date[i],68,11,Theme.TEXT_DIM);
        }
        if (!menu && ui.hover(x+19,y+226,680,177)) {
            int i = indexAt(ui.mx()-x,n);
            int px = (int)Math.round(pointX(i,n));
            for (int dy=TOP;dy<BOTTOM;dy+=7) ui.fill(x+px,y+dy,1,3,Theme.alpha(Theme.TEXT,110));
            int w=205;
            int tx = x + (px+9+w > 699 ? px-w-9 : px+9), ty = y+232;
            ui.panel(tx,ty,w,80,10,Theme.BACKGROUND|0xff000000,Theme.BORDER);
            ui.text(tx+12,ty+11,labels.titles[i],w-24,12,Theme.TEXT_DIM);
            for(int j=0;j<2;j++) {
                int row=ty+34+j*21;
                ui.text(tx+12,row,j==0?FIRST[metric]:SECOND[metric],83,12,Theme.TEXT);
                ui.right(tx+98,row,labels.points[metric*2+j][i],w-110,12,j==0?colors.accent():colors.red());
            }
        }
    }

    private void outcomes(CenterUi ui, Colors colors,int x,int y) {
        int left=x+RIGHT_CARD+19;
        ui.text(left,y+169,"Исходы боёв",180,16,Theme.TEXT);
        ui.right(left+180,y+170,labels.total,150,12,Theme.TEXT_DIM);
        ui.center(x+WHEEL_X-54,y+249,labels.winRate,108,28,Theme.TEXT);
        ui.center(x+WHEEL_X-52,y+281,"побед¹",104,11,Theme.TEXT_DIM);
        if (!menu && ui.hover(x+WHEEL_X-70,y+WHEEL_Y-70,140,140))
            ui.tooltip(labels.winRate.equals(MISSING) ? "Нет известных исходов" : "Победы / (победы + поражения)");
        for(int i=0;i<3;i++) {
            int dy=y+355+22*i;
            dot(ui,left,dy+1,switch(i){case 0->colors.green();case 1->colors.red();default->colors.dim();});
            ui.text(left+15,dy,OUTCOMES[i],156,12,Theme.TEXT);
            ui.right(left+171,dy,labels.outcomes[i],159,12,Theme.TEXT);
        }
    }

    private void recent(CenterUi ui,View view,int x,int y) {
        article(ui,x,y,WIDTH,270);
        ui.text(x+19,y+22,"Последние бои",380,16,Theme.TEXT);
        ui.right(x+925,y+24,"Вся история  ›",155,12,ui.hover(x+942,y+11,141,34) ? Theme.TEXT : ui.accent());
        ui.hit(x+942,y+11,141,34,()->ui.tab(1));
        CenterHistory.table(ui,view,data.recent(),x+1,y+53,WIDTH-2);
    }

    private void breakdown(CenterUi ui,Colors colors,int x,int y) {
        article(ui,x,y,LEFT_WIDTH,262);
        article(ui,x+RIGHT_CARD,y,WIDTH-RIGHT_CARD,262);
        ui.text(x+19,y+28,"Ручные нажатия",307,16,Theme.TEXT);
        ui.right(x+326,y+20,labels.clicks,373,24,Theme.TEXT);
        for(int i=0;i<3;i++) {
            int yy=y+61+48*i;
            int color=switch(i){case 0->colors.accent();case 1->colors.blue();default->colors.gold();};
            ui.text(x+19,yy,DECISIONS[i],400,12,Theme.TEXT);
            ui.right(x+420,yy,labels.manual[i],279,12,Theme.TEXT);
            ui.box(x+19,yy+22,680,6,3,Theme.SLIDER_BG);
            if (labels.meters[i]>0) ui.box(x+19,yy+22,labels.meters[i],6,3,color);
        }
        ui.text(x+19,y+210,labels.veto,680,12,Theme.TEXT_DIM);
        ui.text(x+19,y+231,"Считаются только ручные нажатия. Отменённые клики не являются промахами.",680,12,Theme.TEXT_DIM);
        int rx=x+RIGHT_CARD+19;
        ui.text(rx,y+22,"Сводка за период",325,16,Theme.TEXT);
        for(int i=0;i<6;i++) {
            ui.text(rx,y+52+i*22,SUMMARY[i],149,12,Theme.TEXT);
            ui.right(rx+149,y+52+i*22,labels.summary[i],181,12,Theme.TEXT);
        }
        ui.fill(rx,y+189,330,1,Theme.BORDER);
        ui.text(rx,y+207,"Точность только по ручным атакам",330,12,Theme.TEXT_DIM);
        ui.text(rx,y+228,"с известным результатом.",330,12,Theme.TEXT_DIM);
    }

    boolean active(){ return menu; }
    boolean back(){ boolean old=menu; menu=false; return old; }
    void renderDialog(CenterUi ui) {
        if (!menu) return;
        int x = Math.clamp(menuX,0,Math.max(0,ui.w()-MENU_W));
        int y = Math.clamp(menuY,0,Math.max(0,ui.h()-MENU_HEIGHT));
        article(ui,x,y,MENU_W,MENU_HEIGHT);
        for(int i=0;i<5;i++) {
            int index=i, top=y+5+i*ROW_HEIGHT;
            boolean over=ui.hover(x+4,top,MENU_W-8,ROW_HEIGHT);
            if (over || i==metric)
                ui.box(x+4,top,MENU_W-8,ROW_HEIGHT,6,Theme.alpha(ui.accent(),over?45:28));
            ui.text(x+12,top+11,MODES[i],MENU_W-24,12,i==metric?ui.accent():Theme.TEXT);
            ui.hit(x+4,top,MENU_W-8,ROW_HEIGHT,()->{ metric=index; menu=false; });
        }
    }

    @Override public void close() {
        menu=false;
        selection=null;
        data=null;
        labels=null;
        atlas.close();
    }

    /** Format once when the data changes, never during mouse movement or wheel scrolling. */
    private static final class Labels {
        final String[] cards = new String[8], hints = new String[8], outcomes = new String[3];
        final String[] manual = new String[3], summary = new String[6], axis=new String[5];
        final int[] meters=new int[3];
        final String[] date,titles;
        final String[][] points;
        final String clicks,veto,winRate,total,period,footnote;
        double max;
        Labels(CenterAnalyticsData data, View view) {
            Summary a = data.overall();
            Counts c = a.counts();
            cards[0]=count(c==null?-1:c.kills());
            cards[1]=count(c==null?-1:c.deaths());
            cards[2]=decimal(a.kd(),2);
            cards[3]=count(c==null?-1:c.wins());
            cards[4]=percent(a.accuracy());
            cards[5]=Double.isFinite(a.range()) ? "≈ "+decimal(a.range(),2)+" м" : MISSING;
            cards[6]=count(c==null?-1:c.totems());
            cards[7]=count(a.bestStreak());
            winRate=percent(a.winRate());
            hints[0]="Подтверждённые";
            hints[1]="Не только поражения";
            hints[2]=Double.isFinite(a.kd()) ? "Убийства / смерти" : "Нет данных о смертях или их 0";
            hints[3]=Double.isFinite(a.winRate()) ? winRate+" с известным итогом" : "Нет известных исходов";
            hints[4]=Double.isFinite(a.accuracy()) ? count(c.manualHits())+" попаданий" : "Нет атак с известным итогом";
            hints[5]=Double.isFinite(a.range()) ? "Средняя за попадание" : "Нет измерений дальности";
            hints[6]="Сработали у тебя";
            hints[7]=a.bestStreak()<0 ? "Недостаточно истории" : "Побед подряд";
            for(int i=0;i<8;i++) if (cards[i].equals(MISSING) && (i==0||i==1||i==6))
                hints[i]="Нет данных о событии";
            total="Всего "+count(c==null?-1:c.fightCount());
            outcomes[0]=cards[3];
            outcomes[1]=count(c==null?-1:c.losses());
            outcomes[2]=count(c==null?-1:c.unknown());
            long attempts = c==null?-1:c.manualClicks();
            clicks=count(attempts);
            long[] quantities = {a.issued(), c==null?-1:c.noMiss(), c==null?-1:c.fullCharge()};
            for (int i=0;i<3;i++) {
                manual[i]=count(quantities[i]);
                if (attempts>0 && quantities[i]>0)
                    meters[i]=(int)Math.round(680d*Math.min(1,quantities[i]/(double)attempts));
            }
            veto="Оба фильтра: "+count(c==null?-1:c.both())+". Всего отменено: "+count(a.cancelled())+" (без двойного подсчёта).";
            summary[0]=count(c==null?-1:c.manualHits());
            summary[1]=count(c==null?-1:c.manualMisses());
            summary[2]=estimate(a.damage());
            summary[3]=estimate(a.received());
            summary[4]=c==null || c.fightMillis()<0 ? MISSING : c.fightMillis()/3600000+" ч "+c.fightMillis()/60000%60+" мин";
            summary[5]=Double.isFinite(a.meanMillis()) ? duration(Math.round(a.meanMillis()/1000)) : MISSING;

            int n=data.buckets().size();
            date=new String[n]; titles=new String[n]; points=new String[10][n];
            boolean years = view.from().getYear()!=view.to().getYear();
            for(int i=0;i<n;i++) {
                Bucket b=data.buckets().get(i);
                date[i]=years ? b.first().format(DateTimeFormatter.ofPattern("dd.MM.yy",RU))
                        : DATE.format(b.first()).replace(".","");
                var formatter=years ? FULL_DATE : DATE;
                titles[i]=formatter.format(b.first())+(b.first().equals(b.last()) ? "" : " – "+formatter.format(b.last()));
                for(int m=0;m<10;m++) {
                    double value=b.summary().plot(m/2,m%2!=0);
                    points[m][i]=m/2==2 ? estimate(value) : Double.isFinite(value) ? count((long)value) : MISSING;
                }
            }
            period=data.bucketDays()==1?"По дням":"Интервал: "+data.bucketDays()+" дн.";
            footnote="¹ Доля побед среди боёв с известным исходом. Убийства и смерти учитываются отдельно.  "
                    +" — Нет измерений или основания для расчёта.  ≈ Оценка.";
        }
        void axis(double value) {
            max=value;
            for(int i=0;i<5;i++) {
                double n=value*(i/4d);
                axis[i]=n>=100000 ? String.format(Locale.ROOT,"%.0e",n).replace("e+0","e").replace("e+","e")
                        : Long.toString(Math.round(n));
            }
        }
        private static String count(long n) {
            return n<0 ? MISSING : NumberFormat.getIntegerInstance(RU).format(n);
        }
        private static String decimal(double v,int places) {
            return Double.isFinite(v) ? String.format(RU,"%."+places+"f",v) : MISSING;
        }
        private static String estimate(double v){ return Double.isFinite(v)?"≈ "+decimal(v,1):MISSING; }
        private static String percent(double v){ return Double.isFinite(v)?decimal(v,1)+"%":MISSING; }
        private static String duration(long seconds) { return String.format(RU,"%02d:%02d",seconds/60,seconds%60); }
    }
}
