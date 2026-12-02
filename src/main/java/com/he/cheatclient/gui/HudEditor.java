package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * HUD edit mode. Every element is drawn with a sample of its real content, so the
 * layout can be judged without guessing what a box will contain.
 */
public final class HudEditor {
    private static boolean open;
    private static int dragging = -1;
    private static int grabX;
    private static int grabY;
    private static int startX;
    private static int startY;
    private static com.he.cheatclient.module.render.HudWidget draggingWidget;
    private static int guideX = -1;
    private static int guideY = -1;

    private HudEditor() {
    }

    public static boolean isOpen() {
        return open;
    }

    public static void setOpen(boolean value) {
        open = value;
        dragging = -1;
    }

    public static void toggle() {
        open = !open;
        dragging = -1;
    }

    public static void drawButton(DrawContext context, net.minecraft.client.font.TextRenderer textRenderer,
                                  GuiMetrics m, int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int fill = hovered ? Theme.alpha(Theme.TEXT, 28) : Theme.SURFACE_ALT;
        Theme.rounded(context, x, y, w, h, m.radius(3), fill);
        UiFont.SMALL_BOLD.drawCenteredY(context, textRenderer, "HUD", x + w / 2, y + h / 2, Theme.TEXT_DIM);
    }

    public static void render(DrawContext context, int mouseX, int mouseY, GuiMetrics m) {
        if (!open || CheatClient.MODULES == null) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();

        TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
        if (target != null) {
            previewTarget(context, m, target, mouseX, mouseY);
        }

        HudStats stats = CheatClient.MODULES.get(HudStats.class);
        if (stats != null) {
            int w = 150;
            int h = 30;
            int left = screenW / 2 - 60 + stats.offsetX();
            int top = screenH / 2 + stats.offsetY();
            previewStats(context, m, left, top, w, h, mouseX, mouseY);
        }

        for (var module : CheatClient.MODULES.all()) {
            if (module instanceof com.he.cheatclient.module.render.HudWidget widget) {
                widget.renderWidget(context, true);
                frame(context, m, widget.screenX() - 2, widget.screenY() - 2,
                        widget.widgetWidth() + 4, widget.widgetHeight() + 4, widget.name, mouseX, mouseY);
            }
        }
    }

