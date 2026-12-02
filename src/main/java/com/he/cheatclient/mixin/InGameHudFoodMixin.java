package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.HudStats;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AppleSkin-style saturation readout: every vanilla hunger icon gets a 1 px golden
 * outline whose length is the saturation owned by that icon.
 */
@Mixin(InGameHud.class)
public class InGameHudFoodMixin {
    /** AppleSkin saturation gold. */
    private static final int GOLD = 0xFFFFC24A;
    /** Vanilla food row: ten 9x9 icons spaced 8 px apart, two saturation points per icon. */
    private static final int ICON_COUNT = 10;
    private static final int ICON_SIZE = 9;
    private static final int ICON_STEP = 8;
    private static final float SATURATION_PER_ICON = 2.0f;

    @Inject(method = "renderFood", at = @At("RETURN"), require = 0)
    private void cheatclient$saturationOutline(DrawContext context, PlayerEntity player, int top, int right,
                                               CallbackInfo info) {
        if (!HudStats.saturationBarActive() || player == null) {
            return;
        }
        float saturation = player.getHungerManager().getSaturationLevel();
        if (saturation <= 0.0f) {
            return;
        }
        // renderFood receives the bar's top row and right edge; vanilla draws icon
        // index 0 rightmost at "right - 9" and steps 8 px to the left.
        for (int icon = 0; icon < ICON_COUNT; icon++) {
            // 0..2 saturation points live on one icon; > 2 (saturation effect) clamps to full.
            float owned = Math.min(SATURATION_PER_ICON,
                    Math.max(0.0f, saturation - icon * SATURATION_PER_ICON));
            if (owned <= 0.0f) {
                continue;
            }
            float ratio = owned / SATURATION_PER_ICON;
            int length = Math.max(1, Math.round(ICON_SIZE * ratio));
            int iconX = right - icon * ICON_STEP - ICON_SIZE;
            // Top edge, right-aligned so partial saturation grows towards the icon's filled end.
            context.fill(iconX + ICON_SIZE - length, top, iconX + ICON_SIZE, top + 1, GOLD);
            // Right edge, 1 px wide so the meat texture stays visible.
            context.fill(iconX + ICON_SIZE - 1, top, iconX + ICON_SIZE, top + length, GOLD);
        }
    }
}
