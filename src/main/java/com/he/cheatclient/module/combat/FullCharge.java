package com.he.cheatclient.module.combat;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.hit.EntityHitResult;

/** Stateless filter for a manual entity click. Never queues an attack or resets a cooldown. */
public final class FullCharge extends Module {
    public final NumberSetting charge = add(new NumberSetting("Charge", 100, 1, 100, 1));
    public final BoolSetting weaponOnly = add(new BoolSetting("Weapon Only", true));
    public final BoolSetting showIndicator = add(new BoolSetting("Show Indicator", false));
    public final BoolSetting swingAnimation = add(new BoolSetting("Swing Animation", false));

    public FullCharge() {
        super("FullCharge", "Блокирует преждевременные удары до восстановления выбранного уровня заряда атаки",
                Category.COMBAT);
    }

    private boolean applies(MinecraftClient client) {
        return isEnabled() && client != null && client.currentScreen == null && client.getOverlay() == null
                && client.world != null && client.player != null && client.interactionManager != null
                && client.player.isAlive() && !client.player.isSpectator()
                && (!weaponOnly.get() || ManualAttackGate.isWeapon(client.player.getMainHandStack()));
    }

    public boolean shouldBlock(MinecraftClient client) {
        // Use the instant vanilla HUD value. The half-tick damage sample can be ready a tick early.
        return applies(client) && client.crosshairTarget instanceof EntityHitResult
                && !ready(client.player.getAttackCooldownProgress(0f));
    }

    boolean ready(float progress) {
        // Compare floats directly: progress * 100 can round up to a whole percent.
        return progress >= charge.get().floatValue() / 100f;
    }

    public boolean wantsSwing() {
        return swingAnimation.get();
    }

    public void renderIndicator(DrawContext context, MinecraftClient client) {
        if (!showIndicator.get() || !applies(client) || client.options.hudHidden) return;
        drawIndicator(context, client.textRenderer, client.player.getAttackCooldownProgress(0f));
    }

    /** Between the vanilla attack indicator and the default TargetHUD, not part of the crosshair. */
    void drawIndicator(DrawContext context, TextRenderer renderer, float progress) {
        boolean ready = ready(progress);
        String label = ready ? "Готов" : Math.min(charge.get().intValue() - 1, (int) (progress * 100f)) + "%";
        UiFont font = UiFont.HUD_BOLD;
        int pad = HudStyle.PADDING + 1;
        int bar = 24;
        int labelWidth = Math.max(font.width(renderer, "Готов"), font.width(renderer, "100%"));
        int width = pad * 3 + bar + labelWidth;
        int x = (context.getScaledWindowWidth() - width) / 2;
        int y = context.getScaledWindowHeight() / 2 + 22;
        int height = HudStyle.HEIGHT;
        Theme.rounded(context, x, y, width, height, Math.min(Theme.RADIUS, HudStyle.RADIUS), Theme.SURFACE);
        int start = x + pad;
        int line = y + (height - 3) / 2;
        context.fill(start, line, start + bar, line + 3, Theme.SLIDER_BG);
        // Progress to the configured threshold; the changing width never creates a new UiShape texture.
        int filled = ready ? bar : Math.min(bar - 1, (int) (bar * progress / (charge.get().floatValue() / 100f)));
        if (filled > 0) context.fill(start, line, start + filled, line + 3, Theme.ACCENT);
        font.drawCenteredY(context, renderer, label, start + bar + pad + labelWidth / 2, y + height / 2, Theme.TEXT);
    }
}
