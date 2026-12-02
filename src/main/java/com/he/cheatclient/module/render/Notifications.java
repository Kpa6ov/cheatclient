package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Toast stack for module toggles and update messages, drawn in the shared pill style.
 * Entries fade out on their own.
 */
public class Notifications extends HudWidget {
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static final long LIFETIME_MS = 3000L;

    public Notifications() {
        super("Notifications", "Всплывающие уведомления", 240, 110);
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
        return 168;
    }

    public int widgetHeight() {
        return HudStyle.HEIGHT * 2 + 2;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        int x = screenX();
        int y = screenY();
        var tr = MinecraftClient.getInstance().textRenderer;
        if (preview) {
            pill(context, x, y, "KillAura включён", 255);
            pill(context, x, y + HudStyle.HEIGHT + 2, "Обновление 1.0.20", 170);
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
        for (Entry entry : snapshot) {
            long age = now - entry.at;
            float fade = 1.0f - Math.max(0.0f, (age - (LIFETIME_MS - 800L)) / 800.0f);
            int alpha = Math.round(255 * Math.max(0.0f, Math.min(1.0f, fade)));
            pill(context, x, rowY, entry.text, alpha);
            rowY += HudStyle.HEIGHT + 2;
        }
        setRows(snapshot.size());
    }

    private void pill(DrawContext context, int x, int y, String text, int alpha) {
        HudStyle.begin(context, x, y, widgetWidth(), HudStyle.Icon.BELL, Theme.ACCENT);
        int color = (Math.max(0, Math.min(255, alpha)) << 24) | (Theme.TEXT & 0xFFFFFF);
        UiFont.SMALL.draw(context, MinecraftClient.getInstance().textRenderer,
                UiFont.SMALL.trim(MinecraftClient.getInstance().textRenderer, text, widgetWidth() - 40),
                x + HudStyle.PADDING + HudStyle.ICON + 2, y + 4, color);
    }

    private record Entry(String text, long at) {
    }
}
