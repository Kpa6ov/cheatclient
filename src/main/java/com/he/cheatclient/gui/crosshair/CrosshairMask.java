package com.he.cheatclient.gui.crosshair;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/**
 * An opaque-white coverage mask, independent of tint, speed, opacity and time.
 * Moving segments share one arm (or corner) rotated about the original centre.
 */
record CrosshairMask(int shape, double size, double width, double gap, double dotRadius,
                     double border, boolean round) {
    static final int ARM = 9, CORNER = 10, HIT = 11;

    static CrosshairMask of(CrosshairSettings s, double border) {
        int type = s.integer("shape");
        double r = (type == 4 || s.flag("dot")) ? s.number("ds") / 2 : 0;
        double gap = type == 1 || type == 5 || type == 7 ? s.number("gap") : 0;
        if (s.flag("dynamic") && (type == 1 || type == 5 || type == 7)) {
            type = type == 7 ? CORNER : ARM;
            gap = r = 0;
        }
        return new CrosshairMask(type, s.number("size"), s.number("width"), gap, r, border, s.flag("round"));
    }

    static CrosshairMask dot(double diameter, double border) {
        return new CrosshairMask(2, diameter, 0, 0, 0, border, false);
    }

    static CrosshairMask ring(double radius) {
        return new CrosshairMask(3, radius, 1, 0, 0, 0, false);
    }

    static CrosshairMask hit() {
        return new CrosshairMask(HIT, 10, 1, 0, 0, 0, false);
    }

    int extent() {
        // A diamond's sharp join extends sqrt(2) times the half-stroke.
        double half = (width / 2 + border) * (shape == 6 && !round ? Math.sqrt(2) : 1);
        double radius = shape == 2 ? size / 2 + border : Math.max(dotRadius + border, gap + size + half);
        return (int) Math.ceil(radius) + 1;
    }

    BufferedImage raster(int density) {
        int half = extent() * density;
        BufferedImage image = new BufferedImage(half * 2, half * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.translate(half, half);
            g.scale(density, density);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(Color.WHITE);
            if (shape != 2) {
                g.setStroke(stroke());
                g.draw(path());
            }
            double r = shape == 2 ? size / 2 : dotRadius;
            if (r > 0) g.fill(circle(r + border));
        } finally {
            g.dispose();
        }
        return image;
    }

    private BasicStroke stroke() {
        return new BasicStroke((float) (width + border * 2),
                round ? BasicStroke.CAP_ROUND : BasicStroke.CAP_BUTT,
                round ? BasicStroke.JOIN_ROUND : BasicStroke.JOIN_MITER);
    }

    /** Same outer contour as raster(), including the end caps; used to fit nearby HUD readouts. */
    Shape contour() {
        return shape == 2 ? circle(size / 2 + border) : stroke().createStrokedShape(path());
    }

    private static Ellipse2D circle(double r) {
        return new Ellipse2D.Double(-r, -r, 2 * r, 2 * r);
    }

    private Path2D path() {
        Path2D.Double p = new Path2D.Double();
        // Canvas uses butt caps with an explicit border at each exposed end.
        double cap = round ? 0 : border;
        double far = gap + size;
        switch (shape) {
            case 0, 1, 5, ARM -> {
                double start = gap == 0 && shape != ARM ? 0 : gap - cap;
                p.moveTo(start, 0);
                p.lineTo(far + cap, 0);
                if (shape == ARM) break;
                p.moveTo(-start, 0);
                p.lineTo(-far - cap, 0);
                p.moveTo(0, start);
                p.lineTo(0, far + cap);
                if (shape != 5) {
                    p.moveTo(0, -start);
                    p.lineTo(0, -far - cap);
                }
            }
            case 3, 4 -> p.append(circle(size), false);
            case 6 -> {
                p.moveTo(0, -size);
                p.lineTo(size, 0);
                p.lineTo(0, size);
                p.lineTo(-size, 0);
                p.closePath();
            }
            case 7, CORNER, HIT -> {
                for (int i = 1; i >= (shape == CORNER ? 1 : -1); i -= 2) {
                    for (int j = 1; j >= (shape == CORNER ? 1 : -1); j -= 2) {
                        if (shape == HIT) {
                            p.moveTo(6 * i, 6 * j);
                            p.lineTo(10 * i, 10 * j);
                        } else {
                            p.moveTo(i * (gap - cap), j * far);
                            p.lineTo(i * far, j * far);
                            p.lineTo(i * far, j * (gap - cap));
                        }
                    }
                }
            }
            default -> throw new IllegalStateException("Unknown crosshair " + shape);
        }
        return p;
    }
}