    /** Thin outline with a caption, drawn around every draggable element. */
    private static void frame(DrawContext context, GuiMetrics m, int x, int y, int w, int h,
                              String label, int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, x, y, w, h);
        Theme.rounded(context, x, y, w, h, m.radius(3), Theme.alpha(Theme.ACCENT, hovered ? 26 : 12));
        Theme.border(context, x, y, w, h, m.radius(3), Theme.alpha(Theme.ACCENT, hovered ? 200 : 100));
        UiFont.SMALL_BOLD.draw(context, MinecraftClient.getInstance().textRenderer, label,
                x + 3, y - 10, Theme.ACCENT);
    }

    /**
     * Sample target pill. The module draws the sample itself, so the editor shows
     * exactly the live layout - icon, name, HP, distance and held item - and the frame
     * follows the real panelWidth()/panelHeight() instead of a fixed 146x46 box.
     */
    private static void previewTarget(DrawContext context, GuiMetrics m, TargetHUD target,
                                      int mouseX, int mouseY) {
        target.renderPreview(context);
        int w = target.panelWidth();
        int h = target.panelHeight();
        frame(context, m, target.panelLeft() - 2, target.panelTop() - 2, w + 4, h + 4,
                target.name, mouseX, mouseY);
    }

    /** Sample stats row: armor icons with durability, food, pearls, apples. */
    private static void previewStats(DrawContext context, GuiMetrics m, int x, int y, int w, int h,
                                     int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, x, y, w, h);
        Theme.panel(context, x, y, w, h, m.radius(4), 0xE00E0F12);
        Theme.border(context, x, y, w, h, m.radius(4), Theme.alpha(Theme.ACCENT, hovered ? 220 : 120));
        var tr = MinecraftClient.getInstance().textRenderer;
        ItemStack[] icons = {
                new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
                new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS)
        };
        int cx = x + 6;
        int cy = y + h / 2 - 8;
        int[] durability = {142, 210, 198, 155};
        for (int i = 0; i < icons.length; i++) {
            context.drawItem(icons[i], cx, cy);
            UiFont.SMALL_BOLD.draw(context, tr, String.valueOf(durability[i]), cx + 1, cy + 9, 0xFFEAEAEA);
            cx += 18;
        }
        cx += 6;
        context.drawItem(new ItemStack(Items.COOKED_BEEF), cx, cy);
        UiFont.SMALL_BOLD.draw(context, tr, "5", cx + 17, cy + 9, 0xFFFFC24A);
        cx += 26;
        context.drawItem(new ItemStack(Items.ENDER_PEARL), cx, cy);
        UiFont.SMALL_BOLD.draw(context, tr, "16", cx + 17, cy + 9, Theme.ACCENT);
        cx += 26;
        context.drawItem(new ItemStack(Items.GOLDEN_APPLE), cx, cy);
        UiFont.SMALL_BOLD.draw(context, tr, "8", cx + 17, cy + 9, Theme.ACCENT);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    public static boolean click(double mouseX, double mouseY) {
        if (!open || CheatClient.MODULES == null) {
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();

        TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
        if (target != null) {
            int left = target.panelLeft();
            int top = target.panelTop();
            if (inside(mouseX, mouseY, left, top, target.panelWidth(), target.panelHeight())) {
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
            if (inside(mouseX, mouseY, left, top, 150, 30)) {
                dragging = 1;
                grabX = (int) mouseX;
                grabY = (int) mouseY;
                startX = stats.offsetX();
                startY = stats.offsetY();
                return true;
            }
        }
        for (var module : CheatClient.MODULES.all()) {
            if (module instanceof com.he.cheatclient.module.render.HudWidget widget
                    && inside(mouseX, mouseY, widget.screenX() - 2, widget.screenY() - 2,
                    widget.widgetWidth() + 4, widget.widgetHeight() + 4)) {
                dragging = 2;
                draggingWidget = widget;
                grabX = (int) mouseX;
                grabY = (int) mouseY;
                startX = widget.offsetX();
                startY = widget.offsetY();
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
        int[] snapped = snap(startX + dx, startY + dy, currentWidth(), currentHeight());
        dx = snapped[0] - startX;
        dy = snapped[1] - startY;
        if (dragging == 0) {
            TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
            if (target != null) {
                target.setOffset(startX + dx, startY + dy);
            }
        } else if (dragging == 2 && draggingWidget != null) {
            draggingWidget.setOffset(startX + dx, startY + dy);
        } else {
            HudStats stats = CheatClient.MODULES.get(HudStats.class);
            if (stats != null) {
                stats.setOffset(startX + dx, startY + dy);
            }
        }
        return true;
    }

    /** Snaps the widget to the screen centre or its edges within six pixels. */
    private static int[] snap(int offsetX, int offsetY, int w, int h) {
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        int threshold = 6;
        int centerX = screenW / 2 + offsetX;
        int centerY = screenH / 2 + offsetY;
        guideX = -1;
        guideY = -1;
        int left = centerX - w / 2;
        int right = centerX + w / 2;
        if (Math.abs(centerX - screenW / 2) <= threshold) {
            offsetX = 0;
            guideX = screenW / 2;
        } else if (Math.abs(left - threshold) <= 0) {
            offsetX = -screenW / 2 + w / 2;
        } else if (Math.abs(right - (screenW - threshold)) <= 0) {
            offsetX = screenW / 2 - w / 2;
        } else if (Math.abs(left) <= threshold) {
            offsetX = -screenW / 2 + w / 2;
            guideX = left;
        } else if (Math.abs(screenW - right) <= threshold) {
            offsetX = screenW / 2 - w / 2;
            guideX = right;
        }
        int top = centerY - h / 2;
        int bottom = centerY + h / 2;
        if (Math.abs(centerY - screenH / 2) <= threshold) {
            offsetY = 0;
            guideY = screenH / 2;
        } else if (Math.abs(top) <= threshold) {
            offsetY = -screenH / 2 + h / 2;
            guideY = 0;
        } else if (Math.abs(screenH - bottom) <= threshold) {
            offsetY = screenH / 2 - h / 2;
            guideY = screenH;
        }
        return new int[]{offsetX, offsetY};
    }

    private static int currentWidth() {
        if (dragging == 0) {
            TargetHUD target = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(TargetHUD.class);
            return target == null ? 1 : target.panelWidth();
        }
        if (dragging == 2 && draggingWidget != null) {
            return draggingWidget.widgetWidth();
        }
        return 150;
    }

    private static int currentHeight() {
        if (dragging == 0) {
            TargetHUD target = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(TargetHUD.class);
            return target == null ? 1 : target.panelHeight();
        }
        if (dragging == 2 && draggingWidget != null) {
            return draggingWidget.widgetHeight();
        }
        return 30;
    }

    /** Alignment guides while dragging. */
    public static void renderGuides(DrawContext context) {
        if (guideX >= 0) {
            context.fill(guideX, 0, guideX + 1, MinecraftClient.getInstance().getWindow().getScaledHeight(),
                    Theme.alpha(Theme.ACCENT, 180));
        }
        if (guideY >= 0) {
            context.fill(0, guideY, MinecraftClient.getInstance().getWindow().getScaledWidth(), guideY + 1,
                    Theme.alpha(Theme.ACCENT, 180));
        }
    }

    public static void release() {
        if (dragging >= 0 && CheatClient.CONFIG != null) {
            CheatClient.CONFIG.save();
        }
        dragging = -1;
        guideX = -1;
        guideY = -1;
    }
}
