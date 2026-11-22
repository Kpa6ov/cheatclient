package com.he.cheatclient.gui;

import com.he.cheatclient.gui.component.SettingComponent;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.util.Lang;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ModuleButton {
    private static final int HEIGHT = 16;

    private final Module module;
    private final List<SettingComponent> components = new ArrayList<>();

    private int x;
    private int y;
    private int width;
    private boolean expanded;
    private boolean hovering;

    public ModuleButton(Module module) {
        this.module = module;
        for (Setting<?> setting : module.settings.all()) {
            SettingComponent component = SettingComponent.create(setting);
            if (component != null) {
                components.add(component);
            }
        }
    }

    public boolean matches(String query) {
        return module.name.toLowerCase(Locale.ROOT).contains(query)
                || Lang.hint(module.name).toLowerCase(Locale.ROOT).contains(query);
    }

    public String hint() {
        return Lang.hint(module.name);
    }

    public boolean isHovering() {
        return hovering;
    }

    public void setBounds(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
    }

    public int height() {
        int height = HEIGHT;
        if (expanded) {
            for (SettingComponent component : components) {
                height += component.height();
            }
            height += 2;
        }
        return height;
    }

    public void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        boolean hovered = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + HEIGHT;
        hovering = hovered;
        int rowFill = module.isEnabled() ? Theme.alpha(Theme.ACCENT, 22) : hovered ? Theme.MODULE_HOVER : 0;
        if (rowFill != 0) {
            Theme.rounded(context, x, y, width, HEIGHT, Math.max(1, Theme.RADIUS - 3), rowFill);
        }
        if (module.isEnabled()) {
            Theme.rounded(context, x + 2, y + 5, 2, HEIGHT - 10, 1, Theme.ACCENT);
        }

        int color = module.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM;
        String label = textRenderer.trimToWidth(module.name, width - 48);
        context.drawTextWithShadow(textRenderer, Text.literal(label), x + 8, y + 4, color);

        if (!components.isEmpty()) {
            context.drawTextWithShadow(textRenderer, Text.literal(expanded ? "<" : ">"), x + width - 34, y + 4, Theme.TEXT_DIM);
        }

        drawToggle(context);

        if (expanded) {
            context.fill(x + 8, y + HEIGHT, x + width - 8, y + HEIGHT + 1, Theme.alpha(Theme.BORDER, 150));
            int offset = y + HEIGHT + 1;
            for (SettingComponent component : components) {
                component.setBounds(x + 8, offset, width - 16);
                component.render(context, mouseX, mouseY, textRenderer);
                offset += component.height();
            }
        }
    }

    private void drawToggle(DrawContext context) {
        int tx = x + width - 26;
        int ty = y + 3;
        boolean on = module.isEnabled();
        Theme.rounded(context, tx, ty, 20, 9, 5, on ? Theme.ACCENT : Theme.SLIDER_BG);
        Theme.rounded(context, on ? tx + 12 : tx + 2, ty + 2, 5, 5, 3, on ? 0xFF0E0F12 : Theme.TEXT_DIM);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (mouseX < x || mouseX >= x + width) {
            return false;
        }
        if (mouseY >= y && mouseY < y + HEIGHT) {
            if (button == 0) {
                module.toggle();
                Theme.uiSound();
            } else if (button == 1) {
                if (!module.onModuleRightClick() && !components.isEmpty()) {
                    expanded = !expanded;
                    Theme.uiSound();
                }
            }
            return true;
        }
        if (!expanded) {
            return false;
        }
        for (SettingComponent component : components) {
            if (component.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        return mouseY < y + height();
    }

    public void mouseReleased(double mouseX, double mouseY) {
        for (SettingComponent component : components) {
            component.mouseReleased(mouseX, mouseY);
        }
    }

    public void mouseDragged(double mouseX, double mouseY) {
        for (SettingComponent component : components) {
            component.mouseDragged(mouseX, mouseY);
        }
    }

    public boolean keyPressed(int keyCode) {
        for (SettingComponent component : components) {
            if (component.keyPressed(keyCode)) {
                return true;
            }
        }
        return false;
    }
}
