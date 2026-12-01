package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Edits a single-line string setting. */
public class TextInputScreen extends Screen {
    private static final int W = 400;
    private static final int H = 132;
    private static final int BUTTON_W = 90;
    private static final int BUTTON_H = 20;

    private final Screen parent;
    private final TextSetting setting;
    private final NumberSetting number;
    private final String title;

    private int x;
    private int y;

    private TextFieldWidget field;

    public TextInputScreen(Screen parent, TextSetting setting) {
        super(Text.literal(setting.name));
        this.parent = parent;
        this.setting = setting;
        this.number = null;
        this.title = setting.name;
    }

    /** Exact numeric entry: a slider cannot reach 2.85 on a 0.1 grid. */
    public TextInputScreen(Screen parent, NumberSetting setting) {
        super(Text.literal(setting.name));
        this.parent = parent;
        this.setting = null;
        this.number = setting;
        this.title = setting.name;
    }

    private String initialValue() {
        if (setting != null) {
            return setting.get();
        }
        if (number.step >= 1) {
            return String.valueOf(Math.round(number.get()));
        }
        return String.format(java.util.Locale.ROOT,
                number.step >= 0.1 ? "%.1f" : "%.2f", number.get());
    }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = Math.max(4, (height - H) / 2);

        field = new TextFieldWidget(textRenderer, x + 14, y + 54, W - 28, 20,
                Text.literal(title));
        field.setMaxLength(256);
        field.setText(initialValue());
        field.setCursorToEnd(false);
        field.setDrawsBackground(false);
        field.setEditableColor(Theme.TEXT);
        field.setUneditableColor(Theme.TEXT_DIM);
        field.setTextShadow(false);
        addDrawableChild(field);
        setInitialFocus(field);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UiFont.setScale(1f);
        context.fill(0, 0, width, height, 0x6A000000);
        Theme.panel(context, x, y, W, H, Theme.RADIUS + 2, Theme.BACKGROUND);

        UiFont.TAB_BOLD.draw(context, textRenderer, title, x + 14, y + 10, Theme.TEXT);
        drawRight(context, "Esc", x + W - 14, y + 11, Theme.TEXT_DIM);
        UiFont.SMALL.draw(context, textRenderer,
                "Enter — сохранить, Esc — отмена, пустое значение допустимо",
                x + 14, y + 31, Theme.TEXT_DIM);

        int fieldY = y + 54;
        int fieldW = W - 28;
        Theme.rounded(context, x + 14, fieldY, fieldW, 20, Math.max(2, Theme.RADIUS - 2),
                Theme.SURFACE);
        Theme.border(context, x + 14, fieldY, fieldW, 20, Math.max(2, Theme.RADIUS - 2),
                field.isFocused() ? Theme.ACCENT : Theme.BORDER);

        drawSaveButton(context, mouseX, mouseY);
        super.render(context, mouseX, mouseY, delta);
    }

    private void drawSaveButton(DrawContext context, int mouseX, int mouseY) {
        int bx = saveX();
        int by = saveY();
        boolean hovered = inside(mouseX, mouseY, bx, by, BUTTON_W, BUTTON_H);
        int fill = hovered ? Theme.mix(Theme.ACCENT, 0xFFFFFFFF, 0.14f) : Theme.ACCENT;
        Theme.rounded(context, bx, by, BUTTON_W, BUTTON_H, Math.max(2, Theme.RADIUS - 2), fill);
        UiFont.BODY.drawCentered(context, textRenderer, "Сохранить",
                bx + BUTTON_W / 2, by + (BUTTON_H - 9) / 2, 0xFF0B0C0F);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (inside(click.x(), click.y(), saveX(), saveY(), BUTTON_W, BUTTON_H)) {
            commit();
            return true;
        }
        if (inside(click.x(), click.y(), x, y, W, H)) {
            return super.mouseClicked(click, doubled);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            commit();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }

    private void commit() {
        String raw = field.getText().trim();
        if (number != null) {
            try {
                String normalized = raw.replace(',', '.');
                if (!normalized.isEmpty()) {
                    number.set(Double.parseDouble(normalized));
                }
            } catch (NumberFormatException ignored) {
                // Keep the previous value on garbage input instead of writing NaN.
                Theme.uiSound();
                close();
                return;
            }
        } else {
            setting.set(field.getText());
        }
        if (CheatClient.CONFIG != null) {
            CheatClient.CONFIG.save();
        }
        Theme.uiSound();
        close();
    }

    private int saveX() {
        return x + W - 14 - BUTTON_W;
    }

    private int saveY() {
        return y + H - 38;
    }

    private void drawRight(DrawContext context, String value, int right, int top, int color) {
        UiFont.BODY.drawRight(context, textRenderer, value, right, top, color);
    }

    private static boolean inside(double mouseX, double mouseY, int rx, int ry, int rw, int rh) {
        return mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + rh;
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
