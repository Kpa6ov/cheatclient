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
        push(text,LIFETIME_MS);
    }

    public static void push(String text,long durationMs) {
        if (text == null || text.isBlank()) {
            return;
        }
        synchronized (ENTRIES) {
            // One line per module: a quick on/off replaces the previous state instead
            // of stacking two contradictory toasts.
            String key = text.split(" ")[0];
            ENTRIES.removeIf(entry -> entry.text.split(" ")[0].equals(key));
            ENTRIES.add(new Entry(text, System.currentTimeMillis(), Math.clamp(durationMs,1000,10000)));
            while (ENTRIES.size() > 4) {
                ENTRIES.remove(0);
            }
        }
    }

    /** Removes one producer's group without disturbing other toasts. */
    public static void dismiss(String key) {
        if (key == null || key.isBlank()) return;
        synchronized (ENTRIES) {
            ENTRIES.removeIf(entry -> entry.text.split(" ")[0].equals(key));
        }
    }

    public int widgetWidth() {
        return lastWidth;
    }

    public int widgetHeight() {
        return Math.max(HudStyle.HEIGHT, dynamicHeight);
    }

    public void renderWidget(DrawContext context, boolean preview) {
        if (preview) {
            String first = "Уведомления включены", second = "Профиль сохранён";
            lastWidth = Math.max(measure(first), measure(second));
            setRows(2);
            pill(context, screenX(), screenY(), first, 255, 0.85f);
            pill(context, screenX(), screenY() + HudStyle.HEIGHT + ROW_GAP, second, 170, 0.4f);
            return;
        }
        long now = System.currentTimeMillis();
        List<Entry> snapshot;
        synchronized (ENTRIES) {
            ENTRIES.removeIf(entry -> now - entry.at > entry.lifetime);
            snapshot = new ArrayList<>(ENTRIES);
        }
        setRows(snapshot.size());
        if (snapshot.isEmpty()) return;
        lastWidth = snapshot.stream().mapToInt(e -> measure(e.text)).max().orElse(0);
        int x = screenX(), rowY = screenY();
        for (Entry entry : snapshot) {
            long age = now - entry.at;
            float fade = 1.0f - Math.max(0.0f, (age - (entry.lifetime - FADE_MS)) / (float) FADE_MS);
            fade *= Math.min(1f, age / 160f);
            int alpha = Math.round(255 * Math.max(0.0f, Math.min(1.0f, fade)));
            pill(context, x, rowY, entry.text, alpha, Math.clamp(1f - age / (float)entry.lifetime, 0f, 1f));
            rowY += HudStyle.HEIGHT + ROW_GAP;
        }
    }

    private int measure(String text) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        return HudStyle.pillWidth(HudStyle.Icon.BELL,
                UiFont.HUD.width(tr, UiFont.HUD.trim(tr, text, MAX_TEXT_WIDTH)));
    }

    /** Draws one toast pill sized to its text and returns the pill width. */
    private int pill(DrawContext context, int x, int y, String text, int alpha, float remaining) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        String shown = UiFont.HUD.trim(tr, text, MAX_TEXT_WIDTH);
        int iconX = x + HudStyle.PADDING;
        int textX = HudStyle.textX(context, iconX, HudStyle.Icon.BELL);
        int width = HudStyle.pillWidth(HudStyle.Icon.BELL, UiFont.HUD.width(tr, shown));
        appearance.draw(context, x, y, width, HudStyle.HEIGHT, alpha);
        int bottom = y + HudStyle.HEIGHT - 2;
        context.fill(x + 4, bottom, x + 4 + Math.round((width - 8) * remaining), bottom + 1,
                fade(Theme.ACCENT, alpha));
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

    // The rich screenshot toast has its own layout, but shares this module's policy and lifetime.
    private static com.he.cheatclient.gallery.GalleryCapture.Toast screenshot;

    public static boolean screenshot(com.he.cheatclient.gallery.GalleryLibrary library,
                                     com.he.cheatclient.gallery.GalleryLibrary.Entry entry) {
        if (!com.he.cheatclient.gallery.GalleryCapture.canNotify()) return false;
        clearScreenshot();
        screenshot = new com.he.cheatclient.gallery.GalleryCapture.Toast(library, entry);
        return true;
    }

    public static void clearScreenshot() {
        var old = screenshot;
        screenshot = null;
        if (old != null) old.close();
    }

    public static void tickScreenshot() {
        if (screenshot != null && (screenshot.expired() || !com.he.cheatclient.gallery.GalleryCapture.canNotify()))
            clearScreenshot();
    }

    public static void renderScreenshot(DrawContext context) {
        tickScreenshot();
        if (screenshot != null) screenshot.render(context);
    }

    public static boolean clickScreenshot(double x, double y, int button) {
        tickScreenshot();
        return screenshot != null && screenshot.click(x, y, button);
    }

    @Override public void onDisable() {
        clearScreenshot();
        super.onDisable();
    }

    private record Entry(String text, long at,long lifetime) {
    }
}
