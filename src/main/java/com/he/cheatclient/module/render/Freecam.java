package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.util.math.Vec3d;

public class Freecam extends Module {
    public static Freecam INSTANCE;

    private final NumberSetting speed = add(new NumberSetting("Speed", 1.0, 0.1, 5.0, 0.1));

    private Vec3d offset = Vec3d.ZERO;
    private Vec3d velocity = Vec3d.ZERO;
    private long lastFrame;

    public Freecam() {
        super("Freecam", "Detached camera", Category.RENDER);
        INSTANCE = this;
    }

    public Vec3d getOffset() {
        return offset;
    }

    @Override
    public void onEnable() {
        lastFrame = System.nanoTime();
    }

    @Override
    public void onFrame() {
        if (mc.player == null) {
            return;
        }
        long now = System.nanoTime();
        double delta = Math.min((now - lastFrame) / 1_000_000_000.0, 0.1);
        lastFrame = now;

        Vec3d wish = Vec3d.ZERO;
        if (mc.currentScreen == null) {
            double forward = (mc.options.forwardKey.isPressed() ? 1 : 0) - (mc.options.backKey.isPressed() ? 1 : 0);
            double strafe = (mc.options.rightKey.isPressed() ? 1 : 0) - (mc.options.leftKey.isPressed() ? 1 : 0);
            double up = (mc.options.jumpKey.isPressed() ? 1 : 0) - (mc.options.sneakKey.isPressed() ? 1 : 0);

            double yaw = Math.toRadians(mc.player.getYaw());
            double pitch = Math.toRadians(mc.player.getPitch());
            Vec3d look = new Vec3d(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch),
                    Math.cos(yaw) * Math.cos(pitch));
            Vec3d right = new Vec3d(-Math.cos(yaw), 0, -Math.sin(yaw));

            wish = look.multiply(forward).add(right.multiply(strafe)).add(0, up, 0);
            if (wish.lengthSquared() > 1.0) {
                wish = wish.normalize();
            }
            wish = wish.multiply(speed.get() * 8.0);
        }

        velocity = velocity.lerp(wish, 1.0 - Math.exp(-delta * 10.0));
        offset = offset.add(velocity.multiply(delta));
    }

    @Override
    public void onDisable() {
        offset = Vec3d.ZERO;
        velocity = Vec3d.ZERO;
    }
}
