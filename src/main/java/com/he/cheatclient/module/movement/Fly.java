package com.he.cheatclient.module.movement;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.util.math.Vec3d;

public class Fly extends Module {
    private final NumberSetting speed = add(new NumberSetting("Speed", 1.0, 0.1, 5.0, 0.1));
    private final NumberSetting vertical = add(new NumberSetting("Vertical", 0.8, 0.1, 3.0, 0.1));
    private final ModeSetting mode = add(new ModeSetting("Mode", "Glide", "Glide", "Vanilla"));

    public Fly() {
        super("Fly", "Creative-style flight", Category.MOVEMENT);
    }

    @Override
    public void onTick() {
        if (mc.player == null) {
            return;
        }

        if (mode.is("Vanilla")) {
            mc.player.getAbilities().flying = true;
            mc.player.getAbilities().setFlySpeed(speed.get().floatValue() / 10.0f);
            return;
        }

        mc.player.setVelocity(inputVelocity());
        mc.player.fallDistance = 0;
    }

    @Override
    public void onDisable() {
        if (mc.player != null && mode.is("Vanilla")) {
            mc.player.getAbilities().flying = false;
        }
    }

    private Vec3d inputVelocity() {
        double forward = (mc.options.forwardKey.isPressed() ? 1 : 0) - (mc.options.backKey.isPressed() ? 1 : 0);
        double strafe = (mc.options.leftKey.isPressed() ? 1 : 0) - (mc.options.rightKey.isPressed() ? 1 : 0);
        double up = (mc.options.jumpKey.isPressed() ? 1 : 0) - (mc.options.sneakKey.isPressed() ? 1 : 0);

        float yaw = (float) Math.toRadians(mc.player.getYaw());
        double dx = -Math.sin(yaw) * forward + Math.cos(yaw) * strafe;
        double dz = Math.cos(yaw) * forward + Math.sin(yaw) * strafe;

        double length = Math.sqrt(dx * dx + dz * dz);
        if (length > 1.0) {
            dx /= length;
            dz /= length;
        }
        return new Vec3d(dx * speed.get(), up * vertical.get(), dz * speed.get());
    }
}
