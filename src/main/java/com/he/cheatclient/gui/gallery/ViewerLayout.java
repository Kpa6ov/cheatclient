package com.he.cheatclient.gui.gallery;

/** The native viewer uses the HTML toolbar, but never changes the user's desktop display mode. */
final class ViewerLayout {
    enum Control { STAR, COPY, SAVE, EXIT, PREV, NEXT, MINUS, PERCENT, PLUS, FIT, EXPAND }
    record Rect(int x,int y,int w,int h) {
        int right(){return x+w;} int bottom(){return y+h;}
        int cx(){return x+w/2;} int cy(){return y+h/2;}
        boolean has(double px,double py){return px>=x && px<right() && py>=y && py<bottom();}
    }
    final float scale;
    final Rect canvas, toolbar, title;
    final Rect[] controls=new Rect[Control.values().length];
    final boolean compact;
    ViewerLayout(int width,int height,int density,float theme,boolean expanded) {
        width=Math.max(width,1);height=Math.max(height,1);
        scale=Math.max(.001f,Math.min(Math.min(width/310f,height/185f),
                Math.min(1f,Math.clamp(theme,.8f,1.3f)/Math.max(1,density))));
        compact=width/scale<=650;
        int pad=dp(compact?8:22), gap=dp(compact?5:12), box=dp(compact?32:38);
        int row=dp(compact?56:66);
        toolbar=new Rect(0,0,width,row);
        // In the mockup the canvas keeps its 66px top inset even in compact mode.
        int top=expanded?0:dp(66), bottom=expanded?0:dp(60);
        canvas=new Rect(0,top,width,Math.max(1,height-top-bottom));
        int end=width-pad;
        for(int i=Control.EXIT.ordinal(); i>=Control.STAR.ordinal(); i--){
            controls[i]=new Rect(end-box,(row-box)/2,box,box); end-=box+gap;
        }
        title=new Rect(pad,0,Math.max(0,end-pad),row);
        int aw=dp(41),ah=dp(45),margin=dp(16);
        at(Control.PREV,margin,(height-ah)/2,aw,ah);
        at(Control.NEXT,width-margin-aw,(height-ah)/2,aw,ah);
        int[] widths={dp(compact?32:38),dp(compact?40:52),dp(compact?32:38),dp(73),dp(compact?32:38)};
        int zGap=dp(compact?4:9),zHeight=dp(38),zx=(width-(widths[0]+widths[1]+widths[2]+widths[3]+widths[4]+4*zGap))/2;
        for(int i=0;i<widths.length;i++){
            at(Control.values()[Control.MINUS.ordinal()+i],zx,height-dp(10)-zHeight,widths[i],zHeight);
            zx+=widths[i]+zGap;
        }
    }
    int dp(double n){return Math.max(1,(int)Math.round(scale*n));}
    private void at(Control c,int x,int y,int w,int h){controls[c.ordinal()]=new Rect(x,y,w,h);}
    Rect box(Control c){return controls[c.ordinal()];}
    Control hit(double x,double y){
        for(var c:Control.values()) if(c!=Control.PERCENT && box(c).has(x,y)) return c;
        return null;
    }
    static int wrap(int current,int step,int count){
        return count<=0?-1:Math.floorMod(current+step,count);
    }

    /** Zoom is relative to aspect-fit (100%); offsets use logical screen coordinates. */
    static final class Viewport {
        double zoom=1, panX, panY;
        void fit(){zoom=1;panX=0;panY=0;}
        void scale(double mult, Rect canvas,int iw,int ih,double x,double y) {
            if(!Double.isFinite(mult)||mult<=0) return;
            double prior=zoom;
            zoom=Math.clamp(zoom*mult,1,8);
            double gain=zoom/prior;
            // Keep the point under the cursor still unless an image edge is reached.
            double rx=x-(canvas.x+canvas.w*.5), ry=y-(canvas.y+canvas.h*.5);
            panX=rx-(rx-panX)*gain; panY=ry-(ry-panY)*gain;
            image(canvas,iw,ih);
        }
        void drag(double dx,double dy,Rect canvas,int iw,int ih) {
            if(Double.isFinite(dx)&&Double.isFinite(dy)){panX+=dx;panY+=dy;}
            image(canvas,iw,ih);
        }
        Rect image(Rect canvas,int iw,int ih) {
            if(iw<=0||ih<=0){panX=0;panY=0;return new Rect(canvas.cx(),canvas.cy(),0,0);}
            double fit=Math.min(canvas.w/(double)iw,canvas.h/(double)ih);
            int w=Math.max(1,(int)Math.round(iw*fit*zoom)),h=Math.max(1,(int)Math.round(ih*fit*zoom));
            double mx=Math.max(0,(w-canvas.w)*.5),my=Math.max(0,(h-canvas.h)*.5);
            panX=Math.clamp(panX,-mx,mx);panY=Math.clamp(panY,-my,my);
            return new Rect(canvas.x+(int)Math.round((canvas.w-w)*.5+panX),
                    canvas.y+(int)Math.round((canvas.h-h)*.5+panY),w,h);
        }
    }
}
