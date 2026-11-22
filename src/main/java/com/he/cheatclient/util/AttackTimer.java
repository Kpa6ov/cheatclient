package com.he.cheatclient.util;

public final class AttackTimer {
    /** Aim drifting off for this long ends the current engagement and restarts the reaction. */
    private static final long ENGAGEMENT_GAP_MS = 1200L;

    private Object target;
    private long readyAt;
    private long lastSeen;
    private long nextAttack;

    public boolean ready(Object current, long now, long reaction, boolean cooldownReady) {
        if (current == null) {
            if (now - lastSeen > ENGAGEMENT_GAP_MS) target = null;
            return false;
        }
        if (current != target || now - lastSeen > ENGAGEMENT_GAP_MS) {
            target = current;
            readyAt = now + reaction;
        }
        lastSeen = now;
        return now >= readyAt && now >= nextAttack && cooldownReady;
    }

    public void schedule(long now, long delay) {
        nextAttack = now + delay;
    }

    public void reset() {
        target = null;
        readyAt = 0;
        lastSeen = 0;
        nextAttack = 0;
    }
}
