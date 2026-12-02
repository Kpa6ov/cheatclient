package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Toast stack for module toggles and update messages, drawn in the shared pill style.
 * Every toast is its own pill, sized to its text, and the pill fades out together with
 * its text instead of staying on screen at full opacity.
 */
public class Notifications extends HudWidget {
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static final long LIFETIME_MS = 3000L;
    private static final long FADE_MS = 800L;
    private static final int MAX_TEXT_WIDTH = 220;
    /** Gap between two stacked pills. */
    private static final int ROW_GAP = 2;

    /** Provisional width before the first frame; a Material glyph advances one ICON. */
    private int lastWidth = HudStyle.PADDING * 2 + HudStyle.ICON + HudStyle.ICON_GAP + 40;

    public Notifications() {
        super("Notifications", "Всплывающие уведомления", 240, -150);
    }

    /** Adds a toast; safe to call from any thread. */
    public static void push(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        synchronized (ENTRIES) {
            // One line per module: a quick on/off replaces the previous state instead
            // of stacking two contradictory toasts.
            String key = text.split(" ")[0];
            ENTRIES.removeIf(entry -> entry.text.split(" ")[0].equals(key));
            ENTRIES.add(new Entry(text, System.currentTimeMillis()));
            while (ENTRIES.size() > 4) {
                ENTRIES.remove(0);
            }
        }
    }

    public int widgetWidth() {
        return lastWidth;
    }

    public int widgetHeight() {
        return Math.max(HudStyle.HEIGHT, dynamicHeight);
    }

    public void renderWidget(DrawContext context, boolean preview) {
        int x = screenX();
        int y = screenY();
        if (preview) {
            int firstWidth = pill(context, x, y, "KillAura включён", 255);
            int secondWidth = pill(context, x, y + HudStyle.HEIGHT + ROW_GAP,
                    "Обновление 1.0.20", 170);
            lastWidth = Math.max(firstWidth, secondWidth);
            setRows(2);
            return;
        }
        long now = System.currentTimeMillis();
        List<Entry> snapshot;
        synchronized (ENTRIES) {
            ENTRIES.removeIf(entry -> now - entry.at > LIFETIME_MS);
            snapshot = new ArrayList<>(ENTRIES);
        }
        int rowY = y;
        int widest = 0;
        for (Entry entry : snapshot) {
            long age = now - entry.at;
            float fade = 1.0f - Math.max(0.0f, (age - (LIFETIME_MS - FADE_MS)) / (float) FADE_MS);
            int alpha = Math.round(255 * Math.max(0.0f, Math.min(1.0f, fade)));
            widest = Math.max(widest, pill(context, x, rowY, entry.text, alpha));
            rowY += HudStyle.HEIGHT + ROW_GAP;
        }
        if (widest > 0) {
            lastWidth = widest;
        }
        setRows(snapshot.size());
    }

    /** Draws one toast pill sized to its text and returns the pill width. */
    private int pill(DrawContext context, int x, int y, String text, int alpha) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        String shown = UiFont.HUD.trim(tr, text, MAX_TEXT_WIDTH);
        int iconX = x + HudStyle.PADDING;
        int textX = HudStyle.textX(context, iconX, HudStyle.Icon.BELL);
        int width = HudStyle.pillWidth(HudStyle.Icon.BELL, UiFont.HUD.width(tr, shown));
        Theme.rounded(context, x, y, width, HudStyle.HEIGHT, HudStyle.RADIUS,
                fade(0x8A0B0C10, alpha));
        Theme.border(context, x, y, width, HudStyle.HEIGHT, HudStyle.RADIUS,
                fade(0x22FFFFFF, alpha));
        HudStyle.drawIcon(context, iconX, y, HudStyle.Icon.BELL, fade(Theme.ACCENT, alpha));
        // Same baseline as every other single-line HudStyle pill; never a hand-tuned y.
        UiFont.HUD.drawBaseline(context, tr, shown, textX,
                UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), fade(Theme.TEXT, alpha));
        return width;
    }

    /** Scales the alpha channel of {@code color} by {@code alpha} (0..255). */
    private static int fade(int color, int alpha) {
        int base = (color >>> 24) & 0xFF;
        int scaled = Math.round(base * Math.max(0, Math.min(255, alpha)) / 255f);
        return (scaled << 24) | (color & 0xFFFFFF);
    }

    private record Entry(String text, long at) {
    }
}
