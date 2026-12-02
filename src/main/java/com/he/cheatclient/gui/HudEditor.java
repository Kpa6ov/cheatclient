package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.font.TextRenderer;

/**
 * HUD edit mode: a toggle next to the search field, and draggable frames for every
 * element that has an offset. Dragging writes straight into the module's settings.
 */
public final class HudEditor {
    private static boolean open;
    private static int dragging = -1;
    private static int grabX;
    private static int grabY;
    private static int startX;
    private static int startY;

    private HudEditor() {
    }

    public static boolean isOpen() {
        return open;
    }

    public static void toggle() {
        open = !open;
        dragging = -1;
    }

    public static void setOpen(boolean value) {
        open = value;
        dragging = -1;
    }

    /** Small chip drawn under the search field. */
    public static void drawButton(DrawContext context, TextRenderer textRenderer, GuiMetrics m,
                                  int x, int y, int width, int height, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        int fill = open ? Theme.alpha(Theme.ACCENT, 70)
                : hovered ? Theme.alpha(Theme.TEXT, 28) : Theme.SURFACE_ALT;
        Theme.rounded(context, x, y, width, height, m.radius(3), fill);
        if (open) {
            Theme.border(context, x, y, width, height, m.radius(3), Theme.ACCENT);
        }
        UiFont.SMALL_BOLD.drawCenteredY(context, textRenderer, "HUD",
                x + width / 2, y + height / 2, open ? Theme.ACCENT : Theme.TEXT_DIM);
    }

    /** Draws every movable element with a frame, so they can be grabbed. */
    public static void render(DrawContext context, int mouseX, int mouseY, GuiMetrics m) {
        if (!open || CheatClient.MODULES == null) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();

        TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
        if (target != null) {
            int w = 146;
            int h = 46;
            int left = screenW / 2 - w / 2 + target.offsetX();
            int top = screenH / 2 + 42 + target.offsetY();
            frame(context, m, left, top, w, h, "TargetHUD", mouseX, mouseY);
        }

        HudStats stats = CheatClient.MODULES.get(HudStats.class);
        if (stats != null) {
            int w = 118;
            int h = 60;
            int left = screenW / 2 - 60 + stats.offsetX();
            int top = screenH / 2 + stats.offsetY();
            frame(context, m, left, top, w, h, "HudStats", mouseX, mouseY);
        }
    }

    private static void frame(DrawContext context, GuiMetrics m, int x, int y, int w, int h,
                              String label, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        Theme.rounded(context, x, y, w, h, m.radius(3), Theme.alpha(Theme.ACCENT, hovered ? 26 : 14));
        Theme.border(context, x, y, w, h, m.radius(3), Theme.alpha(Theme.ACCENT, hovered ? 200 : 110));
        UiFont.SMALL_BOLD.draw(context, MinecraftClient.getInstance().textRenderer, label,
                x + m.dp(4), y + m.dp(3), Theme.ACCENT);
    }

    /** @return true when the click was consumed by the editor */
    public static boolean click(double mouseX, double mouseY) {
        if (!open || CheatClient.MODULES == null) {
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();

        TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
        if (target != null) {
            int left = screenW / 2 - 73 + target.offsetX();
            int top = screenH / 2 + 42 + target.offsetY();
            if (mouseX >= left && mouseX < left + 146 && mouseY >= top && mouseY < top + 46) {
                dragging = 0;
                grabX = (int) mouseX;
                grabY = (int) mouseY;
                startX = target.offsetX();
                startY = target.offsetY();
                return true;
            }
        }
        HudStats stats = CheatClient.MODULES.get(HudStats.class);
        if (stats != null) {
            int left = screenW / 2 - 60 + stats.offsetX();
            int top = screenH / 2 + stats.offsetY();
            if (mouseX >= left && mouseX < left + 118 && mouseY >= top && mouseY < top + 60) {
                dragging = 1;
                grabX = (int) mouseX;
                grabY = (int) mouseY;
                startX = stats.offsetX();
                startY = stats.offsetY();
                return true;
            }
        }
        return false;
    }

    public static boolean drag(double mouseX, double mouseY) {
        if (!open || dragging < 0 || CheatClient.MODULES == null) {
            return false;
        }
        int dx = (int) mouseX - grabX;
        int dy = (int) mouseY - grabY;
        if (dragging == 0) {
            TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
            if (target != null) {
                target.setOffset(startX + dx, startY + dy);
            }
        } else {
            HudStats stats = CheatClient.MODULES.get(HudStats.class);
            if (stats != null) {
                stats.setOffset(startX + dx, startY + dy);
            }
        }
        return true;
    }

    public static void release() {
        if (dragging >= 0 && CheatClient.CONFIG != null) {
            CheatClient.CONFIG.save();
        }
        dragging = -1;
    }
}
