package com.he.cheatclient.module.render;

import static com.he.cheatclient.module.render.MediaLayout.Hit;

/** All animation clocks are monotonic, including the two pauses in the title marquee. */
final class MediaMotion {
    private static final long DELAY = 500_000_000L, TRANSITION = 200_000_000L, GRACE = 180_000_000L;
    private boolean paused, folding, knownTrack, missing;
    private long foldAt, legStart, missingSince;
    private float legFrom, amount;

    // "none" is published as the helper changes sessions. Keep the last visual
    // snapshot through one missed 250 ms poll, but never send it a command.
    boolean keepTrack(long nowMillis, boolean present) {
        if (present) {
            knownTrack = true;
            missing = false;
        } else if (knownTrack) {
            if (!missing) missingSince = nowMillis;
            missing = true;
            if (nowMillis - missingSince >= 500) knownTrack = false;
        }
        return knownTrack;
    }

    boolean missing() { return missing; }

    void reset() {
        paused = folding = knownTrack = missing = false;
        amount = legFrom = 0;
        track = null;
    }

    /** Sample the old leg before reversing. Deadlines, not render counts, drive
     * both the pause debounce and the brief pointer-exit hysteresis. */
    float collapse(long now, boolean playing, boolean autoCollapse, boolean smooth,
                   boolean preview, Hit hover, boolean captured) {
        if (preview) {
            paused = folding = false;
            return amount = legFrom = 0;
        }
        boolean idle = autoCollapse && !playing;
        if (idle && !paused) foldAt = now + DELAY;
        paused = idle;
        // Don't move the small Play target away from an approaching click.
        if (idle && amount == 1 && hover == Hit.PLAY && !captured) {
            foldAt = now;
            folding = true;
            return legFrom = 1f;
        }
        if (idle && (captured || hover != Hit.OUTSIDE))
            foldAt = Math.max(foldAt, now + GRACE);
        boolean fold = idle && now >= foldAt;
        if (fold != folding) {
            // A low frame rate can put the first frame well past the deadline.
            long start = fold ? foldAt : now;
            legFrom = sample(start);
            legStart = start;
            folding = fold;
        }
        if (!smooth) legFrom = folding ? 1f : 0f;
        return amount = sample(now);
    }

    private float sample(long now) {
        float t = Math.clamp((now - legStart) / (float) TRANSITION, 0f, 1f);
        return legFrom + ((folding ? 1f : 0f) - legFrom) * t * t * (3 - 2 * t);
    }

    private long last, trackStart, artworkStart, scrollLast;
    private double scrollPhase, scrollTravel;
    private String track;
    private int artworkVersion;
    float playing, previousHover, playHover, nextHover, progress;

    void update(long now, String key, int version, boolean active, double fraction, Hit hover) {
        double seconds = Math.max(0, now - last) * 1e-9;
        float target = active ? 1f : 0f;
        boolean changed = !key.equals(track);
        if (changed) {
            track = key;
            trackStart = scrollLast = now;
            scrollPhase = scrollTravel = 0;
            progress = (float) fraction;
            playing = target;
        }
        if (changed || artworkVersion != version) {
            artworkVersion = version;
            artworkStart = now;
        }
        float blend = (float) (1 - Math.exp(-seconds / .075));
        float highlight = (float) (1 - Math.exp(-seconds / .055));
        playing += (target - playing) * blend;
        progress += ((float) fraction - progress) * blend;
        previousHover += ((hover == Hit.PREVIOUS ? 1f : 0f) - previousHover) * highlight;
        playHover += ((hover == Hit.PLAY || hover == Hit.COVER ? 1f : 0f) - playHover) * highlight;
        nextHover += ((hover == Hit.NEXT ? 1f : 0f) - nextHover) * highlight;
        last = now;
    }

    private float fade(long start) {
        float t = Math.clamp((last - start) / 240_000_000f, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    float titleAlpha() { return fade(trackStart); }
    float coverAlpha() { return fade(artworkStart); }

    float barHeight(int i) {
        double wave = Math.sin(i * 37 + (last - trackStart) * 2e-9);
        return 3f + playing * (1f + (float) (wave * wave) * (27 - 3 * Math.abs(i - 5)));
    }

    float scroll(float overflow) {
        // Changing the viewport must not re-interpret minutes of playback modulo
        // a new cycle. Remap just the current leg, preserving direction and offset.
        final double pause = 1.1, speed = 23.0;
        double elapsed = Math.max(0, last - scrollLast) * 1e-9;
        scrollLast = last;
        if (overflow <= 0) {
            scrollPhase = scrollTravel = 0;
            return 0;
        }
        double travel = overflow / speed, cycle = 2 * (pause + travel);
        if (scrollTravel != travel && scrollTravel > 0) {
            double oldEnd = pause + scrollTravel;
            if (scrollPhase <= oldEnd) {
                scrollPhase = Math.min(scrollPhase, pause + travel);
            } else if (scrollPhase <= oldEnd + pause) {
                scrollPhase = travel > scrollTravel ? oldEnd : scrollPhase + travel - scrollTravel;
            } else {
                double remaining = 2 * oldEnd - scrollPhase;
                scrollPhase = cycle - Math.min(travel, remaining);
            }
        }
        scrollTravel = travel;
        scrollPhase = (scrollPhase + elapsed) % cycle;
        if (scrollPhase <= pause) return 0;
        if (scrollPhase < pause + travel) return (float) ((scrollPhase - pause) * speed);
        if (scrollPhase < 2 * pause + travel) return overflow;
        return (float) ((cycle - scrollPhase) * speed);
    }
}
