package com.he.cheatclient.gui.component;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.setting.KeybindSetting;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

public class KeybindComponent extends SettingComponent {
    private boolean listening;

    public KeybindComponent(KeybindSetting setting) {
        super(setting);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        if (hovered(mouseX, mouseY)) {
            Theme.rounded(context, x, y, width, height(), 2, Theme.MODULE_HOVER);
        }
        drawLabel(context, textRenderer, listening ? "..." : setting.displayValue(),
                listening ? Theme.ACCENT : Theme.TEXT);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !hovered(mouseX, mouseY)) {
            return false;
        }
        listening = !listening;
        Theme.uiSound();
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode) {
        if (!listening) {
            return false;
        }
        ((KeybindSetting) setting).set(keyCode);
        listening = false;
        return true;
    }
}
