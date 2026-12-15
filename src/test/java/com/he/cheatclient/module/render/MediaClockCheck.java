package com.he.cheatclient.module.render;

import com.he.cheatclient.module.render.MediaBridgeProtocol.Sample;
import com.he.cheatclient.module.render.MediaPlayer.PlaybackClock;

/** Directly exercise the clock used by the widget. No Minecraft instance, helper or system media. */
public final class MediaClockCheck {
    public static void main(String[] args) {
        for (long ack : new long[]{1, 0, -1}) clockAudit(ack);
        missingPublication();
        delayedAndExternal();
        successiveSeeks();
        replacedSource();
        resumeAndPlay();
        System.out.println("MediaClockCheck: all scenarios passed");
    }

    private static Sample paused(double position, long ack) {
        return new Sample("track", "artist", "paused", position, 200, 1, "", ack, 1);
    }

    private static Sample playing(double position, long ack) {
        return new Sample("track", "artist", "playing", position, 200, 1, "", ack, 1);
    }

    private static PlaybackClock startSeek() {
        var clock = new PlaybackClock();
        clock.update(paused(30, 0), true, 0);
        clock.seek(1, 120, 0);
        check(clock, 0, 120, 1, "immediate seek feedback");
        return clock;
    }

    private static void clockAudit(long ack) {
        var clock = startSeek();
        for (int t = 250; t <= 10_000; t += 250) {
            clock.update(paused(30, ack), false, t);
            clock.stepResync(t);
            if (ack == -1) check(clock, t, 30, 0, "explicit refusal");
            if (ack == 1 && t == 250) check(clock, t, 120, 1, "acceptance is not a timeline change");
            if (ack == 1 && t >= 2_000) check(clock, t, 30, 0, "a repeated ACK cannot extend the grace window");
            if (ack == 0 && t >= MediaBridgeProtocol.COMMAND_TIMEOUT_MS) check(clock, t, 30, 0, "timeout");
        }
        check(clock, 10_000, 30, 0, "ClockAudit final");
        System.out.println("ClockAudit ack=" + ack + " 40x250ms source=30 target=120 shown="
                + clock.displayedPosition(10_000) + " pending=" + clock.pendingSeek);
    }

    private static void missingPublication() {
        var clock = startSeek();
        clock.stepResync(MediaBridgeProtocol.COMMAND_TIMEOUT_MS - 1);
        check(clock, 4_999, 120, 1, "allow the full wait when no snapshot arrives");
        clock.stepResync(MediaBridgeProtocol.COMMAND_TIMEOUT_MS);
        check(clock, 5_000, 30, 0, "missing or unreadable bridge file");
        clock.seek(2, 80, 5_000);
        clock.update(paused(65, 2), false, 5_250);
        clock.stepResync(10_000);
        check(clock, 10_000, 65, 0, "use last observed clamped position if publications stop");
    }

    private static void delayedAndExternal() {
        var clock = startSeek();
        clock.update(paused(30, 1), false, 250);
        clock.update(paused(30, 1), false, 750);
        check(clock, 750, 120, 1, "retain optimism through transient stale reports");
        clock.update(paused(120, 1), false, 1_000);
        check(clock, 1_000, 120, 0, "delayed success");
        clock.update(paused(36, 1), false, 1_250);
        check(clock, 1_250, 36, 0, "external seek on pause");
        clock.seek(2, 77.8, 1_500);
        clock.update(paused(78, 2), false, 1_750);
        check(clock, 1_750, 78, 0, "wire target is rounded to whole seconds");
        clock.seek(3, 100, 2_000);
        clock.update(paused(89, 3), false, 2_250);
        clock.update(paused(89, 3), false, 4_000);
        check(clock, 4_000, 89, 0, "source may clamp a seek");
        clock.seek(4, 90, 5_000);
        clock.update(paused(89, 4), false, 9_750);
        clock.update(paused(89, 4), false, 10_000);
        check(clock, 10_000, 89, 0, "late ACK cannot extend overall command timeout");
    }

    private static void successiveSeeks() {
        var clock = startSeek();
        clock.update(paused(30, 1), false, 250);
        clock.seek(2, 60, 500);
        clock.update(paused(120, 1), false, 750);
        check(clock, 750, 60, 2, "stale ACK and old target");
        clock.update(paused(120, -1), false, 1_000);
        check(clock, 1_000, 60, 2, "old rejection");
        clock.update(paused(120, 2), false, 1_250);
        clock.update(paused(120, 2), false, 1_750);
        check(clock, 1_750, 60, 2, "second command has its own settle window");
        clock.update(paused(60, 2), false, 2_000);
        check(clock, 2_000, 60, 0, "latest seek wins");
    }

    private static void replacedSource() {
        for (Sample next : new Sample[]{
                new Sample("track", "artist", "paused", 7, 200, 2, "", 0, 1),
                new Sample("track", "artist", "paused", 7, 200, 1, "", 0, 2),
                new Sample("track", "artist", "paused", 7, 180, 1, "", 0, 1)}) {
            var clock = startSeek();
            clock.update(next, !next.sameTrack(paused(30, 0)), 250);
            check(clock, 250, 7, 0, "track/source/duration change must cancel the old seek");
        }
        var clock = startSeek();
        clock.reset();
        check(clock, 500, 0, 0, "helper reset");
    }

    private static void resumeAndPlay() {
        var clock = startSeek();
        clock.update(paused(30, 1), false, 250);
        clock.update(playing(30, 1), false, 500);
        clock.update(playing(120.25, 1), false, 750);
        check(clock, 750, 120.25, 0, "resume during delayed seek");
        clock.update(playing(120.25, 1), false, 1_750);
        check(clock, 1_750, 121.25, 0, "playing frozen timeline");
        clock.update(paused(120.25, 1), false, 2_000);
        check(clock, 8_000, 121.5, 0, "pause freezes at displayed position");
        clock.update(playing(120.25, 1), false, 8_000);
        check(clock, 8_500, 122, 0, "resume excludes paused time");
        clock.update(playing(160, 1), false, 8_500);
        clock.stepResync(8_500);
        check(clock, 8_500, 123, 0, "ordinary playing corrections still glide");
    }

    private static void check(PlaybackClock clock, long now, double position, long pending, String reason) {
        double shown = clock.displayedPosition(now);
        if (!Double.isFinite(shown) || Math.abs(shown - position) > 0.0001 || clock.pendingSeek != pending) {
            throw new AssertionError(reason + ": shown=" + shown + ", pending=" + clock.pendingSeek);
        }
    }
}
