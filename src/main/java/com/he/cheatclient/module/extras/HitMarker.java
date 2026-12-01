package com.he.cheatclient.module.extras;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import org.joml.Matrix3x2fStack;

/** Short crosshair flash on every hit; red when the hit killed the target. */
public class HitMarker extends Module {
    private static HitMarker INSTANCE;

    private final NumberSetting duration = add(new NumberSetting("Duration", 180, 60, 1000, 10));
    private final ColorSetting color = add(new ColorSetting("Color", 0xFFFFFFFF));

    private static long hitUntil;
    private static boolean kill;

    public HitMarker() {
        super("HitMarker", "Crosshair flash on hit, red on kill", Category.RENDER);
        INSTANCE = this;
    }

    /** Called from the attack mixin after the hit was applied locally. */
    public static void onAttack(Entity target) {
        if (INSTANCE == null || !INSTANCE.isEnabled()) {
            return;
        }
        hitUntil = System.currentTimeMillis() + INSTANCE.duration.get().longValue();
        kill = target instanceof LivingEntity living && living.getHealth() <= 0.0f;
    }

    public void renderHud(DrawContext context) {
        long remaining = hitUntil - System.currentTimeMillis();
        if (remaining <= 0L) {
            return;
        }

        float fade = Math.min(1.0f, remaining / 90.0f);
        int argb = kill ? 0xFFFF4D4D : color.get();
        int drawColor = Theme.alpha(argb, Math.round(255.0f * fade));
        int centerX = mc.getWindow().getScaledWidth() / 2;
        int centerY = mc.getWindow().getScaledHeight() / 2;

        Matrix3x2fStack matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(centerX, centerY);

        matrices.pushMatrix();
        matrices.rotate((float) Math.toRadians(45.0));
        context.fill(-7, 0, -3, 1, drawColor);
        context.fill(3, 0, 7, 1, drawColor);
        matrices.popMatrix();

        matrices.pushMatrix();
        matrices.rotate((float) Math.toRadians(-45.0));
        context.fill(-7, 0, -3, 1, drawColor);
        context.fill(3, 0, 7, 1, drawColor);
        matrices.popMatrix();

        matrices.popMatrix();
    }
}
