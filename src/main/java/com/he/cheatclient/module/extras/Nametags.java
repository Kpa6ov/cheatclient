package com.he.cheatclient.module.extras;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import com.he.cheatclient.util.Projection;
import com.he.cheatclient.util.RenderUtil;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.Locale;

/** Custom screen-space player labels with health and distance. */
public class Nametags extends Module {
    private static final int DISTANCE_COLOR = 0xFF9A9DA6;

    private final NumberSetting range = add(new NumberSetting("Range", 64, 8, 128, 4));
    private final BoolSetting health = add(new BoolSetting("Health", true));
    private final BoolSetting distance = add(new BoolSetting("Distance", true));
    private final BoolSetting hideVanilla = add(new BoolSetting("Hide Vanilla", true));
    private final ColorSetting color = add(new ColorSetting("Color", 0xFFF0A35A));
    private final ColorSetting friendColor = add(new ColorSetting("Friend Color", 0xFF5AD1C8));

    public Nametags() {
        super("Nametags", "Custom player labels with health and distance", Category.RENDER);
    }

    public boolean hideVanilla() {
        return hideVanilla.get();
    }

    public void renderHud(DrawContext context) {
        if (mc.player == null || mc.world == null) {
            return;
        }
        float delta = mc.getRenderTickCounter().getTickProgress(false);

        for (AbstractClientPlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player || !player.isAlive() || player.isInvisible()) {
                continue;
            }
            double playerDistance = mc.player.distanceTo(player);
            if (playerDistance > range.get()) {
                continue;
            }

            Vec3d position = player.getLerpedPos(delta)
                    .add(0.0, player.getHeight() + 0.6, 0.0);
            float[] point = Projection.project(position);
            if (point == null) {
                continue;
            }
            drawLabel(context, player, point[0], point[1], playerDistance);
        }
    }

    private void drawLabel(DrawContext context, AbstractClientPlayerEntity player,
                           float screenX, float screenY, double playerDistance) {
        String name = player.getName().getString();
        float hp = player.getHealth() + player.getAbsorptionAmount();
        float maxHp = Math.max(1.0f, player.getMaxHealth());
        String healthText = health.get() ? String.format(Locale.ROOT, "%.1f", hp) : "";
        String distanceText = distance.get() ? Math.round(playerDistance) + "m" : "";

        int nameWidth = UiFont.SMALL_BOLD.width(mc.textRenderer, name);
        int healthWidth = health.get() ? UiFont.SMALL.width(mc.textRenderer, healthText) : 0;
        int distanceWidth = distance.get() ? UiFont.SMALL.width(mc.textRenderer, distanceText) : 0;
        int rowWidth = nameWidth + (health.get() ? healthWidth + 4 : 0)
                + (distance.get() ? distanceWidth + 4 : 0);

        // One compact line: no health bar, the number carries the value.
        int width = Math.max(24, rowWidth + 8);
        int height = 13;

        int left = Math.round(screenX - width / 2.0f);
        int top = Math.round(screenY - height);
        int nameColor = Friends.contains(name) ? friendColor.get() : color.get();

        Theme.rounded(context, left, top, width, height, 3, 0xB00E0F12);
        context.fill(left + 1, top, left + width - 1, top + 1,
                Theme.alpha(nameColor, 0xB0));

        int cursor = left + (width - rowWidth) / 2;
        int textY = top + 2;
        UiFont.SMALL_BOLD.drawShadow(context, mc.textRenderer, name, cursor, textY, nameColor);
        cursor += nameWidth;
        if (health.get()) {
            cursor += 4;
            UiFont.SMALL.draw(context, mc.textRenderer, healthText, cursor, textY + 1,
                    RenderUtil.healthColor(hp / maxHp));
            cursor += healthWidth;
        }
        if (distance.get()) {
            cursor += 4;
            UiFont.SMALL.draw(context, mc.textRenderer, distanceText, cursor, textY + 1,
                    DISTANCE_COLOR);
        }
    }
}
