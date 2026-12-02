package com.he.cheatclient.mixin;

import com.he.cheatclient.module.render.HudStats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws saturation as golden segments on top of the vanilla hunger row. */
@Mixin(InGameHud.class)
public class InGameHudFoodMixin {
    @Inject(method = "renderFood", at = @At("RETURN"), require = 0)
    private void cheatclient$saturationBar(DrawContext context, PlayerEntity player, int x, int y,
                                           CallbackInfo info) {
        if (!HudStats.saturationBarActive() || player == null) {
            return;
        }
        float saturation = player.getHungerManager().getSaturationLevel();
        if (saturation <= 0.01f) {
            return;
        }
        // Vanilla draws ten icons of nine pixels, right to left, starting at x.
        for (int icon = 0; icon < 10; icon++) {
            float level = Math.min(1.0f, Math.max(0.0f, saturation - icon));
            if (level <= 0.0f) {
                continue;
            }
            int width = Math.round(9 * level);
            int left = x - icon * 8 - 8;
            context.fill(left, y + 9, left + width, y + 11, 0xFFFFC24A);
        }
    }
}
