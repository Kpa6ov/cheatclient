package com.he.cheatclient.gui.component;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.setting.ModeSetting;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

public class ModeComponent extends SettingComponent {
    public ModeComponent(ModeSetting setting) {
        super(setting);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        boolean hovered = hovered(mouseX, mouseY);
        if (hovered) {
            Theme.rounded(context, x, y, width, height(), 2, Theme.MODULE_HOVER);
        }
        drawLabel(context, textRenderer, setting.displayValue(), hovered ? Theme.ACCENT : Theme.TEXT);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!hovered(mouseX, mouseY)) {
            return false;
        }
        ModeSetting mode = (ModeSetting) setting;
        if (button == 0) {
            mode.cycle();
        } else if (button == 1) {
            String[] modes = mode.modes();
            mode.set(modes[(mode.index() + modes.length - 1) % modes.length]);
        }
        Theme.uiSound();
        return true;
    }
}
