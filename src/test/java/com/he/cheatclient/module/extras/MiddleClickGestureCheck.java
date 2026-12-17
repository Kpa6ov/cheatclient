package com.he.cheatclient.module.extras;

import static com.he.cheatclient.module.extras.MiddleClickGesture.Result.*;

/** A synthetic monotonic clock keeps the exact deadline independent of OS timing. */
public final class MiddleClickGestureCheck {
    private static int checks;
    private static void expect(Object want, Object got) {
        checks++;
        if (want != got) throw new AssertionError("expected " + want + ", got " + got);
    }

    public static void main(String[] args) {
        Object a = new Object(), b = new Object();
        for (int w = 100; w <= 800; w += 25) {
            for (int dt : new int[]{0, 170, 299, 300, 301, w - 1, w, w + 1}) {
                for (boolean tickFirst : new boolean[]{true, false}) {
                    var g = new MiddleClickGesture<>();
                    expect(NONE, g.update(a, 1000, true, w));
                    if (tickFirst) expect(dt < w ? NONE : SINGLE, g.update(a, 1000 + dt, false, w));
                    expect(dt < w ? DOUBLE : tickFirst ? NONE : SINGLE, g.update(a, 1000 + dt, true, w));
                    expect(dt < w ? NONE : SINGLE, g.update(a, 1000 + dt + w, false, w));
                    expect(NONE, g.update(a, 1000 + dt + w + 1, false, w));
                }
            }

            var g = new MiddleClickGesture<>();
            expect(NONE, g.update(a, 0, true, w));
            expect(NONE, g.update(b, 5, true, w));
            expect(NONE, g.update(b, w + 4, false, w));
            expect(SINGLE, g.update(b, w + 5, false, w));
            expect(NONE, g.update(a, w + 7, false, w));
            expect(NONE, g.update(a, w + 10, true, w));
            expect(NONE, g.update(null, 2*w + 10, false, w)); // lost before expiration was processed
            expect(NONE, g.update(a, 3*w + 10, false, w));
            expect(NONE, g.update(a, 4*w, true, w));
            g.clear(); // disable, Panic, world/player replacement
            expect(NONE, g.update(a, 4*w + 1, true, w));
            expect(SINGLE, g.update(a, 5*w + 1, false, w));
        }
        System.out.println("MiddleClickGestureCheck PASS " + checks + " checks");
    }
}
