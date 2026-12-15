package com.he.cheatclient.module.render;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/** CPU-side crop and palette. Never inspect the pixels from the frame renderer. */
record MediaArt(BufferedImage square, int accent) {
    static final int SIZE = 320;
    private static final double[] LINEAR = new double[256];
    static {
        for (int i = 0; i < LINEAR.length; i++) {
            double channel = i / 255.0;
            LINEAR[i] = channel <= .04045 ? channel / 12.92 : Math.pow((channel + .055) / 1.055, 2.4);
        }
    }

    /** Retry a transient texture upload failure, without uploading or logging every tick. */
    static final class UploadRetry {
        private static final long BACKOFF_NANOS = 1_000_000_000L;
        private int uploadedMask = -1, failedMask = -1;
        private long retryAt;

        boolean shouldTry(int mask, long now) {
            return mask != uploadedMask && (mask != failedMask || now - retryAt >= 0);
        }

        void succeeded(int mask) {
            uploadedMask = mask;
            failedMask = -1;
        }

        void failed(int mask, long now) {
            uploadedMask = -1;
            failedMask = mask;
            retryAt = now + BACKOFF_NANOS;
        }

        void reset() {
            uploadedMask = failedMask = -1;
        }
    }

    static MediaArt from(BufferedImage image) {
        int side = Math.min(image.getWidth(), image.getHeight());
        int x = (image.getWidth() - side) / 2, y = (image.getHeight() - side) / 2;
        BufferedImage square = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = square.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, SIZE, SIZE, x, y, x + side, y + side, null);
        } finally {
            g.dispose();
        }
        return new MediaArt(square, sample(square));
    }

    /** Mask the already scaled original: radius changes never decode a file or resample its palette. */
    BufferedImage masked(int radius, int designSide) {
        if (radius <= 0) return square;
        float diameter = Math.min(SIZE, 2f * SIZE * radius / designSide);
        BufferedImage result = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fill(new RoundRectangle2D.Float(0, 0, SIZE, SIZE, diameter, diameter));
            g.setComposite(AlphaComposite.SrcIn);
            g.drawImage(square, 0, 0, null);
        } finally {
            g.dispose();
        }
        return result;
    }

    private static int sample(BufferedImage square) {
        // Choose a prevalent colourful bucket instead of averaging unrelated hues to grey.
        int[] counts = new int[512], red = new int[512], green = new int[512], blue = new int[512];
        int best = 0;
        for (int y = 2; y < SIZE; y += 5) {
            for (int x = 2; x < SIZE; x += 5) {
                int argb = square.getRGB(x, y);
                if ((argb >>> 24) < 160) continue;
                int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
                int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
                if (max - min < 32 || max < 112 || luminance(argb) < .16) continue;
                int bucket = (r >> 5) << 6 | (g >> 5) << 3 | (b >> 5);
                red[bucket] += r;
                green[bucket] += g;
                blue[bucket] += b;
                if (++counts[bucket] > counts[best]) best = bucket;
            }
        }
        int n = counts[best];
        return n < 8 ? 0 : 0xFF000000 | red[best] / n << 16 | green[best] / n << 8 | blue[best] / n;
    }

    private static double luminance(int color) {
        return .2126 * LINEAR[color >> 16 & 255] + .7152 * LINEAR[color >> 8 & 255]
                + .0722 * LINEAR[color & 255];
    }

    private static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }

    int readableAccent(int background, int fallback) {
        return accent != 0 && contrast(accent, background) >= 3 ? accent : fallback;
    }

    static int iconInk(int button) {
        int dark = 0xFF111116;
        return contrast(button, dark) >= contrast(button, 0xFFFFFFFF) ? dark : 0xFFFFFFFF;
    }

    /** Small sample illustration for an empty HUD preview only. Never used during playback. */
    static MediaArt demo() {
        BufferedImage art = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = art.createGraphics();
        try {
            Random random = new Random(444);
            g.setPaint(new GradientPaint(0, 0, new Color(0x30285D), 0, 104, new Color(0xE75C69)));
            g.fillRect(0, 0, SIZE, 104);
            g.setPaint(new GradientPaint(0, 104, new Color(0xE75C69), 0, 200, new Color(0xFFBF71)));
            g.fillRect(0, 104, SIZE, SIZE - 104);
            g.setColor(new Color(0x99FFFFFF, true));
            for (int i = 0; i < 60; i++) g.fillRect(random.nextInt(SIZE), random.nextInt(110), 2, 2);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0xFFF0C4));
            g.fillOval(96, 61, 148, 148);
            int[] layers = {0x8531285E, 0xFF31285E, 0xFF11112B};
            for (int i = 0; i < layers.length; i++) {
                g.setColor(new Color(layers[i], true));
                for (int x = 0; x < SIZE; x += 4) {
                    int y = (int) (176 + 31 * i - .28 * Math.abs(x - 160)
                            + 17 * Math.sin(x * .04 + 3 * i) + random.nextInt(9));
                    g.fillRect(x, y, 4, SIZE - y);
                }
            }
            Color skyline = new Color(0x090D21), light = new Color(0xFFB68A);
            for (int i = 0; i < 62; i++) {
                int x = random.nextInt(SIZE), h = 20 + random.nextInt(75) + Math.abs(x - 160) * 2 / 5;
                g.setColor(skyline);
                g.fillRect(x, SIZE - h, 10, h);
                g.setColor(light);
                for (int j = 0; j < 12; j++) {
                    if (random.nextFloat() > .59f) g.fillRect(x + 2, SIZE + 6 - h + j * 7, 3, 3);
                }
            }
        } finally {
            g.dispose();
        }
        return new MediaArt(art, sample(art));
    }
}
