package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Presets, custom accent, opacity and UI sounds. Changes apply live. */
public class ThemeScreen extends Screen {
    private int W = 400;
    private int H = 252;

    private static final int[] SWATCHES = {
            0xFF6BD98A, 0xFF5AD1C8, 0xFF5AC8E0, 0xFF5A8CE0, 0xFF7C7CF0, 0xFFA78BFA,
            0xFFD06BE0, 0xFFE06BA8, 0xFFE05A5A, 0xFFE08A5A, 0xFFE0C05A, 0xFFA0D95A
    };

    private final Screen parent;

    private int x;
    private int y;

    private int activeSlider = -1;
    private float hue;
    private float saturation;
    private float brightness;

    public ThemeScreen() {
        this(null);
    }

    public ThemeScreen(Screen parent) {
        super(Text.literal("Theme"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        W = Math.min(400, width-6);
        H = Math.min(252, height-4);
        x = (width - W) / 2;
        y = (height - H) / 2;
        syncHsb();
    }

    private void syncHsb() {
        float[] hsb = Theme.rgbToHsb(Theme.ACCENT);
        hue = hsb[0];
        saturation = hsb[1];
        brightness = hsb[2];
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UiFont.setScale(1f);
        context.fill(0, 0, width, height, 0x6A000000);
        Theme.panel(context, x, y, W, H, Theme.RADIUS + 2, Theme.BACKGROUND);

        UiFont.TAB_BOLD.draw(context, textRenderer, "Тема интерфейса", x + 14, y + 10, Theme.TEXT);
        drawRight(context, "Esc", x + W - 14, y + 11, Theme.TEXT_DIM);

        UiFont.BODY.draw(context, textRenderer, "Пресеты", x + 14, y + 29, Theme.TEXT_DIM);
        renderPresets(context, mouseX, mouseY);

        UiFont.BODY.draw(context, textRenderer, "Свой акцент", x + 14, y + 81, Theme.TEXT_DIM);
        String reset = "сбросить";
        int resetWidth = UiFont.BODY.width(textRenderer, reset);
        UiFont.BODY.draw(context, textRenderer, reset, x + W - 14 - resetWidth, y + 81,
                resetHovered(mouseX, mouseY) ? Theme.ACCENT : Theme.TEXT_DIM);
        renderSwatches(context);

        renderSlider(context, "H", 112, hue, Math.round(hue * 360) + "°", true);
        renderSlider(context, "S", 124, saturation, Math.round(saturation * 100) + "%", false);
        renderSlider(context, "B", 136, brightness, Math.round(brightness * 100) + "%", false);
        renderOpacity(context);
        renderSounds(context, mouseX, mouseY);
        renderUiScale(context);

        boolean resetHover = inside(mouseX, mouseY, x + 14, y + H - 32, 110, 20);
        drawButton(context, x + 14, y + H - 32, 110, 20, "По умолчанию", false, resetHover);
        boolean doneHover = inside(mouseX, mouseY, x + W - 104, y + H - 32, 90, 20);
        drawButton(context, x + W - 104, y + H - 32, 90, 20, "Готово", true, doneHover);

        String hint = W >= 350 ? "Применяется сразу" : "";
        UiFont.SMALL.drawCentered(context, textRenderer, hint, x + W / 2, y + H - 24, Theme.TEXT_DIM);
    }

    private void renderPresets(DrawContext context, int mouseX, int mouseY) {
        Theme.Preset[] presets = Theme.Preset.values();
        int cardWidth = (W - 28 - 24) / 5;
        for (int index = 0; index < presets.length; index++) {
            Theme.Preset value = presets[index];
            int cx = x + 14 + index * (cardWidth + 6);
            int cy = y + 39;
            boolean selected = Theme.preset == value;
            boolean hovered = inside(mouseX, mouseY, cx, cy, cardWidth, 32);
            int border = selected ? Theme.ACCENT : hovered ? Theme.mix(Theme.BORDER, Theme.TEXT, 0.2f) : Theme.BORDER;
            Theme.rounded(context, cx, cy, cardWidth, 32, Math.max(2, Theme.RADIUS - 2), border);
            Theme.rounded(context, cx + 1, cy + 1, cardWidth - 2, 30, Math.max(2, Theme.RADIUS - 3),
                    selected ? Theme.SURFACE_ALT : Theme.SURFACE);
            int accent = selected ? Theme.ACCENT : 0xFF000000 | value.accent;
            Theme.rounded(context, cx + 2, cy + 2, cardWidth - 4, 28, 4, 0xFF000000 | value.background);
            Theme.rounded(context, cx + 6, cy + 6, cardWidth - 12, 8, 2, 0xFF000000 | value.header);
            Theme.rounded(context, cx + 8, cy + 8, 14, 4, 2, accent);
            String label = value.label.split(" ")[0];
            UiFont.SMALL.drawCenteredY(context, textRenderer, UiFont.SMALL.trim(textRenderer, label, cardWidth - 4), cx + cardWidth / 2, cy + 22,
                    0xFF000000 | value.text);
        }
    }

    private void renderSwatches(DrawContext context) {
        int startX = x + (W - (SWATCHES.length * 18 - 4)) / 2;
        for (int index = 0; index < SWATCHES.length; index++) {
            int sx = startX + index * 18;
            int sy = y + 90;
            if ((Theme.ACCENT & 0xFFFFFF) == (SWATCHES[index] & 0xFFFFFF)) {
                Theme.rounded(context, sx - 1, sy - 1, 16, 16, 4, Theme.TEXT);
            }
            Theme.rounded(context, sx, sy, 14, 14, 3, SWATCHES[index]);
        }
    }

    private void renderSlider(DrawContext context, String label, int rowY, float ratio, String value, boolean hueGradient) {
        int trackX = x + 34;
        int trackWidth = W - 92;
        int trackY = y + rowY + 4;
        UiFont.BODY.draw(context, textRenderer, label, x + 14, y + rowY + 2, Theme.TEXT_DIM);
        if (hueGradient) {
            for (int i = 0; i < trackWidth; i += 2) {
                context.fill(trackX + i, trackY, trackX + Math.min(i + 2, trackWidth), trackY + 3,
                        Theme.hsbToRgb(i / (float) trackWidth, 0.9f, 0.95f));
            }
        } else {
            Theme.rounded(context, trackX, trackY, trackWidth, 3, 1, Theme.SLIDER_BG);
            int filled = Math.round(trackWidth * ratio);
            if (filled > 1) {
                Theme.rounded(context, trackX, trackY, filled, 3, 1, Theme.ACCENT);
            }
        }
        drawKnob(context, trackX, trackY, trackWidth, ratio);
        drawRight(context, value, x + W - 14, y + rowY + 2, Theme.TEXT);
    }

    private void renderOpacity(DrawContext context) {
        int rowY = y + 152;
        int trackX = x + 150;
        int trackWidth = W - 208;
        int trackY = rowY + 4;
        UiFont.BODY.draw(context, textRenderer, "Прозрачность фона", x + 14, rowY + 2, Theme.TEXT_DIM);
        Theme.rounded(context, trackX, trackY, trackWidth, 3, 1, Theme.SLIDER_BG);
        float ratio = (Theme.opacity - 0.70f) / 0.30f;
        int filled = Math.round(trackWidth * ratio);
        if (filled > 1) {
            Theme.rounded(context, trackX, trackY, filled, 3, 1, Theme.ACCENT);
        }
        drawKnob(context, trackX, trackY, trackWidth, ratio);
        drawRight(context, Math.round(Theme.opacity * 100) + "%", x + W - 14, rowY + 2, Theme.TEXT);
    }

    private void renderUiScale(DrawContext context) {
        int rowY = y + 188;
        int trackX = x + 150;
        int trackWidth = W - 208;
        int trackY = rowY + 4;
        UiFont.BODY.draw(context, textRenderer, "Масштаб интерфейса", x + 14, rowY + 2, Theme.TEXT_DIM);
        Theme.rounded(context, trackX, trackY, trackWidth, 3, 1, Theme.SLIDER_BG);
        float ratio = (Theme.uiScale - 0.80f) / 0.50f;
        int filled = Math.round(trackWidth * ratio);
        if (filled > 1) {
            Theme.rounded(context, trackX, trackY, filled, 3, 1, Theme.ACCENT);
        }
        drawKnob(context, trackX, trackY, trackWidth, ratio);
        drawRight(context, Math.round(Theme.uiScale * 100) + "%", x + W - 14, rowY + 2, Theme.TEXT);
    }

    private void renderSounds(DrawContext context, int mouseX, int mouseY) {
        int rowY = y + 170;
        UiFont.BODY.draw(context, textRenderer, "Звуки интерфейса", x + 14, rowY + 3, Theme.TEXT_DIM);
        drawRight(context, Theme.sounds ? "вкл" : "выкл", x + W - 52, rowY + 3, Theme.TEXT_DIM);
        int tx = x + W - 44;
        int ty = rowY + 1;
        boolean hovered = inside(mouseX, mouseY, tx, ty, 30, 12);
        Theme.rounded(context, tx, ty, 30, 12, 6, Theme.sounds ? Theme.ACCENT : Theme.SLIDER_BG);
        Theme.circle(context, Theme.sounds ? tx + 19 : tx + 6, ty + 6, 3,
                Theme.sounds ? 0xFF0E0F12 : (hovered ? Theme.TEXT : Theme.TEXT_DIM));
    }

    private void drawKnob(DrawContext context, int trackX, int trackY, int trackWidth, float ratio) {
        float knobX = trackX + trackWidth * Math.max(0, Math.min(1, ratio));
        Theme.circle(context, knobX, trackY + 1.5f, 7.5f, Theme.alpha(Theme.ACCENT, 40));
        Theme.circle(context, knobX, trackY + 1.5f, 4.5f, Theme.ACCENT);
    }

    private void drawButton(DrawContext context, int bx, int by, int bw, int bh, String label, boolean primary, boolean hovered) {
        int fill = primary ? Theme.ACCENT : Theme.SURFACE;
        if (hovered) {
            fill = Theme.mix(fill, 0xFFFFFFFF, primary ? 0.14f : 0.06f);
        }
        Theme.rounded(context, bx, by, bw, bh, Math.max(2, Theme.RADIUS - 2), fill);
        int color = primary ? 0xFF0B0C0F : Theme.TEXT;
        UiFont.BODY.drawCentered(context, textRenderer, label, bx + bw / 2, by + (bh - 9) / 2, color);
    }

    private void drawRight(DrawContext context, String value, int right, int top, int color) {
        UiFont.BODY.drawRight(context, textRenderer, value, right, top, color);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mouseX = click.x();
        double mouseY = click.y();

        int cardWidth = (W - 28 - 24) / 5;
        for (int index = 0; index < Theme.Preset.values().length; index++) {
            if (inside(mouseX, mouseY, x + 14 + index * (cardWidth + 6), y + 39, cardWidth, 32)) {
                int custom = Theme.accentOverride;
                Theme.setPreset(Theme.Preset.values()[index]);
                if (custom != 0) Theme.setAccent(custom);
                syncHsb();
                Theme.uiSound();
                return true;
            }
        }

        int swatchX = x + (W - (SWATCHES.length * 18 - 4)) / 2;
        for (int index = 0; index < SWATCHES.length; index++) {
            if (inside(mouseX, mouseY, swatchX + index * 18, y + 90, 14, 14)) {
                Theme.setAccent(SWATCHES[index]);
                syncHsb();
                Theme.uiSound();
                return true;
            }
        }

        if (resetHovered(mouseX, mouseY)) {
            Theme.resetAccent();
            syncHsb();
            Theme.uiSound();
            return true;
        }

        int slider = sliderAt(mouseX, mouseY);
        if (slider >= 0) {
            activeSlider = slider;
            updateSlider(mouseX);
            Theme.uiSound();
            return true;
        }

        if (inside(mouseX, mouseY, x + W - 44, y + 171, 30, 12)) {
            Theme.sounds = !Theme.sounds;
            if (Theme.sounds) {
                Theme.uiSound();
            }
            return true;
        }

        if (inside(mouseX, mouseY, x + 14, y + H - 32, 110, 20)) {
            Theme.setPreset(Theme.Preset.MINT);
            Theme.setOpacity(0.92f);
            Theme.sounds = true;
            syncHsb();
            Theme.uiSound();
            return true;
        }

        if (inside(mouseX, mouseY, x + W - 104, y + H - 32, 90, 20)) {
            close();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (activeSlider >= 0) {
            updateSlider(click.x());
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        activeSlider = -1;
        return super.mouseReleased(click);
    }

    private void updateSlider(double mouseX) {
        switch (activeSlider) {
            case 0, 1, 2 -> {
                float ratio = ratio(mouseX, x + 34, W - 92);
                if (activeSlider == 0) {
                    hue = ratio;
                } else if (activeSlider == 1) {
                    saturation = ratio;
                } else {
                    brightness = ratio;
                }
                Theme.setAccent(Theme.hsbToRgb(hue, saturation, brightness));
            }
            case 3 -> Theme.setOpacity(0.70f + ratio(mouseX, x + 150, W - 208) * 0.30f);
            case 4 -> Theme.setUiScale(0.80f + ratio(mouseX, x + 150, W - 208) * 0.50f);
            default -> {
            }
        }
    }

    private static float ratio(double mouseX, int trackX, int trackWidth) {
        return (float) Math.max(0, Math.min(1, (mouseX - trackX) / trackWidth));
    }

    private int sliderAt(double mouseX, double mouseY) {
        if (inside(mouseX, mouseY, x + 34, y + 112, W - 92, 12)) {
            return 0;
        }
        if (inside(mouseX, mouseY, x + 34, y + 124, W - 92, 12)) {
            return 1;
        }
        if (inside(mouseX, mouseY, x + 34, y + 136, W - 92, 12)) {
            return 2;
        }
        if (inside(mouseX, mouseY, x + 150, y + 152, W - 208, 12)) {
            return 3;
        }
        if (inside(mouseX, mouseY, x + 150, y + 188, W - 208, 12)) {
            return 4;
        }
        return -1;
    }

    private boolean resetHovered(double mouseX, double mouseY) {
        int resetWidth = UiFont.BODY.width(textRenderer, "сбросить");
        return inside(mouseX, mouseY, x + W - 18 - resetWidth, y + 79, resetWidth + 4, 13);
    }

    private static boolean inside(double mouseX, double mouseY, int rx, int ry, int rw, int rh) {
        return mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + rh;
    }

    @Override
    public void close() {
        CheatClient.CONFIG.save();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
