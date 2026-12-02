package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Toast stack for module toggles and update messages. Other code pushes text here;
 * entries fade out on their own.
 */
public class Notifications extends HudWidget {
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static final long LIFETIME_MS = 3000L;

    public Notifications() {
        super("Notifications", "Всплывающие уведомления", 40, 110);
    }

    /** Adds a toast; safe to call from any thread. */
    public static void push(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        synchronized (ENTRIES) {
            ENTRIES.add(new Entry(text, System.currentTimeMillis()));
            while (ENTRIES.size() > 6) {
                ENTRIES.remove(0);
            }
        }
    }

    public int widgetWidth() {
        return 150;
    }

    public int widgetHeight() {
        return 14;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        int x = screenX();
        int y = screenY();
        var tr = MinecraftClient.getInstance().textRenderer;
        if (preview) {
            UiFont.SMALL.draw(context, tr, "KillAura включён", x, y, Theme.ACCENT);
            UiFont.SMALL.draw(context, tr, "Обновление 1.0.20", x, y + 12, Theme.TEXT_DIM);
            return;
        }
        long now = System.currentTimeMillis();
        List<Entry> snapshot;
        synchronized (ENTRIES) {
            ENTRIES.removeIf(entry -> now - entry.at > LIFETIME_MS);
            snapshot = new ArrayList<>(ENTRIES);
        }
        int row = 0;
        for (Entry entry : snapshot) {
            long age = now - entry.at;
            float fade = 1.0f - Math.max(0.0f, (age - (LIFETIME_MS - 800L)) / 800.0f);
            int alpha = Math.round(255 * Math.max(0.0f, Math.min(1.0f, fade)));
            UiFont.SMALL.draw(context, tr, entry.text, x, y + row * 12,
                    (alpha << 24) | (Theme.ACCENT & 0xFFFFFF));
            row++;
        }
    }

    private record Entry(String text, long at) {
    }
}
