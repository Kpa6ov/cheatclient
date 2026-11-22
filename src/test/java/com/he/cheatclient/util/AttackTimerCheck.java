package com.he.cheatclient.util;

public final class AttackTimerCheck {
    public static void main(String[] args) {
        AttackTimer timer = new AttackTimer();
        Object first = new Object();
        Object second = new Object();
        assert !timer.ready(first, 1000, 200, false);
        assert !timer.ready(first, 1150, 200, false);
        assert timer.ready(first, 1200, 200, true) : "Reaction overlaps cooldown";
        timer.schedule(1200, 400);
        assert !timer.ready(null, 1250, 200, true);
        assert !timer.ready(first, 1300, 200, true);
        assert !timer.ready(first, 1500, 200, true);
        assert timer.ready(first, 1600, 200, true) : "Brief gaps do not restart reaction";
        assert !timer.ready(second, 1650, 200, true) : "New target needs reaction";
        assert timer.ready(second, 1850, 200, true);
        assert timer.ready(second, 2200, 200, true) : "Short aim gaps keep the engagement";
        assert timer.ready(second, 2900, 200, true) : "Gap under 1200 ms keeps the engagement";
        assert !timer.ready(second, 4200, 200, true) : "Long gap needs reaction";
        assert timer.ready(second, 4400, 200, true);
        timer.schedule(4400, 1000);
        timer.reset();
        assert timer.ready(first, 4450, 0, true) : "Reset clears old deadlines";
        assert !timer.ready(first, 4500, 0, false) : "Cooldown remains mandatory";
        assert TimerUtil.humanDelay(400, 0) == 400;
        for (int i = 0; i < 10000; i++) {
            long delay = TimerUtil.humanDelay(400, 0.45);
            assert delay >= 400 && delay <= 580 : "Jitter stays bounded";
        }
        System.out.println("Attack timing checks passed.");
    }
}
