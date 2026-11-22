package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3x2fStack;

public class Tracers extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", 96, 16, 256, 4));
    private final NumberSetting radius = add(new NumberSetting("Radius", 60, 24, 160, 4));
    private final ColorSetting color = add(new ColorSetting("Color", 0xFFFF5555));

    public Tracers() {
        super("Tracers", "Arrows around the crosshair point at players", Category.RENDER);
    }

    public void renderHud(DrawContext context) {
        if (mc.player == null || mc.world == null || mc.gameRenderer == null) {
            return;
        }
        float delta = mc.getRenderTickCounter().getTickProgress(false);
        Vec3d cameraPos = mc.gameRenderer.getCamera().getCameraPos();
        float cameraYaw = mc.gameRenderer.getCamera().getYaw();
        float cameraPitch = mc.gameRenderer.getCamera().getPitch();
        int centerX = mc.getWindow().getScaledWidth() / 2;
        int centerY = mc.getWindow().getScaledHeight() / 2;
        double circle = Math.min(radius.get(),
                Math.min(mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight()) / 2.0 - 12.0);

        for (AbstractClientPlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player || mc.player.distanceTo(player) > range.get()) {
                continue;
            }
            Vec3d target = player.getLerpedPos(delta).add(0, player.getHeight() / 2.0, 0);
            Vec3d direction = target.subtract(cameraPos);
            if (direction.lengthSquared() < 0.25) {
                continue;
            }

            double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
            float targetYaw = (float) Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90.0f;
            float targetPitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
            double screenX = Math.sin(Math.toRadians(MathHelper.wrapDegrees(targetYaw - cameraYaw)));
            double screenY = Math.sin(Math.toRadians(MathHelper.clamp(targetPitch - cameraPitch, -89.0f, 89.0f)));
            double length = Math.hypot(screenX, screenY);
            if (length < 0.02) {
                continue;
            }

            float x = (float) (centerX + screenX / length * circle);
            float y = (float) (centerY + screenY / length * circle);
            Matrix3x2fStack matrices = context.getMatrices();
            matrices.pushMatrix();
            matrices.translate(x, y);
            matrices.rotate((float) Math.atan2(screenY, screenX));
            context.drawTextWithShadow(mc.textRenderer, Text.literal(">"), -1, -4, color.get());
            matrices.popMatrix();
        }
    }
}
