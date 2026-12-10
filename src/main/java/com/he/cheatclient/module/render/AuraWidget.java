package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.module.combat.KillAura;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.Locale;

/**
 * Live aura timing: the last hit interval, the median of the last twenty and the
 * spoof error at the moment of the hit. Saves reading the log after every fight
 * and shows at a glance whether Crit Wait or aim convergence stalls the aura.
 */
public final class AuraWidget extends HudWidget {
    private int width;

    public AuraWidget() {
        super("AuraWidget", "Тайминг ауры: интервал, медиана, ошибка спуфа", -170, 60);
    }

    @Override
    public int widgetWidth() {
        return width;
    }

    @Override
    public int widgetHeight() {
        return HudStyle.HEIGHT;
    }

    @Override
    public void renderWidget(DrawContext context, boolean preview) {
        long last = preview ? 600L : KillAura.lastGapMs();
        long median = preview ? 600L : KillAura.medianGapMs();
        double error = preview ? 0.0 : KillAura.lastSpoofError();
        String text = (last < 0 ? "—" : last + " ms")
                + " \u00B7 med " + (median < 0 ? "—" : median)
                + " \u00B7 e" + String.format(Locale.ROOT, "%.0f", error);
        int x = screenX();
        int y = screenY();
        width = HudStyle.pillWidth(HudStyle.Icon.SHIELD,
                UiFont.HUD.width(MinecraftClient.getInstance().textRenderer, text));
        HudStyle.begin(context, x, y, width, HudStyle.Icon.SHIELD, Theme.ACCENT);
        HudStyle.end(context, x, y, width, text, Theme.TEXT);
    }
}
