package com.he.cheatclient.module.misc;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.util.math.Vec3d;

public class AntiAFK extends Module {
    private final NumberSetting interval = add(new NumberSetting("Interval", 30, 10, 120, 5));

    private final TimerUtil timer = new TimerUtil();

    public AntiAFK() {
        super("AntiAFK", "Small periodic movements to avoid idle kicks", Category.MISC);
    }

    @Override
    public void onTick() {
        if (mc.player == null) {
            return;
        }
        if (!timer.hasElapsed(TimerUtil.jitter(interval.get() * 1000.0, 0.35))) {
            return;
        }

        mc.player.setYaw(mc.player.getYaw() + (float) (Math.random() * 60.0 - 30.0));
        if (Math.random() < 0.5) {
            Vec3d velocity = mc.player.getVelocity();
            mc.player.setVelocity(velocity.x, 0.42, velocity.z);
        }
    }
}
