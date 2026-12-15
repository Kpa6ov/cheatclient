package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudAnchorCheck;

import static com.he.cheatclient.module.render.MediaLayout.Hit;
import static com.he.cheatclient.module.render.MediaLayout.Rect;

/** Controlled clocks and real GUI transforms. No native input, client, helper or audio. */
public final class MediaAdaptiveCheck {
    private static final long MS = 1_000_000L;
    private static final int[][] WINDOWS = {{632, 341}, {960, 540}, {980, 600}, {321, 241}};

    public static void main(String[] args) {
        require(HudAnchorCheck.class.desiredAssertionStatus(), "run with -ea for anchor checks");
        timing();
        interaction();
        availability();
        int frames = 0;
        for (String mode : new String[]{"Classic", "Compact", "Cover"}) {
            noCover(mode);
            marquee(mode, true);
            marquee(mode, false);
            for (int[] screen : WINDOWS) for (int scale : new int[]{50, 75, 100, 125, 150, 200}) {
                for (int flags = 0; flags < 4; flags++) {
                    try {
                        frames += geometry(mode, screen[0], screen[1], scale, (flags & 1) != 0, (flags & 2) != 0);
                    } catch (AssertionError failure) {
                        throw new AssertionError(mode + " " + screen[0] + "x" + screen[1]
                                + " @" + scale + "% flags=" + flags, failure);
                    }
                }
            }
        }
        System.out.println("MediaAdaptiveCheck: " + frames + " frames x 9 anchors, hits, timing, marquee, "
                + "interruption, hover, capture, preview and missing samples passed");
    }

    private static float paused(MediaMotion motion, long millis) {
        return motion.collapse(millis * MS, false, true, true, false, Hit.OUTSIDE, false);
    }

    private static void timing() {
        var m = new MediaMotion();
        near(paused(m, 0), 0);
        near(paused(m, 499), 0);
        near(paused(m, 500), 0);
        float start = paused(m, 550), half = paused(m, 600), end = paused(m, 650);
        require(start > 0 && start < .25f && end > .75f && end < 1, "ease in/out");
        near(half, .5);
        near(paused(m, 700), 1);

        // A sparse render loop must agree with the dense one at the same instant.
        var reversed = new MediaMotion();
        paused(reversed, 0);
        near(paused(reversed, 600), half);
        near(reversed.collapse(600 * MS, true, true, true, false, Hit.OUTSIDE, false), half);
        float expanding = reversed.collapse(640 * MS, true, true, true, false, Hit.OUTSIDE, false);
        require(expanding < half && expanding > 0, "resume starts immediately, no jump");
        near(paused(reversed, 640), expanding);
        near(paused(reversed, 1100), 0); // A second pause gets its own delay.

        var fast = new MediaMotion();
        for (int t = 0; t < 2_000; t += 100)
            near(fast.collapse(t * MS, t % 300 == 0, true, true, false, Hit.OUTSIDE, false), 0);
        near(fast.collapse(3000 * MS, false, false, true, false, Hit.OUTSIDE, false), 0);
        near(m.collapse(701 * MS, false, true, true, true, Hit.OUTSIDE, false), 0);

        var reduced = new MediaMotion();
        for (int t : new int[]{0, 499, 500, 700})
            near(reduced.collapse(t * MS, false, true, false, false, Hit.OUTSIDE, false), t < 500 ? 0 : 1);
        near(reduced.collapse(701 * MS, true, true, false, false, Hit.OUTSIDE, false), 0);

        var changed = new MediaMotion();
        changed.update(0, "A", 0, false, .6, Hit.OUTSIDE);
        paused(changed, 0);
        near(paused(changed, 700), 1);
        changed.update(710 * MS, "B", 1, false, .1, Hit.OUTSIDE);
        near(paused(changed, 710), 1); // New metadata must not flash the full card.
        near(changed.progress, .1);
        changed.update(720 * MS, "B", 2, false, .1, Hit.OUTSIDE);
        near(paused(changed, 720), 1); // Delayed artwork.
        near(changed.collapse(721 * MS, false, false, true, false, Hit.OUTSIDE, false), 1);
        near(changed.collapse(921 * MS, false, false, true, false, Hit.OUTSIDE, false), 0);
    }

