package com.he.cheatclient.module.render;

import java.awt.Color;
import java.awt.image.BufferedImage;

import static com.he.cheatclient.module.render.MediaLayout.Hit;
import static com.he.cheatclient.module.render.MediaLayout.Rect;

/** Java 21-only checks. No game, GPU, SMTC, audio changes or media files required. */
public final class MediaLayoutCheck {
    private static final String[] MODES = {"Classic", "Compact", "Cover"};
    // Physical windows: 1264×681 @2 (rounded up), 1920×1080 @2 and 980×600 @1.
    private static final int[][] WINDOWS = {{632, 341}, {960, 540}, {980, 600}};
    private static final int[] SCALES = {50, 75, 100, 125, 150, 200};

    public static void main(String[] args) {
        reference();
        int tested = 0;
        for (String mode : MODES) for (int[] viewport : WINDOWS) for (int scale : SCALES) {
            for (double duration : new double[]{0, 225, 900, 3661, 45_000}) {
                for (int mask = 0; mask < 4; mask++) {
                    MediaLayout l = new MediaLayout(mode, scale, viewport[0], viewport[1],
                            (mask & 1) != 0, (mask & 2) != 0, duration);
                    check(l, viewport, scale);
                    tested++;
                }
            }
        }
        checkMotion();
        checkArt();
        checkUploadRetry();
        System.out.println("MediaLayoutCheck: " + tested + " variants, clocks, animation and artwork passed");
    }

    private static void reference() {
        var classic = new MediaLayout("Classic", 100, 980, 600, true, true, 225);
        var compact = new MediaLayout("Compact", 100, 980, 600, true, true, 225);
        var cover = new MediaLayout("Cover", 100, 980, 600, true, true, 225);
        require(classic.card.equals(new Rect(0, 0, 244, 100)), "Classic card");
        require(classic.art.equals(new Rect(10, 10, 59, 59)), "Classic cover");
        require(classic.title.equals(new Rect(72, 14, 100, 16)), "Classic title");
        require(classic.play.equals(new Rect(110, 45, 24, 24)), "Classic pause");
        require(classic.seek.equals(new Rect(34, 76, 176, 14)), "Classic seek");
        require(classic.equalizer.equals(new Rect(182, 10, 49, 59)), "Classic equalizer");
        require(compact.card.equals(new Rect(0, 0, 244, 66)), "Compact card");
        require(compact.art.equals(new Rect(8, 8, 50, 50)), "Compact cover");
        require(compact.title.equals(new Rect(66, 10, 91, 16)), "Compact title");
        require(compact.play.equals(new Rect(187, 12, 24, 24)), "Compact pause");
        require(compact.seek.equals(new Rect(90, 42, 122, 14)), "Compact seek");
        require(cover.card.equals(new Rect(0, 0, 156, 224)), "Cover card");
        require(cover.art.equals(new Rect(20, 12, 116, 116)), "Cover art");
        require(cover.title.equals(new Rect(8, 136, 140, 16)), "Cover title");
        require(cover.play.equals(new Rect(66, 190, 24, 24)), "Cover pause");
        require(cover.seek.equals(new Rect(34, 170, 88, 14)), "Cover seek");
        require(MediaLayout.clock(83.99).equals("1:23"), "short clock");
        require(MediaLayout.clock(3661).equals("1:01:01"), "hour clock");
        require(MediaLayout.clock(43_200).equals("12:00:00"), "multi-hour clock");
    }

    private static void check(MediaLayout l, int[] viewport, int scale) {
        require(l.width <= viewport[0] && l.height <= viewport[1], "viewport fit");
        double target = Math.min(scale / 100.0,
                Math.min(viewport[0] / (double) l.card.w(), viewport[1] / (double) l.card.h()));
        require(l.width == Math.round(l.card.w() * target) && l.height == Math.round(l.card.h() * target),
                "fixed dimensions");
        if (!l.compact) {
            close(l.play.centerX() * l.scaleX, l.width / 2.0);
            close(l.title.centerX() * l.scaleX, l.width / 2.0);
            close(l.artist.centerX() * l.scaleX, l.width / 2.0);
        }
        close(l.previous.centerX() + l.next.centerX(), 2 * l.play.centerX());
        for (Rect box : new Rect[]{l.art, l.title, l.artist, l.seek, l.elapsed, l.duration}) {
            require(box.x() >= 0 && box.x() + box.w() <= l.card.w()
                    && box.y() >= 0 && box.y() + box.h() <= l.card.h(), "outside card");
            for (Rect button : new Rect[]{l.previous, l.play, l.next})
                require(!overlap(box, button), "control overlaps label or art");
        }
        if (l.showCover) {
            require(!overlap(l.art, l.title) && !overlap(l.art, l.artist)
                    && !overlap(l.art, l.seek), "art overlaps player");
        }
        require(!overlap(l.elapsed, l.seek) && !overlap(l.duration, l.seek), "clocks overlap track");
        require(l.seek.w() > MediaLayout.THUMB, "track too narrow");
        require(hit(l, l.previous, true) == Hit.PREVIOUS, "previous");
        require(hit(l, l.play, true) == Hit.PLAY, "play");
        require(hit(l, l.next, true) == Hit.NEXT, "next");
        require((hit(l, l.art, true) == Hit.COVER) == l.showCover, "cover state");
        require(hit(l, l.seek, true) == Hit.SEEK && hit(l, l.seek, false) == Hit.CARD, "seek state");
        require(l.hit(l.width, 0, true, 6) == Hit.OUTSIDE
                && l.hit(0, l.height, true, 6) == Hit.OUTSIDE, "outer edge");
        for (double fraction : new double[]{0, .25, .5, .99, 1}) {
            double x = l.thumbX(fraction) * l.scaleX;
            close(l.seekFraction(x), fraction);
            require(l.hit(x, l.seek.centerY() * l.scaleY, true, 6) == Hit.SEEK, "thumb hit");
        }
    }

