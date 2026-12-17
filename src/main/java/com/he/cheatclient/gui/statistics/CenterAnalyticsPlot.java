package com.he.cheatclient.gui.statistics;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static com.he.cheatclient.gui.statistics.CenterAnalyticsData.Bucket;

/**
 * Geometry is in StatisticsCenter.html content coordinates. Only vector art is rasterised;
 * labels, hover state and the cursor stay outside the texture and use the screen's transform.
 */
final class CenterAnalyticsPlot {
    static final int WIDTH = 1101, HEIGHT = 430;
    static final int LEFT = 55, RIGHT = 680, TOP = 241, BOTTOM = 377;
    static final int RIGHT_CARD = 733, LEFT_WIDTH = 718;
    static final int WHEEL_X = 917, WHEEL_Y = 270;
    private static final int MUTED_RING = 0xff686c82;

    record Colors(int accent, int red, int green, int blue, int gold, int panel, int grid, int dim) {
        int card(int i) {
            return switch (i) {
                case 0, 4 -> accent;
                case 1 -> red;
                case 2, 5 -> blue;
                case 3, 7 -> green;
                case 6 -> gold;
                default -> throw new IllegalArgumentException("card");
            };
        }
    }

    private final CenterAnalyticsData data;
    private final int metric, firstCard;
    private final Colors colors;
    final double maximum;
    final boolean available;

    CenterAnalyticsPlot(CenterAnalyticsData data, int metric, boolean analytics, Colors colors) {
        this.data = data;
        this.metric = metric;
        this.firstCard = analytics ? 4 : 0;
        this.colors = colors;
        double peak = 4;
        boolean any = false;
        for (Bucket b : data.buckets()) {
            for (int i = 0; i < 2; i++) {
                double value = b.summary().plot(metric,i == 1);
                if (Double.isFinite(value)) {
                    peak = Math.max(peak,value);
                    any = true;
                }
            }
        }
        double unit = 4 * Math.pow(10,Math.floor(Math.log10(peak/4)));
        double ceiling = Math.ceil(peak / unit) * unit;
        maximum = Double.isFinite(ceiling) ? ceiling : peak;
        available = any;
    }

    static int cardX(int col) { return (int)Math.round(col*278.5); }
    static int cardWidth(int col) { return cardX(col+1)-13-cardX(col); }
    static int indexAt(int x, int length) {
        double portion = (x - (double) LEFT) / (RIGHT-LEFT);
        return (int)Math.round(Math.clamp(portion,0,1) * (length-1));
    }
    static double pointX(int index,int length) {
        return length == 1 ? (LEFT+RIGHT)*.5 : LEFT + (RIGHT-LEFT)*index/(double)(length-1);
    }

    BufferedImage raster(int width, int height) {
        BufferedImage image = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(width/(double)WIDTH,height/(double)HEIGHT);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            for (int i = 0; i < 4; i++) drawCard(g,i);
            drawPlot(g);
            drawWheel(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    private void drawPlot(Graphics2D g) {
        g.setColor(new Color(colors.grid));
        g.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER,1,new float[]{3,4},0));
        for (int i = 0; i <= 4; i++) {
            int y = TOP + (BOTTOM-TOP)*i/4;
            g.drawLine(LEFT,y,RIGHT,y);
        }
        if (!available) return;
        List<Bucket> buckets = data.buckets();
        for (int index = 0; index < 2; index++) {
            double[] values = new double[buckets.size()];
            for (int j=0; j<values.length; j++) values[j] = buckets.get(j).summary().plot(metric,index==1);
            series(g,values,index==0 ? colors.accent : colors.red,LEFT,RIGHT,TOP,BOTTOM,maximum,
                    false,index==0);
        }
    }

    private void drawCard(Graphics2D g,int col) {
        int card = firstCard + col, rgb = colors.card(card), x = cardX(col);
        g.setColor(alpha(rgb,28));
        g.fill(new RoundRectangle2D.Double(x+17,16,30,30,16,16));
        Graphics2D icon = (Graphics2D)g.create();
        try {
            icon.translate(x+23,22);
            icon.scale(.75,.75);
            icon.setColor(new Color(rgb));
            icon.setStroke(stroke(1.8f));
            drawIcon(icon,card);
        } finally {
            icon.dispose();
        }
        double[] values = new double[data.buckets().size()];
        double peak = 1;
        for (int i = 0; i < values.length; i++) {
            values[i] = data.buckets().get(i).summary().card(card);
            if (Double.isFinite(values[i])) peak = Math.max(peak,values[i]);
        }
        int right = x+cardWidth(col)-17;
        series(g,values,rgb,right-99,right,51,77,peak,true,true);
    }

