package com.he.cheatclient.module.movement;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.PlayerUtil;
import net.minecraft.util.math.Vec3d;

public class Spider extends Module {
    private final NumberSetting climbSpeed = add(new NumberSetting("ClimbSpeed", 0.18, 0.05, 0.4, 0.01));

    public Spider() {
        super("Spider", "Climbs walls", Category.MOVEMENT);
    }

    @Override
    public void onTick() {
        if (mc.player == null) {
            return;
        }
        if (!mc.player.horizontalCollision || !PlayerUtil.isMoving()) {
            return;
        }
        Vec3d velocity = mc.player.getVelocity();
        mc.player.setVelocity(velocity.x, climbSpeed.get(), velocity.z);
    }
}
