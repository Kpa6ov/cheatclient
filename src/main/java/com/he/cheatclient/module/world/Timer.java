package com.he.cheatclient.module.world;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;

public class Timer extends Module {
    public static volatile float speed = 1.0f;

    private final NumberSetting multiplier = add(new NumberSetting("Speed", 1.5, 0.1, 5.0, 0.1));

    public Timer() {
        super("Timer", "Scales client render tick rate", Category.WORLD);
    }

    @Override
    public void onEnable() {
        speed = multiplier.get().floatValue();
    }

    @Override
    public void onTick() {
        speed = multiplier.get().floatValue();
    }

    @Override
    public void onDisable() {
        speed = 1.0f;
    }
}
