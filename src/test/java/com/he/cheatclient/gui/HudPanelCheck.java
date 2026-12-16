// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

import static com.he.cheatclient.gui.HudPanel.Escape.Action.*;

/** The same projection and Esc latch as HudEditScreen, without Minecraft or OS input. */
public final class HudPanelCheck {
    private HudPanelCheck() {}

    public static void main(String[] args) {
        HudPanel panel = new HudPanel();
        HudPanel.Frame start = panel.frame(980,600,false);
        assert start.x() == 0 && start.y() == 0 && !start.collapsed();
        assert start.rows() >= 17;
        assert panel.grab(start,86,15) == null;   // grid button
        assert panel.grab(start,127,15) == null;  // collapse button
        assert panel.grab(start,25,37) == null;   // search/back
        assert panel.grab(start,25,57) == null;   // first list row
        assert panel.grab(start,0,15) == null;    // outside the visible frame
        HudPanel.Grab grip = panel.grab(start,25.25,15.75);
        assert grip != null;

        panel.move(grip,25.25+200,15.75+60,980,600);
        HudPanel.Frame floating = panel.frame(980,600,false);
        assert floating.x() == 200 && floating.y() == 60;
        assert !floating.contains(25.25,15.75);
        assert floating.grip(225.25,75.75);
        assert !floating.grip(286,75);
        assert !floating.grip(225,97);
        checkTab(panel,980,600);
        checkTab(panel,632,341);
        assert panel.frame(980,600,false).equals(floating);

        int frames = 0;
        int[][] windows = {{980,600},{1264,681},{1265,683},{1920,1080},{320,240},{2560,1440}};
        for (int[] physical : windows) for (int scale = 1; scale <= 4; scale++) {
            int width = Math.ceilDiv(physical[0],scale);
            int height = Math.ceilDiv(physical[1],scale);
            int limit = width - HudPanel.WIDTH;
            if (limit < 40 || height < HudPanel.MIN_HEIGHT) {
                checkTab(panel,width,height);
                continue;
            }
            for (int x = -24; x <= limit + 24; x++) {
                panel.move(grip,x+25.25,x+15.75,width,height);
                HudPanel.Frame frame = panel.frame(width,height,false);
                assert frame.x() == (x <= 10 ? 0 : x >= limit - 10 ? limit : x);
                assert frame.y() == Math.clamp(x,0,height-frame.h());
                assert frame.contains(frame.x()+25,frame.y()+15);
                assert !frame.contains(frame.x()+25,frame.y()+frame.h());
                assert !frame.contains(frame.x()+frame.w(),frame.y()+15);
                // Last selectable row never overlaps the group command, even at minimum height.
                assert frame.rows() > 0;
                assert HudPanel.LIST_TOP + frame.rows()*HudPanel.ROW <= frame.h()-100;
                checkTab(panel,width,height);
                assert frame.equals(panel.frame(width,height,false));
                frames++;
            }
        }

        panel.move(grip,5000,5000,980,600);
        for (int[] physical : windows) for (int scale=1; scale<=4; scale++) {
            int width=Math.ceilDiv(physical[0],scale), height=Math.ceilDiv(physical[1],scale);
            HudPanel.Frame frame=panel.frame(width,height,false);
            if (!frame.collapsed()) {
                assert frame.x()+frame.w()==width && frame.y()+frame.h()==height;
                assert !frame.contains(12,40);
            }
            checkTab(panel,width,height);
        }
        // Moving horizontally while the viewport is short must not destroy the previous vertical dock.
        panel.move(grip,-500,-500,632,341);
        HudPanel.Frame restored=panel.frame(980,600,false);
        assert restored.x()==0 && restored.y()+restored.h()==600;
        checkEscape();
        System.out.println("HudPanelCheck OK: "+frames+" drag positions, docks, resize, compact hits, Esc hold/release");
    }

    private static void checkTab(HudPanel panel,int width,int height) {
        HudPanel.Frame tab=panel.frame(width,height,true);
        assert tab.collapsed() && tab.x()>=0 && tab.y()>=0;
        assert tab.x()+tab.w()<=width && tab.y()+tab.h()<=height;
        assert tab.contains(tab.x(),tab.y());
        assert tab.contains(tab.x()+tab.w()-.01,tab.y()+tab.h()-.01);
        assert !tab.contains(tab.x()+tab.w(),tab.y());
        assert !tab.contains(tab.x(),tab.y()+tab.h());
        assert !tab.contains(tab.x()-0.01,tab.y());
        assert !tab.contains(tab.x(),tab.y()-0.01);
        assert panel.grab(tab,tab.x()+5,tab.y()+5)==null;
    }

    private static void checkEscape() {
        HudPanel.Escape esc=new HudPanel.Escape();
        esc.blockUntilRelease();
        assert esc.press(false,false,false)==NONE && !esc.closing() && !esc.release();
        assert esc.press(true,false,false)==BLUR;
        assert esc.press(false,false,false)==NONE && !esc.release();
        assert esc.press(false,true,true)==PREVIEW;
        assert esc.press(false,false,true)==NONE && !esc.release();
        assert esc.press(false,false,true)==LIST;
        for (int i=0;i<30;i++) assert esc.press(false,false,false)==NONE;
        assert !esc.closing() && !esc.release();
        assert esc.press(false,false,false)==NONE && esc.closing();
        for (int i=0;i<30;i++) assert esc.press(false,false,false)==NONE && esc.closing();
        assert esc.release() && !esc.release() && !esc.closing();
    }
}
