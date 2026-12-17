package com.he.cheatclient.module.render;

import com.he.cheatclient.statistics.Statistics.Kind;

/** Client-thread policy only. The ledger, not the timer, owns the active fight and its result. */
final class FightTimer {
    static final int AUTO = 0, HYBRID = 1, MANUAL = 2;
    static final int RESULT_MS = 5_000, FADE_MS = 280;

    interface Recorder {
        boolean recording();
        boolean begin();
        void end();
        void timeout();
    }

    private final Recorder recorder;
    private int priorMode = -1;
    private long contactAt, finishedAt;
    private String finishedId;

    FightTimer(Recorder recorder) { this.recorder = recorder; }

    /** Called both at tick and before consuming an event: a late hit belongs to the *next* fight. */
    void advance(long now, int mode, int seconds) {
        if (priorMode == MANUAL && mode != MANUAL) contactAt = now;
        priorMode = mode;
        if (mode != MANUAL && recorder.recording() && now - contactAt >= seconds * 1000L)
            recorder.timeout();
    }

    boolean before(long now, int mode, int seconds, Kind kind) {
        advance(now, mode, seconds);
        if (kind != Kind.DEALT && kind != Kind.RECEIVED) return false;
        if (!recorder.recording() && (mode == MANUAL || !recorder.begin())) return false;
        contactAt = now;
        finishedId = null;
        return true;
    }

    boolean toggle(long now, int mode, int seconds) {
        if (mode == AUTO) return false;
        advance(now, mode, seconds);
        if (recorder.recording()) recorder.end();
        else if (recorder.begin()) {
            contactAt = now;
            finishedId = null;
        }
        return true;
    }

    boolean finish(long now, String id) {
        if (id.equals(finishedId)) return false;
        finishedId = id;
        finishedAt = now;
        return true;
    }

    void reset() {
        priorMode = -1;
        finishedId = null;
        contactAt = finishedAt = 0;
    }

    int summaryAlpha(long now) {
        if (finishedId == null) return 0;
        float t = Math.clamp((RESULT_MS - (now - finishedAt)) / (float) FADE_MS, 0f, 1f);
        return Math.round(255 * t * t * (3 - 2 * t));
    }

    float remaining(long now, int mode, int seconds) {
        if (finishedId != null) return Math.clamp(1f - (now - finishedAt) / (float) RESULT_MS, 0f, 1f);
        if (mode == MANUAL) return 0f;
        return Math.clamp(1f - (now - contactAt) / (seconds * 1000f), 0f, 1f);
    }
}
