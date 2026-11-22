package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.util.math.Vec3d;

public class Velocity extends Module {
    public static Velocity INSTANCE;

    private final NumberSetting horizontal = add(new NumberSetting("Horizontal", 0, 0, 100, 1));
    private final NumberSetting vertical = add(new NumberSetting("Vertical", 0, 0, 100, 1));
    private final NumberSetting chance = add(new NumberSetting("Chance", 100, 0, 100, 1));

    public Velocity() {
        super("Velocity", "Reduces received knockback", Category.COMBAT);
        INSTANCE = this;
    }

    public Vec3d apply(Vec3d velocity) {
        if (!isEnabled() || Math.random() * 100.0 > chance.get()) {
            return velocity;
        }
        return new Vec3d(
                velocity.x * horizontal.get() / 100.0,
                velocity.y * vertical.get() / 100.0,
                velocity.z * horizontal.get() / 100.0);
    }
}