    private static void interaction() {
        var m = new MediaMotion();
        paused(m, 0);
        near(paused(m, 700), 1);
        // Keep Play stationary under a pointer; moving to the title reveals paused seeking.
        near(m.collapse(710 * MS, false, true, true, false, Hit.PLAY, false), 1);
        near(m.collapse(1010 * MS, false, true, true, false, Hit.PLAY, false), 1);
        near(m.collapse(1020 * MS, false, true, true, false, Hit.CARD, false), 1);
        near(m.collapse(1220 * MS, false, true, true, false, Hit.CARD, false), 0);
        near(m.collapse(1240 * MS, false, true, true, false, Hit.SEEK, false), 0);
        near(paused(m, 1300), 0); // brief boundary crossing must not start another fold
        var input = new MediaContainerInput();
        require(!input.allowPress(0, true) && input.active(), "capture paused seek");
        require(!input.allowDrag(0), "drag leaked to inventory");
        near(m.collapse(3000 * MS, false, true, true, false, Hit.OUTSIDE, input.active()), 0);
        require(!input.allowRelease(0) && !input.active(), "capture after release");
        paused(m, 3010);
        near(paused(m, 4010), 1);
    }

    private static void availability() {
        var m = new MediaMotion();
        require(!m.keepTrack(0, false), "phantom track at startup");
        require(m.keepTrack(250, true) && m.keepTrack(500, false) && m.missing(), "single missing snapshot");
        require(m.keepTrack(750, true) && !m.missing() && m.keepTrack(1000, false), "second gap");
        require(m.keepTrack(1499, false) && !m.keepTrack(1500, false), "missing sample expiry");
        require(m.keepTrack(1750, true), "recovery after missing track");
        m.reset();
        require(!m.keepTrack(2000, false) && !m.missing(), "stale track after disable");
        for (boolean hide : new boolean[]{true, false}) {
            require(MediaLayout.visible(true, true, hide), "empty HUD preview");
            require(MediaLayout.visible(false, false, hide), "paused track hidden");
            require(MediaLayout.visible(false, true, hide) == !hide, "hidden empty input surface");
        }
    }

    private static void noCover(String mode) {
        var art = new MediaLayout(mode, 100, 980, 600, true, true, 225);
        var bare = new MediaLayout(mode, 100, 980, 600, false, true, 225);
        switch (mode) {
            case "Cover" -> {
                require(bare.card.h() < art.card.h() / 2 && bare.title.y() <= 16, "reserved art above title");
                near(bare.title.centerX(), art.title.centerX());
            }
            case "Classic" -> {
                require(bare.card.w() < art.card.w() && bare.title.x() < art.title.x(), "unused left column");
                near(bare.play.centerX(), bare.card.centerX());
            }
            case "Compact" -> require(bare.card.equals(art.card) && bare.title.x() == 8
                    && bare.title.w() == 149 && bare.play.equals(art.play), "compact reflow");
        }
    }

    // At three minutes a changing modulo period used to jump 160 px in one frame.
    // A wider crop may clamp to the new end but must not rewind the title.
    private static void marquee(String mode, boolean cover) {
        var m = new MediaMotion();
        m.update(0, "A", 0, true, 0, Hit.OUTSIDE);
        float previous = -1;
        for (int step = 0; step < 64; step++) {
            long now = (180_000 + 16 * step) * MS;
            boolean playing = step >= 46;
            float amount = m.collapse(now, playing, true, true, false, Hit.OUTSIDE, false);
            var l = new MediaLayout(mode, 100, 632, 341, cover, true, 3661, amount, false);
            m.update(now, "A", 0, playing, .6, Hit.OUTSIDE);
            float overflow = 300 - l.title.w();
            float current = m.scroll(overflow);
            require(current >= 0 && current <= overflow, "marquee crop outside title");
            if (previous >= 0) {
                float delta = Math.abs(current - Math.min(previous, overflow));
                require(delta <= .40f, mode + ": marquee jumped " + delta + "px in 16ms");
            }
            previous = current;
        }
        m.update(182_000 * MS, "B", 1, true, 0, Hit.OUTSIDE);
        near(m.scroll(200), 0);
    }

