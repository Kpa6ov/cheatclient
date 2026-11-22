package com.he.cheatclient.gui.component;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

public class SliderComponent extends SettingComponent {
    private boolean dragging;
    private boolean editing;
    private boolean replaceOnType;
    private String buffer = "";

    public SliderComponent(NumberSetting setting) {
        super(setting);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        NumberSetting number = (NumberSetting) setting;
        if (editing) {
            drawLabel(context, textRenderer, buffer.isEmpty() ? "_" : buffer + "_", Theme.ACCENT);
        } else {
            drawLabel(context, textRenderer, number.displayValue(), Theme.TEXT);
        }
        int trackY = y + 8;
        int filled = (int) (width * number.ratio());
        Theme.rounded(context, x, trackY, width, 3, 1, Theme.SLIDER_BG);
        if (filled > 1) {
            Theme.rounded(context, x, trackY, filled, 3, 1, Theme.ACCENT);
        }
        int knobX = Math.max(x - 1, Math.min(x + width - 4, x + filled - 2));
        Theme.rounded(context, knobX, trackY - 1, 5, 5, 3, editing ? Theme.ACCENT : Theme.TEXT);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!hovered(mouseX, mouseY)) {
            if (editing) {
                commit();
            }
            return false;
        }
        if (button != 0) {
            return false;
        }
        if (editing) {
            commit();
            return true;
        }
        if (mouseY < y + 8) {
            editing = true;
            replaceOnType = true;
            buffer = ((NumberSetting) setting).displayValue();
            return true;
        }
        dragging = true;
        update(mouseX);
        return true;
    }

    @Override
    public void mouseDragged(double mouseX, double mouseY) {
        if (dragging) {
            update(mouseX);
        }
    }

    @Override
    public void mouseReleased(double mouseX, double mouseY) {
        dragging = false;
    }

    @Override
    public boolean keyPressed(int keyCode) {
        if (!editing) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            commit();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            editing = false;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (replaceOnType) {
                buffer = "";
                replaceOnType = false;
            } else if (!buffer.isEmpty()) {
                buffer = buffer.substring(0, buffer.length() - 1);
            }
            return true;
        }
        String character = characterFor(keyCode);
        if (character != null) {
            if (replaceOnType) {
                buffer = "";
                replaceOnType = false;
            }
            buffer += character;
        }
        return true;
    }

    private void commit() {
        editing = false;
        try {
            ((NumberSetting) setting).set(Double.parseDouble(buffer.replace(',', '.')));
        } catch (NumberFormatException ignored) {
            // blank or partial input keeps the old value
        }
    }

    private static String characterFor(int keyCode) {
        if (keyCode >= GLFW.GLFW_KEY_0 && keyCode <= GLFW.GLFW_KEY_9) {
            return String.valueOf((char) ('0' + keyCode - GLFW.GLFW_KEY_0));
        }
        if (keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_9) {
            return String.valueOf((char) ('0' + keyCode - GLFW.GLFW_KEY_KP_0));
        }
        if (keyCode == GLFW.GLFW_KEY_PERIOD || keyCode == GLFW.GLFW_KEY_KP_DECIMAL) {
            return ".";
        }
        if (keyCode == GLFW.GLFW_KEY_MINUS || keyCode == GLFW.GLFW_KEY_KP_SUBTRACT) {
            return "-";
        }
        return null;
    }

    private void update(double mouseX) {
        NumberSetting number = (NumberSetting) setting;
        double ratio = Math.max(0, Math.min(1, (mouseX - x) / width));
        number.set(number.min + ratio * (number.max - number.min));
    }
}
