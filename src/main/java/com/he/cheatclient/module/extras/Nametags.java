package com.he.cheatclient.module.extras;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import com.he.cheatclient.util.Projection;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.Locale;

/**
 * Player labels in the shared HUD pill style: one compact row above the head with the
 * name, HP as digits and the distance. There is deliberately no health bar - the
 * numbers carry the same information with less visual noise.
 */
public class Nametags extends Module {
    /** Gap between two pieces of content inside the pill. */
    private static final int GAP = 4;
    /** How far the pill sits above the top of the player box, in blocks. */
    private static final double HEAD_GAP = 0.6;
    /**
     * The old build shipped these name colours as defaults and saved them to every
     * config. They now mean "follow the palette": the name is Theme.TEXT and a
     * friend's name is Theme.ACCENT, so old configs match the HUD automatically.
     */
    private static final int LEGACY_COLOR = 0xFFF0A35A;
    private static final int LEGACY_FRIEND_COLOR = 0xFF5AD1C8;

    private final NumberSetting range = add(new NumberSetting("Range", 64, 8, 128, 4));
    private final BoolSetting health = add(new BoolSetting("Health", true));
    private final BoolSetting distance = add(new BoolSetting("Distance", true));
    private final BoolSetting hideVanilla = add(new BoolSetting("Hide Vanilla", true));
    private final ColorSetting color = add(new ColorSetting("Color", LEGACY_COLOR));
    private final ColorSetting friendColor = add(new ColorSetting("Friend Color", LEGACY_FRIEND_COLOR));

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
                    .add(0.0, player.getHeight() + HEAD_GAP, 0.0);
            float[] point = Projection.project(position);
            if (point == null) {
                continue;
            }
            drawLabel(context, player, point[0], point[1], playerDistance);
        }
    }

    /**
     * Screen-space pill centred on the projected head point. The anchor is snapped to
     * whole GUI pixels before the layout, so the label keeps its place while the camera
     * turns instead of wobbling by a fraction of a pixel.
     */
    private void drawLabel(DrawContext context, AbstractClientPlayerEntity player,
                           float screenX, float screenY, double playerDistance) {
        TextRenderer textRenderer = mc.textRenderer;
        String name = player.getName().getString();
        float hp = player.getHealth() + player.getAbsorptionAmount();
        boolean showHealth = health.get();
        boolean showDistance = distance.get();
        // The HP readout matches the TargetHUD pill, including the " HP" unit.
        String healthText = showHealth ? String.format(Locale.ROOT, "%.1f HP", hp) : "";
        String distanceText = showDistance ? String.format(Locale.ROOT, "%.1fm", playerDistance) : "";

        // The width is measured from the strings that are actually drawn: no reserved
        // slots, so the pill has no empty tail and no empty gap between the readouts.
        int nameWidth = UiFont.HUD.width(textRenderer, name);
        int healthWidth = showHealth ? UiFont.HUD.width(textRenderer, healthText) : 0;
        int distanceWidth = showDistance ? UiFont.HUD.width(textRenderer, distanceText) : 0;
        int width = HudStyle.PADDING * 2 + HudStyle.ICON + 2 + nameWidth;
        if (showHealth) {
            width += GAP + healthWidth;
        }
        if (showDistance) {
            width += GAP + distanceWidth;
        }

        int anchorX = Math.round(screenX);
        int anchorY = Math.round(screenY);
        int left = anchorX - width / 2;
        int top = anchorY - HudStyle.HEIGHT;

        Theme.rounded(context, left, top, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, 0x8A0B0C10);
        Theme.border(context, left, top, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, 0x22FFFFFF);

        // Same left icon frame as every other HUD pill: the player glyph sits in the
        // PADDING slot, the text starts after PADDING + ICON.
        HudStyle.drawIcon(context, left + HudStyle.PADDING - 2, top, HudStyle.Icon.PLAYER,
                Theme.ACCENT);
        int baseline = UiFont.HUD.baselineInBox(top, HudStyle.HEIGHT);
        int x = left + HudStyle.PADDING + HudStyle.ICON + 2;
        UiFont.HUD.drawBaseline(context, textRenderer, name, x, baseline, nameColor(name));
        x += nameWidth;
        if (showHealth) {
            x += GAP;
            // The health is a HUD accent readout, not the orange-red health gradient.
            UiFont.HUD.drawBaseline(context, textRenderer, healthText, x, baseline,
                    Theme.ACCENT);
            x += healthWidth;
        }
        if (showDistance) {
            x += GAP;
            UiFont.HUD.drawBaseline(context, textRenderer, distanceText, x, baseline,
                    Theme.TEXT_DIM);
        }
    }

    /** Friends are marked by the palette accent; both name colours stay overridable. */
    private int nameColor(String name) {
        if (Friends.contains(name)) {
            int value = friendColor.get();
            return value == LEGACY_FRIEND_COLOR ? Theme.ACCENT : 0xFF000000 | (value & 0x00FFFFFF);
        }
        int value = color.get();
        return value == LEGACY_COLOR ? Theme.TEXT : 0xFF000000 | (value & 0x00FFFFFF);
    }
}
