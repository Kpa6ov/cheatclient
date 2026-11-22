package com.he.cheatclient.module.movement;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.PlayerUtil;

public class Sprint extends Module {
    private final BoolSetting allDirections = add(new BoolSetting("AllDirections", false));
    private final NumberSetting foodThreshold = add(new NumberSetting("FoodThreshold", 6, 0, 20, 1));

    public Sprint() {
        super("Sprint", "Keeps you sprinting", Category.MOVEMENT);
    }

    @Override
    public void onTick() {
        if (mc.player == null) {
            return;
        }
        boolean moving = allDirections.get() ? PlayerUtil.isMoving() : mc.options.forwardKey.isPressed();
        if (moving && mc.player.getHungerManager().getFoodLevel() > foodThreshold.get()) {
            mc.player.setSprinting(true);
        }
    }
}
