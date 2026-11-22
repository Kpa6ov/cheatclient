package com.he.cheatclient.gui.component;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.Setting;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

public abstract class SettingComponent {
    public final Setting<?> setting;

    protected int x;
    protected int y;
    protected int width;

    protected SettingComponent(Setting<?> setting) {
        this.setting = setting;
    }

    public static SettingComponent create(Setting<?> setting) {
        if (setting instanceof BoolSetting bool) {
            return new BoolComponent(bool);
        }
        if (setting instanceof NumberSetting number) {
            return new SliderComponent(number);
        }
        if (setting instanceof ModeSetting mode) {
            return new ModeComponent(mode);
        }
        if (setting instanceof ColorSetting color) {
            return new ColorComponent(color);
        }
        if (setting instanceof KeybindSetting keybind) {
            return new KeybindComponent(keybind);
        }
        return null;
    }

    public void setBounds(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
    }

    public int height() {
        return 12;
    }

    public abstract void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer);

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    public void mouseReleased(double mouseX, double mouseY) {
    }

    public void mouseDragged(double mouseX, double mouseY) {
    }

    public boolean keyPressed(int keyCode) {
        return false;
    }

    protected String trimmedName(TextRenderer textRenderer) {
        return textRenderer.trimToWidth(setting.name, Math.max(10, width - 36));
    }

    protected void drawLabel(DrawContext context, TextRenderer textRenderer, String value, int color) {
        context.drawTextWithShadow(textRenderer, Text.literal(trimmedName(textRenderer)), x, y + 1, Theme.TEXT_DIM);
        int valueWidth = textRenderer.getWidth(value);
        context.drawTextWithShadow(textRenderer, Text.literal(value), x + width - valueWidth, y + 1, color);
    }

    protected boolean hovered(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }
}
