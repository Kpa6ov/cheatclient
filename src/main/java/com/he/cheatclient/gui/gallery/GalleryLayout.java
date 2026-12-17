package com.he.cheatclient.gui.gallery;

/** Shared design-space hit/paint geometry for the library; scroll panes are independent. */
record GalleryLayout(float scale,int w,int h,int x,int y,int panelW,int sideW,int barH,int feedH,int cols,int pageMax) {
    record R(int x,int y,int w,int h) {
        int right(){return x+w;} int bottom(){return y+h;} int cx(){return x+w/2;} int cy(){return y+h/2;}
        boolean has(double a,double b){return w>0&&h>0&&a>=x&&a<right()&&b>=y&&b<bottom();}
        R crop(R b){int l=Math.max(x,b.x),t=Math.max(y,b.y);return new R(l,t,Math.max(0,Math.min(right(),b.right())-l),Math.max(0,Math.min(bottom(),b.bottom())-t));}
        R at(int dx,int dy){return new R(x+dx,y+dy,w,h);}
    }
    static int onAccent(int argb) {
        double L=.2126*linear(argb>>>16&255)+.7152*linear(argb>>>8&255)+.0722*linear(argb&255);
        return (L+.05)/.05 >= 1.05/(L+.05) ? 0xff000000 : 0xffffffff;
    }
    private static double linear(int value){double c=value/255d;return c<=.04045?c/12.92:Math.pow((c+.055)/1.055,2.4);}
    static GalleryLayout fit(int lw,int lh,int density,float zoom,int columns) {
        // Treat GUI scale as raster density, not a second application of the device resolution.
        float s=Math.max(.15f,Math.clamp(zoom,.8f,1.35f)/Math.max(1,density));
        int w=Math.max(1,(int)Math.floor(lw/s)),h=Math.max(1,(int)Math.floor(lh/s));
        int pad=w<=650?9:w<=1210?16:Math.clamp(Math.round(w*.024f),12,36);
        int outer=Math.max(1,Math.min(1400,w-2*pad)),x=(w-outer)/2;
        int side=w<=960?0:w<=1210?294:Math.clamp(w/4,304,365);
        int pw=Math.max(1,outer-(side==0?0:15+side)), header=w<=650?116:70;
        int bar=pw<740?99:63, feed;
        if(side==0)feed=Math.max(135,Math.max(335,(int)Math.round(h*.65)));
        else feed=Math.clamp((int)Math.round(h*.69),500,780);
        int total=header+bar+feed+49+2+33;
        int y=Math.max(pad,(h-total)/2);
        int sideH=side==0?Math.max(410,Math.round((outer-28)*9f/16)+348):0;
        int pm=Math.max(0,y+total+sideH+(side==0?16:0)+pad-h);
        return new GalleryLayout(s,w,h,x,y,pw,side,bar,feed,w<=650?2:Math.clamp(columns,2,4),pm);
    }
    int px(int d){return Math.round(d*scale);} int d(double px){return (int)Math.floor(px/scale);}
    int pad(){return w<=1210?13:17;} int gap(){return w<=1210?10:12;} int outer(){return panelW+(sideW==0?0:sideW+15);}
    int headerH(){return w<=650?116:70;}
    R bar(int top){return new R(x+1,y+headerH()+1-top,panelW-2,barH);}
    R feed(int top){var r=bar(top);return new R(r.x,r.bottom(),r.w,feedH);}
    R foot(int top){var r=feed(top);return new R(r.x,r.bottom(),r.w,49);}
    R side(int top){var b=bar(top);return sideW>0?new R(x+panelW+15,b.y-1,sideW,Math.max(80,h-12-(b.y-1))):
        new R(x,foot(top).bottom()+16,panelW,Math.max(410,Math.round((panelW-28)*9f/16)+348));}
    int photoW(){return Math.max(1,(panelW-2-2*pad()-(cols-1)*gap())/cols);}
    int photoH(){return Math.max(1,Math.round(photoW()*9f/16));}
    int rowH(){return photoH()+25+(w<=1210?13:14);}
    static R clampMenu(int x,int y,int width,int height,int screenW,int screenH){
        int w=Math.min(width,Math.max(1,screenW-4)),h=Math.min(height,Math.max(1,screenH-4));
        return new R(Math.clamp(x,2,Math.max(2,screenW-w-2)),Math.clamp(y,2,Math.max(2,screenH-h-2)),w,h);}
}
