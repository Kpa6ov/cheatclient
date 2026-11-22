package com.he.cheatclient.module.movement;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;

public class NoFall extends Module {
    public static NoFall INSTANCE;
    public static volatile boolean spoofing;

    private final NumberSetting minFall = add(new NumberSetting("MinFall", 2.0, 0.5, 10.0, 0.5));

    public NoFall() {
        super("NoFall", "Spoofs onGround while falling", Category.MOVEMENT);
        INSTANCE = this;
    }

    @Override
    public void onTick() {
        spoofing = mc.player != null
                && mc.player.fallDistance > minFall.get().floatValue()
                && !mc.player.isOnGround();
    }

    @Override
    public void onDisable() {
        spoofing = false;
    }
}
