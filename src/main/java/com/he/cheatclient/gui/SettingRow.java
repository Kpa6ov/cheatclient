package com.he.cheatclient.gui;

import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.setting.StringListSetting;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/** One module setting, drawn as a mockup-style row. */
final class SettingRow {
    private static final int[] CHANNEL_COLORS = {0xFFE05A5A, 0xFF6BD98A, 0xFF5A8CE0, 0xFFE8E8EC};

    private final Setting<?> setting;
    private int x;
    private int y;
    private int w;
    private int baseH;
    private int labelW;
    private int valueW;
    private int trackX;
    private int trackY;
    private int trackW;
    private final int[] channelX = new int[4];
    private final int[] channelY = new int[4];
    private final int[] channelW = new int[4];
    private final Anim hover = new Anim(0f, 120f);
    private final Anim check = new Anim(0f, 160f);
    private GuiMetrics m = GuiMetrics.of(1f);

    private boolean colorOpen;
    private boolean numberDrag;
    private int dragChannel = -1;
    private boolean listening;

    SettingRow(Setting<?> setting) {
        this.setting = setting;
    }

    void layout(int x, int y, int w, GuiMetrics m) {
        this.m = m;
        this.x = x;
        this.y = y;
        this.w = w;
        this.baseH = m.rowH;
        this.labelW = GuiMetrics.clamp(Math.round(w * 0.36f), m.dp(54), m.dp(106));
        this.valueW = m.dp(30);
        this.trackX = x + labelW + m.dp(9);
        this.trackW = Math.max(m.dp(20), w - labelW - valueW - m.dp(18));
        this.trackY = y + baseH / 2 - m.dp(3) / 2;
        int channelH = channelHeight();
        for (int i = 0; i < 4; i++) {
            channelX[i] = x + m.dp(12);
            channelW[i] = Math.max(m.dp(18), w - m.dp(12) - valueW - m.dp(9));
            channelY[i] = y + baseH + i * channelH + channelH / 2 - m.dp(1);
        }
    }

    private int channelHeight() {
        return Math.max(m.dp(11), m.rowH - m.dp(2));
    }

    int height(GuiMetrics m) {
        if (setting instanceof ColorSetting && colorOpen) {
            return baseH + 4 * channelHeight() + m.dp(2);
        }
        return baseH;
    }

    void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        boolean hovered = inside(mouseX, mouseY, x, y, w, baseH);
        hover.target(hovered ? 1f : 0f);
        float hoverValue = hover.value();
        if (hoverValue > 0.01f) {
            int baseAlpha = (Theme.MODULE_HOVER >>> 24) & 0xFF;
            Theme.rounded(context, x, y, w, baseH, m.radius(2),
                    Theme.alpha(Theme.MODULE_HOVER, Math.round(baseAlpha * hoverValue)));
        }

        String label = UiFont.BODY.trim(textRenderer, setting.name, labelW);
        int textBaseline = UiFont.BODY.baselineInBox(y, baseH);

