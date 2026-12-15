package com.he.cheatclient.module.render;

import java.util.Locale;

/**
 * Adaptive design-space geometry from reference/MediaPlayer.html. The single transform
 * between design and GUI space uses the actual rounded card size on both axes, so an
 * odd width never moves the play icon half a pixel away from the editor's centre.
 */
final class MediaLayout {
    enum Hit { OUTSIDE, CARD, COVER, PREVIOUS, PLAY, NEXT, SEEK }

    record Rect(int x, int y, int w, int h) {
        float centerX() { return x + w / 2f; }
        float centerY() { return y + h / 2f; }

        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        boolean roundedContains(double px, double py, int radius) {
            if (!contains(px, py)) return false;
            double r = Math.clamp(radius, 0, Math.min(w, h) / 2);
            double dx = Math.max(0, Math.abs(px - centerX()) - w / 2.0 + r);
            double dy = Math.max(0, Math.abs(py - centerY()) - h / 2.0 + r);
            return dx * dx + dy * dy <= r * r;
        }

        private static Rect button(int cx, int cy, int side) {
            return new Rect(cx - side / 2, cy - side / 2, side, side);
        }
    }

    private record Design(int w, int h, Rect art, Rect label, int playX, int playY, int barY) {}
    private static final Design CLASSIC = new Design(244, 100, new Rect(10, 10, 59, 59),
            new Rect(72, 14, 100, 16), 122, 57, 83);
    private static final Design COMPACT = new Design(244, 66, new Rect(8, 8, 50, 50),
            new Rect(66, 10, 91, 16), 199, 24, 49);
    private static final Design COVER = new Design(156, 224, new Rect(20, 12, 116, 116),
            new Rect(8, 136, 140, 16), 78, 202, 177);

    private static final Rect NONE = new Rect(0, 0, 0, 0);
    private static final Design CLASSIC_TEXT = new Design(204, 100, NONE,
            new Rect(10, 14, 184, 16), 102, 57, 83);
    private static final Design COVER_TEXT = new Design(156, 100, NONE,
            new Rect(8, 12, 140, 16), 78, 78, 53);
    private static final Design COMPACT_TEXT = new Design(244, 66, NONE,
            new Rect(8, 10, 149, 16), 199, 24, 49);
    private static final int ROW_WIDTH = 156, ROW_HEIGHT = 36;
    private static final float FADE_END = .16f;

    static final float THUMB = 5f;
    private final String mode;
    private final int requested, viewportW, viewportH, clockSpace;
    private final boolean withCover;
    final int width, height, effectivePercent, artSize;
    final float scaleX, scaleY, collapsed, details;
    final boolean compact, showCover, empty;
    final Rect card, art, title, artist, previous, play, next, seek, elapsed, duration, equalizer;

    static boolean visible(boolean preview, boolean noTrack, boolean hideWithoutMusic) {
        return preview || !noTrack || !hideWithoutMusic;
    }

    MediaLayout(String mode, int percent, int viewportW, int viewportH,
                boolean showCover, boolean showTime, double length) {
        this(mode, percent, viewportW, viewportH, showCover, showTime, length, 0f, false);
    }