    private static Hit hit(MediaLayout l, Rect box, boolean progress) {
        return l.hit(box.centerX() * l.scaleX, box.centerY() * l.scaleY, progress, 6);
    }

    private static boolean overlap(Rect a, Rect b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w()
                && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private static void checkMotion() {
        MediaMotion slow = new MediaMotion(), fast = new MediaMotion();
        slow.update(0, "A", 0, true, 0, Hit.CARD);
        fast.update(0, "A", 0, true, 0, Hit.CARD);
        slow.update(200_000_000L, "A", 0, false, .6, Hit.NEXT);
        for (int i = 1; i <= 20; i++) fast.update(i * 10_000_000L, "A", 0, false, .6, Hit.NEXT);
        close(slow.progress, fast.progress);
        close(slow.playing, fast.playing);
        close(slow.nextHover, fast.nextHover);
        close(slow.scroll(23), 0);
        slow.update(2_500_000_000L, "A", 0, false, .6, Hit.CARD);
        close(slow.scroll(23), 23);
        close(slow.barHeight(5), 3);
        slow.update(2_600_000_000L, "B", 1, true, .1, Hit.CARD);
        close(slow.titleAlpha(), 0);
        close(slow.coverAlpha(), 0);
        close(slow.progress, .1);
        close(slow.scroll(23), 0);
        slow.update(2_900_000_000L, "B", 1, true, .2, Hit.CARD);
        close(slow.coverAlpha(), 1);
        slow.update(3_000_000_000L, "B", 2, true, .3, Hit.CARD);
        close(slow.coverAlpha(), 0);
        close(slow.titleAlpha(), 1);
    }

    private static void checkArt() {
        BufferedImage sample = new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB);
        var g = sample.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 200, 100);
        g.setColor(Color.CYAN);
        g.fillRect(50, 0, 100, 100);
        g.dispose();
        MediaArt art = MediaArt.from(sample);
        require(art.masked(0, 59).getRGB(0, 0) == Color.CYAN.getRGB(), "centre crop");
        for (int size : new int[]{50, 59, 116}) {
            BufferedImage image = art.masked(6, size);
            require(image.getRGB(0, 0) >>> 24 == 0, "corner alpha");
            require(image.getRGB(MediaArt.SIZE / 2, MediaArt.SIZE / 2) == Color.CYAN.getRGB(), "centre alpha");
        }
        int fallback = 0xFF00FF00;
        require(art.readableAccent(0xFF000000, fallback) == Color.CYAN.getRGB(), "album palette");
        require(art.readableAccent(Color.CYAN.getRGB(), fallback) == fallback, "contrast fallback");
        MediaArt grey = MediaArt.from(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB));
        require(grey.readableAccent(0xFF000000, fallback) == fallback, "neutral fallback");
        require(MediaArt.iconInk(0xFF000000) == 0xFFFFFFFF && MediaArt.iconInk(0xFFFFFFFF) != 0xFFFFFFFF,
                "button contrast");
    }

    private static void checkUploadRetry() {
        var retry = new MediaArt.UploadRetry();
        int mask = 6 * 512 + 59;
        long now = 100_000_000L;
        require(retry.shouldTry(mask, now), "first upload");
        retry.failed(mask, now);
        require(!retry.shouldTry(mask, now + 999_999_999L), "retry backoff");
        require(retry.shouldTry(mask + 1, now), "new mask can be tried immediately");
        require(retry.shouldTry(mask, now + 1_000_000_000L), "failed upload eventually retried");
        retry.succeeded(mask);
        require(!retry.shouldTry(mask, now + 2_000_000_000L), "no retry after success");
        retry.reset();
        require(retry.shouldTry(mask, now), "new image can upload same mask");
    }

    private static void close(double actual, double expected) {
        require(Math.abs(actual - expected) < .0001, actual + " vs " + expected);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
