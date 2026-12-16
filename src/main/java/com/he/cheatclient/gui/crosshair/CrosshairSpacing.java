package com.he.cheatclient.gui.crosshair;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;

/**
 * Minimal Y-only adjustment for vanilla feedback and the independent FullCharge pill.
 * Work in GUI pixels about the actual projected centre (not the rounded vanilla sprite origin).
 */
public final class CrosshairSpacing {
    private CrosshairSettings body;
    private CrosshairImage image;
    private double gap;
    private Shape outline;
    private double cx, cy, ring;
    private int height, vanillaBottom;

    public void begin(CrosshairSettings settings, CrosshairImage png, CrosshairFrame frame,
                      double centerX, double centerY, int screenHeight) {
        cx = centerX;
        cy = centerY;
        height = screenHeight;
        vanillaBottom = 0;
        // Reserve the entire ring to avoid jumping as it fills up.
        ring = settings.flag("charge") ? CrosshairEffects.radius(settings) : 0;
        CrosshairSettings s = CrosshairRenderer.body(settings, png);
        double next = Math.ceil(4 * CrosshairEffects.gap(s, frame)) / 4;
        if (body == s && image == png && next == gap) return;
        body = s;
        image = png;
        gap = next;
        outline = contour(s, png, next);
    }

    private static Shape contour(CrosshairSettings s, CrosshairImage image, double gap) {
        if (s.number("alpha") == 0) return null;
        AffineTransform rotation = AffineTransform.getRotateInstance(Math.toRadians(s.number("angle")));
        Shape shape;
        if (s.integer("shape") == 8) {
            double w = image.width() * s.number("scale") / 100;
            double h = s.flag("keep") ? image.height() * s.number("scale") / 100 : w;
            shape = new Rectangle2D.Double(s.number("x") - w / 2, s.number("y") - h / 2, w, h);
        } else {
            double border = s.flag("outline") ? s.number("ow") : 0;
            shape = new CrosshairMask(s.integer("shape"), s.number("size"), s.number("width"),
                    gap, 0, border, s.flag("round")).contour();
        }
        return rotation.createTransformedShape(shape);
    }

    public int vanilla(int x, int y, int visibleHeight) {
        int offset = offset(x, y, 16, visibleHeight, 0);
        vanillaBottom = y + offset + visibleHeight;
        return offset;
    }

    public int pill(int x, int y, int width, int pillHeight) {
        return offset(x, y, width, pillHeight, Math.max(0, vanillaBottom + 1 - y));
    }

    private int offset(int x, int y, int w, int h, int min) {
        int limit = Math.min(128, height - y - h);
        if (min == 0 && !intersects(x - cx, y - cy, w, h)) return 0;
        for (int d = Math.max(1, min); d <= limit; d++) {
            if (!intersects(x - cx, y - cy + d - 1, w, h + 1)) return d;
        }
        // An oversized custom PNG need not have free space. Never displace feedback off-screen.
        return min <= limit ? min : 0;
    }

    private boolean intersects(double x, double y, double w, double h) {
        if (outline != null && outline.intersects(x, y, w, h)) return true;
        // Both feedback elements span the screen centre horizontally.
        return ring > 0 && y < ring + .5 && Math.hypot(Math.max(-x, x + w), y + h) > ring - .5;
    }
}
