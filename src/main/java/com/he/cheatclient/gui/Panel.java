package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class Panel {
    public static final int WIDTH = 122;
    private static final int HEADER_HEIGHT = 16;
    private static final int MAX_CONTENT = 260;
    public static final int MAX_HEIGHT = HEADER_HEIGHT + MAX_CONTENT;

    public final Category category;
    public int x;
    public int y;

    private boolean expanded = true;
    private boolean dragging;
    private double dragOffsetX;
    private double dragOffsetY;
    private int scroll;

    private String hoverHint = "";

    private final List<ModuleButton> buttons = new ArrayList<>();

    public Panel(Category category, int x, int y) {
        this.category = category;
        this.x = x;
        this.y = y;
        for (Module module : CheatClient.MODULES.byCategory(category)) {
            buttons.add(new ModuleButton(module));
        }
    }

    public boolean matches(String query) {
        if (query.isEmpty()) {
            return true;
        }
        return buttons.stream().anyMatch(button -> button.matches(query));
    }

    private List<ModuleButton> visible(String query) {
        if (query.isEmpty()) {
            return buttons;
        }
        return buttons.stream().filter(button -> button.matches(query)).toList();
    }

    private int contentHeight(String query) {
        int height = 4;
        for (ModuleButton button : visible(query)) {
            height += button.height();
        }
        return height;
    }

    private int viewHeight(String query) {
        return Math.min(contentHeight(query), MAX_CONTENT);
    }

    public void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer, String query) {
        hoverHint = "";
        boolean showContent = expanded || !query.isEmpty();
        int view = showContent ? viewHeight(query) : 0;
        Theme.panel(context, x, y, WIDTH, HEADER_HEIGHT + view, Theme.RADIUS, Theme.BACKGROUND);
        renderHeader(context, textRenderer);

        if (!showContent) {
            return;
        }

        int top = y + HEADER_HEIGHT;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentHeight(query) - view)));

        context.enableScissor(x, top, x + WIDTH, top + view);
        int offset = top + 2 - scroll;
        for (ModuleButton button : visible(query)) {
            button.setBounds(x + 3, offset, WIDTH - 6);
            button.render(context, mouseX, mouseY, textRenderer);
            if (button.isHovering()) {
                hoverHint = button.hint();
            }
            offset += button.height();
        }
        context.disableScissor();

        int content = contentHeight(query);
        if (content > view) {
            int barHeight = Math.max(12, view * view / content);
            int barY = top + (int) ((float) scroll / (content - view) * (view - barHeight));
            Theme.rounded(context, x + WIDTH - 5, barY, 2, barHeight, 1, Theme.alpha(Theme.ACCENT, 150));
        }
    }

    private void renderHeader(DrawContext context, TextRenderer textRenderer) {
        Theme.rounded(context, x + 3, y + 3, WIDTH - 6, HEADER_HEIGHT - 3,
                Math.max(1, Theme.RADIUS - 2), Theme.HEADER);
        Theme.rounded(context, x + 9, y + 7, 5, 5, 3, Theme.categoryColor(category.color));
        context.drawTextWithShadow(textRenderer, Text.literal(category.label), x + 18, y + 5, Theme.TEXT);
        context.drawTextWithShadow(textRenderer, Text.literal(expanded ? "-" : "+"), x + WIDTH - 13, y + 5, Theme.TEXT_DIM);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, String query) {
        if (mouseX < x || mouseX >= x + WIDTH) {
            return false;
        }

        if (mouseY >= y && mouseY < y + HEADER_HEIGHT) {
            if (button == 1) {
                expanded = !expanded;
                return true;
            }
            if (button == 0) {
                dragging = true;
                dragOffsetX = mouseX - x;
                dragOffsetY = mouseY - y;
                return true;
            }
        }

        if (!expanded && query.isEmpty()) {
            return false;
        }

        int top = y + HEADER_HEIGHT;
        int view = viewHeight(query);
        if (mouseY > top && mouseY <= top + view) {
            for (ModuleButton moduleButton : visible(query)) {
                if (moduleButton.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return true;
        }
        return false;
    }

    public void mouseDragged(double mouseX, double mouseY) {
        if (!dragging) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int maxX = client.getWindow().getScaledWidth() - WIDTH;
        int maxY = client.getWindow().getScaledHeight() - HEADER_HEIGHT;
        x = (int) Math.max(0, Math.min(maxX, mouseX - dragOffsetX));
        y = (int) Math.max(0, Math.min(maxY, mouseY - dragOffsetY));
    }

    public void mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        for (ModuleButton moduleButton : buttons) {
            moduleButton.mouseReleased(mouseX, mouseY);
        }
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount, String query) {
        if (mouseX < x || mouseX >= x + WIDTH || mouseY <= y + HEADER_HEIGHT) {
            return false;
        }
        int content = contentHeight(query);
        int view = viewHeight(query);
        if (content <= view) {
            return false;
        }
        scroll = (int) Math.max(0, Math.min(content - view, scroll - amount * 14));
        return true;
    }

    public String hint() {
        return hoverHint;
    }

    public boolean keyPressed(int keyCode) {
        for (ModuleButton moduleButton : buttons) {
            if (moduleButton.keyPressed(keyCode)) {
                return true;
            }
        }
        return false;
    }
}