    private static int geometry(String mode, int w, int h, int scale, boolean cover, boolean time) {
        var full = new MediaLayout(mode, scale, w, h, cover, time, 45_000);
        var previous = full;
        for (int step = 0; step <= 20; step++) {
            var l = new MediaLayout(mode, scale, w, h, cover, time, 45_000, step / 20f, false);
            require(l.width <= previous.width && l.height <= previous.height, "card grew during collapse");
            require(l.details >= 0 && l.details <= previous.details, "detail opacity");
            require(l.effectivePercent == full.effectivePercent, "scale changed during collapse");
            require(!l.empty && l.play.w() == full.play.w() && l.play.h() == full.play.h(), "stretched Play");
            require(l.artSize == full.artSize, "artwork remasked during animation");
            bounds(l, w, h);
            inside(l, l.title);
            inside(l, l.play);
            require(!overlap(l.title, l.play) && hit(l, l.play) == Hit.PLAY, "title or input overlaps Play");
            if (l.details > 0) {
                inside(l, l.previous);
                inside(l, l.next);
                inside(l, l.seek);
                require(hit(l, l.previous) == Hit.PREVIOUS && hit(l, l.next) == Hit.NEXT, "skip controls");
                if (cover) {
                    inside(l, l.art);
                    require(hit(l, l.art) == Hit.COVER, "cover action");
                }
                for (double fraction : new double[]{0, .5, 1}) {
                    double x = l.thumbX(fraction) * l.scaleX, y = l.seek.centerY() * l.scaleY;
                    near(l.seekFraction(x), fraction);
                    require(l.hit(x, y, true, 6) == Hit.SEEK && l.hit(x, y, false, 6) == Hit.CARD, "seek");
                }
            }
            previous = l;
        }
        require(previous.card.h() <= 40 && previous.details == 0, "paused row not compact");
        double gutterX = previous.width - .5, gutterY = previous.play.centerY() * previous.scaleY;
        require(previous.hit(gutterX, gutterY, true, 6) == Hit.CARD
                && previous.expansionHit(gutterX, gutterY, true, 6) == Hit.PLAY,
                "Play approach must neither move the button nor enlarge its click area");
        require(previous.expansionHit(previous.title.centerX() * previous.scaleX,
                previous.title.centerY() * previous.scaleY, true, 6) == Hit.CARD, "title hover cannot expand");
        onlyRowHits(previous);
        var empty = new MediaLayout(mode, scale, w, h, cover, time, 0, 0, true);
        require(empty.empty && empty.card.h() <= 40 && empty.card.w() < previous.card.w(), "missing track badge");
        bounds(empty, w, h);
        onlyRowHits(empty);
        return 22;
    }

    private static void bounds(MediaLayout l, int w, int h) {
        require(l.width > 0 && l.width <= w && l.height > 0 && l.height <= h, "viewport");
        HudAnchorCheck.checkFrame(w, h, l.width, l.height);
        near(l.card.w() * l.scaleX, l.width);
        near(l.card.h() * l.scaleY, l.height);
        require(l.hit(-.1, 0, true, 6) == Hit.OUTSIDE && l.hit(0, -.1, true, 6) == Hit.OUTSIDE
                && l.hit(l.width, 0, true, 6) == Hit.OUTSIDE
                && l.hit(0, l.height, true, 6) == Hit.OUTSIDE, "input beyond animated bounds");
    }

    private static void onlyRowHits(MediaLayout l) {
        for (int y = 0; y < l.card.h(); y++) for (int x = 0; x < l.card.w(); x++) {
            Hit actual = l.hit((x + .5) * l.scaleX, (y + .5) * l.scaleY, true, 6);
            boolean play = !l.empty && Math.hypot(x + .5 - l.play.centerX(), y + .5 - l.play.centerY()) <= l.play.w() / 2f;
            require(actual == (play ? Hit.PLAY : Hit.CARD), "invisible action in badge/row");
        }
    }

    private static Hit hit(MediaLayout l, Rect r) {
        return l.hit(r.centerX() * l.scaleX, r.centerY() * l.scaleY, true, 6);
    }

    private static boolean overlap(Rect a, Rect b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w()
                && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private static void inside(MediaLayout l, Rect r) {
        require(r.w() > 0 && r.h() > 0 && r.x() >= 0 && r.y() >= 0
                && r.x() + r.w() <= l.card.w() && r.y() + r.h() <= l.card.h(), "outside card: " + r);
    }

    private static void near(double actual, double expected) {
        require(Math.abs(actual - expected) < .0001, actual + " vs " + expected);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