    /** Gap-aware paths: an isolated measurement gets a dot, never a segment to an invented zero. */
    private void series(Graphics2D g,double[] values,int rgb,double left,double right,double top,
                        double bottom,double peak,boolean small,boolean shade) {
        double[] xs = new double[values.length], ys = new double[values.length];
        for (int i=0; i<values.length; i++) {
            xs[i] = values.length==1 ? (left+right)*.5 : left+(right-left)*i/(values.length-1);
            ys[i] = bottom-(values[i]/peak)*(bottom-top);
        }
        int start = 0;
        while (start < values.length) {
            if (!Double.isFinite(values[start])) { start++; continue; }
            int end = start+1;
            Path2D path = new Path2D.Double();
            path.moveTo(xs[start],ys[start]);
            while (end < values.length && Double.isFinite(values[end])) {
                path.lineTo(xs[end],ys[end]);
                end++;
            }
            if (shade && end-start > 1) {
                double floor = small ? bottom+5 : bottom;
                Path2D fill = (Path2D) path.clone();
                fill.lineTo(xs[end-1],floor);
                fill.lineTo(xs[start],floor);
                fill.closePath();
                g.setPaint(small ? alpha(rgb,20) : new GradientPaint(0,(float)top,alpha(rgb,71),
                        0,(float)floor,alpha(rgb,3)));
                g.fill(fill);
            }
            g.setStroke(stroke(small ? 1.8f : 2.4f));
            g.setColor(new Color(rgb));
            g.draw(path);
            if (end-start == 1 || (!small && values.length<10)) {
                double r = small ? 2 : 3.6;
                for (int i=start; i<end; i++) {
                    var circle = new Ellipse2D.Double(xs[i]-r,ys[i]-r,2*r,2*r);
                    g.setColor(new Color(small ? rgb : colors.panel));
                    g.fill(circle);
                    if (!small) {
                        g.setColor(new Color(rgb));
                        g.setStroke(stroke(2));
                        g.draw(circle);
                    }
                }
            }
            start=end;
        }
    }

    private void drawWheel(Graphics2D g) {
        var c = data.overall().counts();
        double total = c == null || c.wins()<0 || c.losses()<0 || c.unknown()<0
                ? 0 : (double)c.wins()+c.losses()+c.unknown();
        g.setStroke(new BasicStroke(13,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
        if (total <= 0) {
            g.setColor(new Color(colors.grid));
            g.draw(new Ellipse2D.Double(WHEEL_X-63,WHEEL_Y-63,126,126));
            return;
        }
        long[] parts = {c.wins(),c.losses(),c.unknown()};
        int[] tones = {colors.green,colors.red,colors.dim};
        int nonzero = 0;
        for (long n : parts) if (n>0) nonzero++;
        double angle = 90;
        for (int i=0; i<3; i++) {
            if (parts[i] == 0) continue;
            double extent = 360d * parts[i]/total;
            double gap = nonzero==1 ? 0 : Math.min(2.4,extent/3);
            g.setColor(new Color(tones[i]));
            g.draw(new Arc2D.Double(WHEEL_X-63,WHEEL_Y-63,126,126,angle-gap/2,-extent+gap,Arc2D.OPEN));
            angle -= extent;
        }
    }

    private static Color alpha(int rgb,int a) { return new Color(rgb & 0x00ffffff | (a<<24),true); }
    private static BasicStroke stroke(float size) {
        return new BasicStroke(size,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND);
    }

    // Same 24-unit paths as the approved HTML, without a new icon font dependency.
    private static void drawIcon(Graphics2D g,int n) {
        switch (n) {
            case 0 -> { line(g,4,20,9,15); line(g,5,12,12,19); line(g,8,13,17,4,21,3,20,8,11,17); }
            case 1 -> {
                g.draw(new Arc2D.Double(4,2,16,16,-60,300,Arc2D.OPEN));
                line(g,8,17,8,20,16,20,16,17); line(g,9,11,9,12); line(g,15,11,15,12); line(g,12,18,12,20);
            }
            case 2,4 -> {
                g.draw(new Ellipse2D.Double(3,3,18,18));
                line(g,12,1,12,6); line(g,12,18,12,23); line(g,1,12,6,12); line(g,18,12,23,12);
            }
            case 3 -> {
                line(g,6,9,6,4,18,4,18,9);
                g.draw(new Arc2D.Double(6,3,12,12,180,180,Arc2D.OPEN));
                Path2D p=new Path2D.Double();
                p.moveTo(6,6);p.lineTo(2,6);p.quadTo(2,13,7,13);
                p.moveTo(18,6);p.lineTo(22,6);p.quadTo(22,13,17,13);
                g.draw(p); line(g,12,15,12,20); line(g,7,21,17,21);
            }
            case 5 -> { line(g,2,12,22,12); line(g,17,7,22,12,17,17); line(g,7,7,2,12,7,17); }
            case 6 -> { g.draw(new Rectangle2D.Double(9,3,6,6));
                line(g,3,9,21,9,21,13,16,13,16,17,14,17,14,21,10,21,10,17,8,17,8,13,3,13,3,9); }
            case 7 -> line(g,14,2,4,14,11,14,10,22,20,9,13,9,14,2);
            default -> throw new IllegalArgumentException("icon");
        }
    }

    private static void line(Graphics2D g,int... vertices) {
        Path2D p = new Path2D.Double();
        p.moveTo(vertices[0],vertices[1]);
        for (int i=2; i<vertices.length; i+=2) p.lineTo(vertices[i],vertices[i+1]);
        g.draw(p);
    }
}
