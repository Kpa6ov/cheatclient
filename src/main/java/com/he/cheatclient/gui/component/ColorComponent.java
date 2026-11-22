package com.he.cheatclient.gui.component;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.setting.ColorSetting;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

public class ColorComponent extends SettingComponent {
    private static final int ROW_HEIGHT = 11;
    private static final String[] LABELS = {"R", "G", "B", "A"};

    private int draggingChannel = -1;

    public ColorComponent(ColorSetting setting) {
        super(setting);
    }

    @Override
    public int height() {
        return ROW_HEIGHT * 5;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        ColorSetting color = (ColorSetting) setting;
        context.drawTextWithShadow(textRenderer, Text.literal(trimmedName(textRenderer)), x, y, Theme.TEXT_DIM);
        Theme.rounded(context, x + width - 14, y + 1, 12, 8, 2, Theme.BORDER);
        Theme.rounded(context, x + width - 13, y + 2, 10, 6, 1, color.get());

        for (int channel = 0; channel < 4; channel++) {
            int rowY = y + ROW_HEIGHT * (channel + 1);
            int value = switch (channel) {
                case 0 -> color.red();
                case 1 -> color.green();
                case 2 -> color.blue();
                default -> color.alpha();
            };
            context.drawTextWithShadow(textRenderer, Text.literal(LABELS[channel]), x, rowY + 2, Theme.TEXT_DIM);

            int barX = x + 9;
            int barWidth = width - 30;
            context.fill(barX, rowY + 4, barX + barWidth, rowY + 7, Theme.SLIDER_BG);
            int filled = (int) (barWidth * (value / 255.0));
            context.fill(barX, rowY + 4, barX + filled, rowY + 7, channelColor(channel));
            context.drawTextWithShadow(textRenderer, Text.literal(String.valueOf(value)), x + width - 18, rowY + 2, Theme.TEXT);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || mouseX < x || mouseX >= x + width || mouseY < y + ROW_HEIGHT || mouseY >= y + height()) {
            return false;
        }
        draggingChannel = Math.min(3, (int) ((mouseY - y - ROW_HEIGHT) / ROW_HEIGHT));
        update(mouseX);
        return true;
    }

    @Override
    public void mouseDragged(double mouseX, double mouseY) {
        if (draggingChannel >= 0) {
            update(mouseX);
        }
    }

    @Override
    public void mouseReleased(double mouseX, double mouseY) {
        draggingChannel = -1;
    }

    private void update(double mouseX) {
        int barX = x + 9;
        int barWidth = width - 30;
        double ratio = Math.max(0, Math.min(1, (mouseX - barX) / barWidth));
        ((ColorSetting) setting).setChannel(draggingChannel, (int) Math.round(ratio * 255));
    }

    private static int channelColor(int channel) {
        return switch (channel) {
            case 0 -> 0xFFFF5555;
            case 1 -> 0xFF55FF55;
            case 2 -> 0xFF5555FF;
            default -> 0xFFFFFFFF;
        };
    }
}
