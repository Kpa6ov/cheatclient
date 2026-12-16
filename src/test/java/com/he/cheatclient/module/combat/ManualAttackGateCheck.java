package com.he.cheatclient.module.combat;

import static com.he.cheatclient.module.combat.ManualAttackGate.Result.*;

public final class ManualAttackGateCheck {
    public static void main(String[] args) {
        for (int mask = 0; mask < 16; mask++) {
            boolean noMiss = (mask & 1) != 0, noMissSwing = (mask & 2) != 0;
            boolean charge = (mask & 4) != 0, chargeSwing = (mask & 8) != 0;
            var expected = switch (mask & 5) {
                case 0 -> PASS;
                case 1 -> noMissSwing ? BLOCK_WITH_SWING : BLOCK;
                case 4 -> chargeSwing ? BLOCK_WITH_SWING : BLOCK;
                case 5 -> noMissSwing || chargeSwing ? BLOCK_WITH_SWING : BLOCK;
                default -> throw new AssertionError();
            };
            var actual = ManualAttackGate.decide(noMiss, noMissSwing, charge, chargeSwing);
            if (expected != actual) throw new AssertionError(mask + ": " + actual);
        }
        System.out.println("ManualAttackGateCheck PASS: 16 veto/swing combinations, one result per click");
    }
}
