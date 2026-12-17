package com.he.cheatclient.gui;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Geometry uses actual bundled font advances. No Minecraft instance, windows or user data. */
public final class ClickGuiTabBarCheck {
    private static int layouts, clicks, hints;
    private static final String[] LABELS = {"Модули", "Аккаунты", "Конфиги", "Статистика", "Галерея", "HUD"};
    private static final String[] HINTS = {"ЛКМ — включить · ПКМ — настройки", "ЛКМ — действия с аккаунтом",
        "ЛКМ — применить · ПКМ — меню", "Настройки HUD и превью", "ЛКМ · ПКМ"};

    public static void main(String[] args) throws Exception {
        check(ClickGuiTabBar.COUNT == LABELS.length, "six tabs");
        for (int i = 0; i < LABELS.length; i++) {
            var e = ClickGuiTabBar.entry(i);
            check(LABELS[i].equals(e.label), "order");
            if (i == 3 || i == 4) check(e.page == null, "links are not persistable pages");
            else check(e.page != null && e.name().equals(e.page.name()), "inline page");
        }
        try (var in = Files.newInputStream(Path.of("src/main/resources/assets/cheatclient/font/inter_medium.ttf"))) {
            var font = Font.createFont(Font.TRUETYPE_FONT, in);
            var g = new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB).createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
                var bar = new ClickGuiTabBar();
                for (int[] dim : new int[][]{{320,240},{640,360},{854,480},{980,600},{1264,681},{1280,720},
                        {1366,768},{1600,900},{1920,1080},{2560,1440},{3840,2160},{720,1000}}) {
                    for (int gui = 1; gui <= 4; gui++) {
                        int w = (dim[0]+gui-1)/gui, h = (dim[1]+gui-1)/gui;
                        for (float zoom : new float[]{0.75f,0.9f,1f,1.15f,1.25f}) {
                            float fit = Math.min(1f, Math.min((w-8)/980f,(h-8)/600f));
                            float scale = Math.min(fit, fit * zoom);
                            GuiMetrics m = GuiMetrics.of(scale);
                            int ww = Math.round(980*scale), wh = Math.round(600*scale);
                            int wx = (w-ww)/2, wy = (h-wh)/2, pad = m.pad + m.dp(2);
                            int start=wx+m.sideW+pad, right=wx+ww-pad;
                            int y=wy+m.titleH+(m.tabsH-m.tabH)/2;
                            int[] a=advances(g, font, 11f, m.u, gui, LABELS);
                            bar.layout(start,right,y,m.tabH,m.dp(9),m.dp(4),a);
                            verify(bar,a,start,right,true);
                            int[] hs=advances(g,font,10f,m.u,gui,HINTS);
                            for(int hw:hs) if(hw<=bar.hintRoom(m.dp(8))) {
                                check(right-hw>=bar.x(5)+bar.width(5)+m.dp(8),"hint crosses HUD");
                                hints++;
                            }
                        }
                    }
                }
                // Synthetic constraints, including 0/1px, inflexible font widths and repeated resizes.
                int[] a={44,53,43,69,46,25};
                for(int room=500;room>=0;room--) {
                    bar.layout(11,11+room,13,24,9,4,a);
                    verify(bar,a,11,11+room,false);
                    check(bar.width(5)>=Math.min(room,a[5]),"HUD not reserved");
                }
            } finally { g.dispose(); }
        }
        System.out.printf("ClickGuiTabBarCheck PASS: %d layouts, %d hit/boundary checks, %d hint cases%n",
                layouts,clicks,hints);
    }

    private static int[] advances(Graphics2D g, Font f,float size,float s,int gui,String[] labels) {
        FontMetrics fm=g.getFontMetrics(f.deriveFont(Font.PLAIN, size*Math.max(0.05f,s)*gui));
        return Arrays.stream(labels).mapToInt(t->Math.round(fm.stringWidth(t)/(float)gui)).toArray();
    }

    private static void verify(ClickGuiTabBar b,int[] a,int start,int right,boolean natural) {
        layouts++;
        int last=start;
        for(int i=0;i<ClickGuiTabBar.COUNT;i++) {
            int x=b.x(i),w=b.width(i),y=b.y(),h=b.height();
            check(x>=last && w>=0 && x+w<=right,"overlap/outside");
            if(natural) check(w>=a[i],"truncated label in real viewport: "+i);
            if(w>0 && h>0) {
                for(double px:new double[]{x,x+.5*w,x+w-.01})
                    for(double py:new double[]{y,y+.5*h,y+h-.01})
                        for(int j=0;j<a.length;j++) {
                            check(b.contains(j,px,py)==(j==i),"overlapping/wrong hit"); clicks++;
                        }
            }
            check(!b.contains(i,x-.01,y) && !b.contains(i,x+w,y) &&
                  !b.contains(i,x,y-.01) && !b.contains(i,x,y+h),"exclusive boundary");
            clicks+=4;
            last=x+w;
        }
    }

    private static void check(boolean ok,String message) {
        if(!ok) throw new AssertionError(message);
    }
}