        if (setting instanceof BoolSetting bool) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            int checkSize = m.dp(13);
            check.target(bool.get() ? 1f : 0f);
            float checkValue = check.value();
            drawCheck(context, x + w - checkSize, y + (baseH - checkSize) / 2, checkSize, checkValue);
            return;
        }
        if (setting instanceof NumberSetting number) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            drawSlider(context, trackX, trackY, trackW, number.ratio());
            String value = UiFont.BODY.trim(textRenderer, numberValue(number), valueW);
            drawRight(context, textRenderer, value, x + w, textBaseline, Theme.TEXT);
            return;
        }
        if (setting instanceof ModeSetting mode) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            String value = UiFont.BODY.trim(textRenderer, mode.displayValue(), valueW);
            drawRight(context, textRenderer, value, x + w, textBaseline,
                    hovered ? Theme.ACCENT : Theme.TEXT);
            return;
        }
        if (setting instanceof KeybindSetting bind) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            String value = UiFont.BODY.trim(textRenderer,
                    listening ? "..." : bind.displayValue(), valueW);
            drawRight(context, textRenderer, value, x + w, textBaseline,
                    listening ? Theme.ACCENT : Theme.TEXT);
            return;
        }
        if (setting instanceof ColorSetting color) {
            UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
            int swatchW = m.dp(13);
            int swatchH = m.dp(9);
            int swatchX = x + w - swatchW;
            int swatchY = y + (baseH - swatchH) / 2;
            Theme.rounded(context, swatchX, swatchY, swatchW, swatchH, m.radius(2), Theme.BORDER);
            Theme.rounded(context, swatchX + 1, swatchY + 1, swatchW - 2, swatchH - 2,
                    m.radius(1), color.get());
            if (colorOpen) {
                renderChannels(context, textRenderer, color, mouseX, mouseY);
            }
            return;
        }

        UiFont.BODY.drawBaseline(context, textRenderer, label, x, textBaseline, Theme.TEXT_DIM);
        String value = setting instanceof StringListSetting list
                ? list.get().size() + " записей"
                : setting.displayValue();
        value = UiFont.BODY.trim(textRenderer, value, valueW);
        drawRight(context, textRenderer, value, x + w, textBaseline, Theme.TEXT_DIM);
    }

    private void renderChannels(DrawContext context, TextRenderer textRenderer, ColorSetting color, int mouseX, int mouseY) {
        String[] names = {"R", "G", "B", "A"};
        int channelH = channelHeight();
        for (int i = 0; i < 4; i++) {
            int top = y + baseH + i * channelH;
            int channelBaseline = UiFont.SMALL.baselineInBox(top, channelH);
            UiFont.SMALL.drawBaseline(context, textRenderer, names[i], x + m.dp(2), channelBaseline,
                    CHANNEL_COLORS[i] == 0xFFE8E8EC ? Theme.TEXT_DIM : CHANNEL_COLORS[i]);
            int value = channelValue(color, i);
            float ratio = value / 255f;
            drawSlider(context, channelX[i], channelY[i], channelW[i], ratio);
            if (dragChannel == i) {
                int halo = m.dp(7);
                Theme.rounded(context, channelX[i] + Math.round(channelW[i] * ratio) - m.dp(1),
                        channelY[i] - m.dp(2), halo, halo, m.radius(3), Theme.alpha(Theme.ACCENT, 40));
            }
            drawRight(context, textRenderer, String.valueOf(value), x + w, channelBaseline, Theme.TEXT);
        }
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!inside(mouseX, mouseY, x, y, w, heightForClick())) {
            return false;
        }
        if (setting instanceof ColorSetting color && colorOpen) {
            for (int i = 0; i < 4; i++) {
                if (inside(mouseX, mouseY, channelX[i], channelY[i] - m.dp(4), channelW[i], m.dp(9))) {
                    dragChannel = i;
                    setColorChannel(color, i, mouseX);
                    return true;
                }
            }
        }
        if (mouseY >= y + baseH) {
            return true;
        }
        if (setting instanceof BoolSetting bool) {
            if (button == 0) {
                bool.toggle();
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof NumberSetting number) {
            if (button == 0) {
                numberDrag = true;
                setNumber(number, mouseX);
            }
            return true;
        }
        if (setting instanceof ModeSetting mode) {
            if (button == 0) {
                mode.cycle();
                Theme.uiSound();
            } else if (button == 1) {
                String[] modes = mode.modes();
                mode.set(modes[(mode.index() + modes.length - 1) % modes.length]);
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof KeybindSetting) {
            if (button == 0) {
                listening = !listening;
                Theme.uiSound();
            }
            return true;
        }
        if (setting instanceof ColorSetting) {
            if (button == 0) {
                colorOpen = !colorOpen;
                Theme.uiSound();
            }
            return true;
        }
        return true;
    }

    boolean mouseDragged(double mouseX, double mouseY) {
        if (setting instanceof NumberSetting number && numberDrag) {
            setNumber(number, mouseX);
            return true;
        }
        if (setting instanceof ColorSetting color && dragChannel >= 0) {
            setColorChannel(color, dragChannel, mouseX);
            return true;
        }
        return false;
    }

    void mouseReleased() {
        numberDrag = false;
        dragChannel = -1;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (setting instanceof NumberSetting number && inside(mouseX, mouseY, x, y, w, baseH)) {
            double step = number.step >= 1 ? 1 : number.step > 0 ? number.step : (number.max - number.min) / 100.0;
            number.set(number.get() + step * Math.signum(amount));
            return true;
        }
        return false;
    }

    boolean keyPressed(KeyInput input) {
        if (!listening || !(setting instanceof KeybindSetting bind)) {
            return false;
        }
        listening = false;
        int key = input.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            return true;
        }
        bind.set(key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE
                ? GLFW.GLFW_KEY_UNKNOWN
                : key);
        Theme.uiSound();
        return true;
    }

    void cancelInteractions() {
        listening = false;
        numberDrag = false;
        dragChannel = -1;
    }

    boolean isListening() {
        return listening;
    }

    private int heightForClick() {
        if (setting instanceof ColorSetting && colorOpen) {
            return baseH + 4 * channelHeight() + m.dp(2);
        }
        return baseH;
    }

    private void setNumber(NumberSetting number, double mouseX) {
        float ratio = (float) Math.max(0, Math.min(1, (mouseX - trackX) / (double) trackW));
        number.set(number.min + ratio * (number.max - number.min));
    }

    private void setColorChannel(ColorSetting color, int channel, double mouseX) {
        float ratio = (float) Math.max(0, Math.min(1,
                (mouseX - channelX[channel]) / (double) channelW[channel]));
        color.setChannel(channel, Math.round(ratio * 255));
    }

    private static int channelValue(ColorSetting color, int channel) {
        return switch (channel) {
            case 0 -> color.red();
            case 1 -> color.green();
            case 2 -> color.blue();
            default -> color.alpha();
        };
    }

    private void drawSlider(DrawContext context, int x, int y, int width, float ratio) {
        int thickness = Math.max(1, m.dp(3));
        int radius = m.radius(1);
        Theme.rounded(context, x, y, width, thickness, radius, Theme.SLIDER_BG);
        int filled = Math.round(width * Math.max(0, Math.min(1, ratio)));
        if (filled > 2) {
            Theme.rounded(context, x, y, filled, thickness, radius, Theme.ACCENT);
        }
        int knobSize = m.dp(14);
        float knobRadius = knobSize / 2f;
        float knobX = Math.max(x + knobRadius, Math.min(x + width - knobRadius, x + filled));
        Theme.knob(context, Math.round(knobX), y + thickness / 2, knobSize, Theme.ACCENT);
    }

    private void drawCheck(DrawContext context, int x, int y, int size, float value) {
        int radius = m.radius(Theme.RADIUS <= 2 ? 1 : 3);
        Theme.rounded(context, x, y, size, size, radius,
                Theme.mix(Theme.SLIDER_BG, Theme.ACCENT, value));
        if (value < 0.99f) {
            Theme.border(context, x, y, size, size, radius,
                    Theme.alpha(Theme.TEXT_DIM, Math.round(80f * (1f - value))));
        }
        Theme.check(context, x + 1, y + 1, Math.max(1, size - 2),
                Theme.alpha(0xFF0B0C0F, Math.round(255f * value)));
    }

    private static String numberValue(NumberSetting number) {
        if (number.step >= 1) {
            return String.valueOf(Math.round(number.get()));
        }
        return String.format(Locale.ROOT, number.step >= 0.1 ? "%.1f" : "%.2f", number.get());
    }

    private static void drawRight(DrawContext context, TextRenderer textRenderer, String value,
                                  int right, float baselineY, int color) {
        UiFont.BODY.drawRightBaseline(context, textRenderer, value, right, baselineY, color);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
