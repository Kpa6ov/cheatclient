package com.he.cheatclient.gui.gallery;

import static com.he.cheatclient.gui.gallery.ViewerLayout.Control.*;

/** Deterministic aspect/placement/input audit. No client, clipboard, disk I/O or native window. */
public final class GalleryViewerCheck {
    private static long cases;
    private static void require(boolean ok,String message){cases++;if(!ok)throw new AssertionError(message);}
    public static void main(String[] args) {
        int[][] windows={{320,240},{480,270},{640,560},{650,540},{651,540},{980,600},
                {1264,681},{1265,683},{1480,930},{1920,1080},{2560,1440},{768,1024}};
        int[][] imgs={{1,1},{1,24},{56,1},{1919,1080},{1264,681},{455,1024},{16000,1},{1,16000}};
        for(var window:windows)for(int density=1;density<=4;density++)for(float theme:new float[]{.8f,1f,1.3f}){
            int w=(window[0]+density-1)/density,h=(window[1]+density-1)/density;
            for(boolean expanded:new boolean[]{false,true}){
                ViewerLayout l=new ViewerLayout(w,h,density,theme,expanded);
                require(l.canvas.w()>0 && l.canvas.h()>0,"nonempty");
                for(var b:ViewerLayout.Control.values()){
                    var r=l.box(b);require(r.w()>0 && r.h()>0 && r.x()>=0 && r.y()>=0
                            && r.right()<=w && r.bottom()<=h,"button bounds "+b+" "+w+"x"+h);
                    require(b==PERCENT?l.hit(r.cx(),r.cy())==null:l.hit(r.cx(),r.cy())==b,"button hit "+b);
                    for(var c:ViewerLayout.Control.values())if(b.ordinal()<c.ordinal()){
                        var q=l.box(c);require(r.right()<=q.x() || q.right()<=r.x() || r.bottom()<=q.y()
                                || q.bottom()<=r.y(),"buttons intersect "+b+" "+c);
                    }
                }
                for(var im:imgs){
                    int iw=im[0],ih=im[1];
                    var vp=new ViewerLayout.Viewport(); var area=l.canvas;var fit=vp.image(area,iw,ih);
                    require(fit.w()<=area.w() && fit.h()<=area.h(),"contain");
                    require(fit.w()==area.w() || fit.h()==area.h(),"touch fit edge");
                    for(double z:new double[]{1.25,2,8,50,.8,.01,2}){
                        vp.scale(z,area,iw,ih,area.cx(),area.cy());
                        for(double d:new double[]{0,6,-14,99999,-99999,0}){
                            vp.drag(d,-d,area,iw,ih);var pos=vp.image(area,iw,ih);
                            require(vp.zoom>=1 && vp.zoom<=8,"zoom clamp");
                            double f=Math.min((double)area.w()/iw,(double)area.h()/ih)*vp.zoom;
                            require(Math.abs(pos.w()-Math.max(1,iw*f))<=.501 &&
                                    Math.abs(pos.h()-Math.max(1,ih*f))<=.501,"aspect and zoom");
                            if(pos.w()>=area.w()) require(pos.x()<=area.x() && pos.right()>=area.right(),"empty side");
                            else require(Math.abs(pos.cx()-area.cx())<=1 && vp.panX==0,"cannot slide letterbox x");
                            if(pos.h()>=area.h()) require(pos.y()<=area.y() && pos.bottom()>=area.bottom(),"empty top");
                            else require(Math.abs(pos.cy()-area.cy())<=1 && vp.panY==0,"cannot slide letterbox y");
                        }
                    }
                    vp.fit();require(vp.zoom==1 && vp.panX==0 && vp.panY==0 && fit.equals(vp.image(area,iw,ih)),"reset");
                }
            }
        }
        for(int n=1;n<80;n++)for(int i=0;i<n;i++)for(var d:new int[]{-1,1}){
            int k=ViewerLayout.wrap(i,d,n);require(k>=0 && k<n && ViewerLayout.wrap(k,-d,n)==i,"navigation");
        }
        require(ViewerLayout.wrap(-1,1,0)==-1,"empty");
        var canonical=new ViewerLayout(980,600,1,1,false);
        require(canonical.toolbar.h()==66 && canonical.canvas.equals(new ViewerLayout.Rect(0,66,980,474)),"HTML 980");
        var compact=new ViewerLayout(640,560,1,1,false);require(compact.toolbar.h()==56 && compact.canvas.equals(new ViewerLayout.Rect(0,66,640,434)),"HTML 640");
        System.out.println("GalleryViewerCheck PASS: "+cases+" viewport, input and navigation assertions");
    }
}
