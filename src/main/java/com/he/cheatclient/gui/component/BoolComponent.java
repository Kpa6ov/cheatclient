package com.he.cheatclient.gui.component;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.setting.BoolSetting;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

public class BoolComponent extends SettingComponent {
    public BoolComponent(BoolSetting setting) {
        super(setting);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        BoolSetting bool = (BoolSetting) setting;
        if (hovered(mouseX, mouseY)) {
            Theme.rounded(context, x, y, width, height(), 2, Theme.MODULE_HOVER);
        }
        context.drawTextWithShadow(textRenderer, Text.literal(trimmedName(textRenderer)), x, y + 2, Theme.TEXT_DIM);
        boolean on = bool.get();
        int boxX = x + width - 9;
        int boxY = y + 2;
        Theme.rounded(context, boxX, boxY, 9, 9, 3, on ? Theme.ACCENT : Theme.SLIDER_BG);
        if (on) {
            Theme.rounded(context, boxX + 3, boxY + 3, 3, 3, 2, 0xFF0E0F12);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !hovered(mouseX, mouseY)) {
            return false;
        }
        ((BoolSetting) setting).toggle();
        Theme.uiSound();
        return true;
    }
}
