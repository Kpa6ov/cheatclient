package com.he.cheatclient.module.combat;

/** Delay the confirmed component independently of elapsed time and action availability. */
public final class PerfectDelayCheck {
    public static void main(String[] args) {
        int scenarios = 0;
        for (int confirm = 0; confirm < 120; confirm++) {
            for (int ready : new int[]{0, 5, 65, 140}) {
                for (int cancel : new int[]{-1, 0, 1, 10, 70, 141}) {
                    var cycle = new PerfectDelay.Cycle();
                    if (cycle.consume(true, true)) throw new AssertionError("unowned charged item");
                    cycle.arm();
                    int shots = 0;
                    for (int i = 0; i < 160; i++) {
                        if (i == cancel) cycle.cancel();
                        boolean shot = cycle.consume(i >= confirm, i >= ready);
                        boolean expected = i == Math.max(confirm, ready) && (cancel < 0 || cancel > i);
                        if (shot != expected) throw new AssertionError(confirm + "/" + ready + "/" + cancel + " @ " + i);
                        if (shot) { shots++; cycle.arm(); } // duplicate fresh packet in same hold
                    }
                    if (shots > 1) throw new AssertionError("duplicate");
                    cycle.cancel(); cycle.arm();
                    if (!cycle.consume(true, true)) throw new AssertionError("next use");
                    scenarios++;
                }
            }
        }
        System.out.println("PerfectDelayCheck PASS scenarios=" + scenarios + " decisionTicks=" + scenarios * 160);
    }
}