    MediaLayout(String mode, int percent, int viewportW, int viewportH,
                boolean showCover, boolean showTime, double length, float collapsed, boolean empty) {
        this.mode = mode;
        this.requested = percent;
        this.viewportW = viewportW;
        this.viewportH = viewportH;
        this.withCover = showCover;
        this.clockSpace = clockSpace(showTime, length);
        this.empty = empty;
        this.collapsed = Math.clamp(collapsed, 0f, 1f);
        Design base = switch (mode) {
            case "Compact" -> COMPACT;
            case "Cover" -> COVER;
            default -> CLASSIC;
        };
        compact = base == COMPACT;
        artSize = base.art.w;
        Design d = showCover ? base : compact ? COMPACT_TEXT : base == COVER ? COVER_TEXT : CLASSIC_TEXT;

        // Fade secondary controls in place first; never shrink a glyph or mask
        // into a moving slot. Then slide Play to the right before lifting it to
        // the title baseline. This keeps both live targets disjoint throughout.
        details = empty ? 0f : Math.max(0f, 1f - this.collapsed / FADE_END);
        float t = Math.max(0f, (this.collapsed - FADE_END) / (1 - FADE_END));
        float across = Math.min(1f, t * 2.5f);
        across *= across * (3 - 2 * across);
        int w = empty ? 104 : lerp(d.w, ROW_WIDTH, t);
        int h = empty ? ROW_HEIGHT : lerp(d.h, ROW_HEIGHT, t);
        card = new Rect(0, 0, w, h);
        // Fit the full design once. Re-fitting to a shrinking card would inflate
        // the font, artwork and icons on small viewports and move the click target.
        double fit = Math.min(Math.max(1, viewportW) / (double) d.w,
                Math.max(1, viewportH) / (double) d.h);
        double scale = Math.min(Math.clamp(percent, 50, 200) / 100.0, fit);
        effectivePercent = (int) Math.round(scale * 100);
        width = Math.max(1, (int) Math.round(w * scale));
        height = Math.max(1, (int) Math.round(h * scale));
        scaleX = width / (float) w;
        scaleY = height / (float) h;

        this.showCover = showCover && details > 0;
        art = this.showCover ? d.art : NONE;
        int labelX = lerp(d.label.x, 10, across);
        int end = lerp(d.label.x + d.label.w, w - 36, across);
        title = empty ? new Rect(34, 10, 62, 16)
                : new Rect(labelX, lerp(d.label.y, 10, t), end - labelX, 16);
        play = empty ? NONE : Rect.button(lerp(d.playX, w - 18, across), lerp(d.playY, 18, t), 24);
        if (details <= 0) {
            artist = previous = next = elapsed = duration = seek = NONE;
            equalizer = null;
            return;
        }
        artist = new Rect(title.x, title.y + 15, title.w, 13);
        int spacing = compact ? 25 : 33;
        previous = Rect.button(d.playX - spacing, d.playY, 20);
        next = Rect.button(d.playX + spacing, d.playY, 20);
        equalizer = d == CLASSIC ? new Rect(182, 10, 49, 59)
                : d == CLASSIC_TEXT ? new Rect(8, 45, 43, 24) : null;

        int left = compact ? (showCover ? 66 : 8) : 10;
        int right = d.w - (compact ? 8 : 10);
        elapsed = new Rect(left, d.barY - 6, clockSpace, 12);
        duration = new Rect(right - clockSpace, d.barY - 6, clockSpace, 12);
        seek = new Rect(left + clockSpace, d.barY - 7, right - left - 2 * clockSpace, 14);
    }

    private static int lerp(int from, int to, float t) {
        return Math.round(from + (to - from) * t);
    }

    boolean matches(String mode, int percent, int viewportW, int viewportH,
                    boolean showCover, boolean showTime, double length, float collapsed, boolean empty) {
        return this.mode.equals(mode) && requested == percent && this.viewportW == viewportW
                && this.viewportH == viewportH && withCover == showCover
                && this.collapsed == collapsed && this.empty == empty
                && clockSpace == clockSpace(showTime, length);
    }

    // Reserve by track duration, never by the ticking elapsed string. Longer clocks
    // borrow room from the track, not from either edge or the controls.
    private static int clockSpace(boolean visible, double length) {
        if (!visible) return 0;
        if (length >= 36_000) return 44;
        if (length >= 3_600) return 39;
        return length >= 600 ? 27 : 24;
    }

    /** Arguments are GUI-space distances from the top left of the card. */
    Hit hit(double dx, double dy, boolean progress, int radius) {
        if (!(dx >= 0 && dy >= 0 && dx < width && dy < height)) return Hit.OUTSIDE;
        double x = dx * card.w / width, y = dy * card.h / height;
        if (empty) return Hit.CARD;
        if (previous.contains(x, y)) return Hit.PREVIOUS;
        if (play.roundedContains(x, y, play.w / 2)) return Hit.PLAY;
        if (next.contains(x, y)) return Hit.NEXT;
        if (showCover && art.roundedContains(x, y, radius)) return Hit.COVER;
        if (progress && seek.contains(x, y)) return Hit.SEEK;
        return Hit.CARD;
    }

    /** Allow approaching the small Play circle over its surrounding padding
     * without expanding it out from under the pointer. Padding is not clickable. */
    Hit expansionHit(double dx, double dy, boolean progress, int radius) {
        Hit result = hit(dx, dy, progress, radius);
        if (!empty && collapsed == 1 && result == Hit.CARD && dx * card.w / width >= title.x + title.w)
            return Hit.PLAY;
        return result;
    }

    float thumbX(double fraction) {
        return seek.x + THUMB / 2 + (seek.w - THUMB) * (float) Math.clamp(fraction, 0, 1);
    }

    double seekFraction(double dx) {
        double local = dx * card.w / width;
        return Math.clamp((local - seek.x - THUMB / 2) / (seek.w - THUMB), 0, 1);
    }

    static String clock(double seconds) {
        long t = Math.max(0L, (long) seconds);
        return t < 3600 ? String.format(Locale.ROOT, "%d:%02d", t / 60, t % 60)
                : String.format(Locale.ROOT, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60);
    }
}
