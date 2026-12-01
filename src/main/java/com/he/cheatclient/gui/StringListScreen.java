package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.setting.StringListSetting;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Add, edit and remove entries of a StringListSetting. */
public class StringListScreen extends Screen {
    private static final int W = 400;
    private static final int H = 236;
    private static final int ROW_H = 20;
    private static final int VISIBLE_ROWS = 6;

    private final Screen parent;
    private final StringListSetting setting;

    private int x;
    private int y;
    private int listY;
    private int scroll;
    private int editing = -1;

    private TextFieldWidget field;

    public StringListScreen(Screen parent, StringListSetting setting) {
        super(Text.literal(setting.name));
        this.parent = parent;
        this.setting = setting;
    }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = Math.max(4, (height - H) / 2);
        listY = y + 54;

        field = new TextFieldWidget(textRenderer, x + 14, y + H - 38, W - 106, 18,
                Text.literal(setting.name));
        field.setMaxLength(240);
        field.setPlaceholder(Text.literal("шаблон или текст"));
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

        UiFont.TAB_BOLD.draw(context, textRenderer, setting.name, x + 14, y + 10, Theme.TEXT);
        drawRight(context, "Esc", x + W - 14, y + 11, Theme.TEXT_DIM);
        String subtitle = UiFont.SMALL.trim(textRenderer,
                "Enter — сохранить строку, клик по строке — изменить", W - 28);
        UiFont.SMALL.draw(context, textRenderer, subtitle, x + 14, y + 29, Theme.TEXT_DIM);

        renderList(context, mouseX, mouseY);

        String hint = editing >= 0 ? "Редактирование: Enter сохранит изменения" : "Список применяется модулем сразу";
        UiFont.SMALL.draw(context, textRenderer, hint, x + 14, y + H - 54, Theme.TEXT_DIM);

        drawAddButton(context, mouseX, mouseY);

        int fieldY = y + H - 38;
        int fieldW = W - 106;
        Theme.rounded(context, x + 14, fieldY, fieldW, 18, Math.max(2, Theme.RADIUS - 2), Theme.SURFACE);
        Theme.border(context, x + 14, fieldY, fieldW, 18, Math.max(2, Theme.RADIUS - 2),
                field.isFocused() ? Theme.ACCENT : Theme.BORDER);
        super.render(context, mouseX, mouseY, delta);
    }

    private void renderList(DrawContext context, int mouseX, int mouseY) {
        List<String> values = setting.get();
        int listX = x + 14;
        int listW = W - 28;
        int listH = VISIBLE_ROWS * ROW_H;
        int maxScroll = Math.max(0, values.size() - VISIBLE_ROWS);
        scroll = Math.max(0, Math.min(maxScroll, scroll));

        if (values.isEmpty()) {
            Theme.rounded(context, listX, listY, listW, ROW_H, Math.max(2, Theme.RADIUS - 2), Theme.SURFACE);
            UiFont.SMALL.drawCentered(context, textRenderer, "Список пуст", listX + listW / 2,
                    listY + 6, Theme.TEXT_DIM);
            return;
        }

        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int index = scroll + row;
            if (index >= values.size()) {
                break;
            }
            int rowY = listY + row * ROW_H;
            boolean hovered = inside(mouseX, mouseY, listX, rowY, listW, ROW_H - 2);
            boolean selected = index == editing;
            int fill = selected ? Theme.SURFACE_ALT : hovered ? Theme.MODULE_HOVER : Theme.SURFACE;
            Theme.rounded(context, listX, rowY, listW, ROW_H - 2, Math.max(2, Theme.RADIUS - 2), fill);

            if (selected) {
                Theme.rounded(context, listX, rowY, 2, ROW_H - 2, 1, Theme.ACCENT);
            }

            String number = (index + 1) + ".";
            UiFont.SMALL.draw(context, textRenderer, number, listX + 8, rowY + 6, Theme.TEXT_DIM);

            int valueX = listX + 29;
            int valueW = listW - 29 - 24;
            String value = UiFont.BODY.trim(textRenderer, values.get(index), valueW);
            UiFont.BODY.draw(context, textRenderer, value, valueX, rowY + 5, Theme.TEXT);

            boolean removeHovered = removeHovered(index, mouseX, mouseY);
            drawRight(context, "×", listX + listW - 8, rowY + 5,
                    removeHovered ? Theme.DANGER : Theme.TEXT_DIM);
        }

        if (maxScroll > 0) {
            int trackX = x + W - 13;
            int trackH = listH;
            int thumbH = Math.max(12, Math.round(trackH * (float) VISIBLE_ROWS / values.size()));
            int thumbY = listY + Math.round((trackH - thumbH) * (float) scroll / maxScroll);
            Theme.rounded(context, trackX, listY, 3, trackH, 1, Theme.SLIDER_BG);
            Theme.rounded(context, trackX, thumbY, 3, thumbH, 1, Theme.ACCENT);
        }
    }

    private void drawAddButton(DrawContext context, int mouseX, int mouseY) {
        int bw = 70;
        int bh = 18;
        int bx = x + W - 14 - bw;
        int by = y + H - 38;
        boolean hovered = inside(mouseX, mouseY, bx, by, bw, bh);
        int fill = hovered ? Theme.mix(Theme.ACCENT, 0xFFFFFFFF, 0.14f) : Theme.ACCENT;
        Theme.rounded(context, bx, by, bw, bh, Math.max(2, Theme.RADIUS - 2), fill);
        UiFont.BODY.drawCentered(context, textRenderer, editing >= 0 ? "Сохранить" : "Добавить",
                bx + bw / 2, by + (bh - 9) / 2, 0xFF0B0C0F);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mouseX = click.x();
        double mouseY = click.y();

        int row = rowAt(mouseX, mouseY);
        if (row >= 0) {
            if (removeHovered(row, mouseX, mouseY)) {
                remove(row);
            } else {
                edit(row);
            }
            return true;
        }

        int bw = 70;
        int bh = 18;
        int bx = x + W - 14 - bw;
        int by = y + H - 38;
        if (inside(mouseX, mouseY, bx, by, bw, bh)) {
            commit();
            return true;
        }

        if (inside(mouseX, mouseY, x + 14, listY, W - 28, VISIBLE_ROWS * ROW_H)) {
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (inside(mouseX, mouseY, x + 14, listY, W - 28, VISIBLE_ROWS * ROW_H)) {
            int maxScroll = Math.max(0, setting.get().size() - VISIBLE_ROWS);
            if (maxScroll > 0) {
                scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(verticalAmount)));
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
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
        String value = field.getText().trim();
        if (value.isEmpty()) {
            return;
        }

        List<String> values = new ArrayList<>(setting.get());
        int previousEdit = editing;
        if (editing >= 0 && editing < values.size()) {
            values.set(editing, value);
        } else {
            values.add(value);
        }
        setting.set(values);
        persist();

        field.setText("");
        editing = -1;
        if (previousEdit >= 0) {
            ensureVisible(previousEdit, values.size());
        } else {
            scroll = Math.max(0, values.size() - VISIBLE_ROWS);
        }
        Theme.uiSound();
    }

    private void edit(int index) {
        editing = index;
        field.setText(setting.get().get(index));
        field.setCursorToEnd(false);
        setFocused(field);
        field.setFocused(true);
        Theme.uiSound();
    }

    private void remove(int index) {
        List<String> values = new ArrayList<>(setting.get());
        if (index < 0 || index >= values.size()) {
            return;
        }
        values.remove(index);
        setting.set(values);
        persist();

        if (editing == index) {
            editing = -1;
            field.setText("");
        } else if (editing > index) {
            editing--;
        }
        ensureVisible(index, values.size());
        Theme.uiSound();
    }

    private void ensureVisible(int index, int size) {
        if (index < scroll) {
            scroll = index;
        } else if (index >= scroll + VISIBLE_ROWS) {
            scroll = index - VISIBLE_ROWS + 1;
        }
        scroll = Math.max(0, Math.min(Math.max(0, size - VISIBLE_ROWS), scroll));
    }

    private void persist() {
        if (CheatClient.CONFIG != null) {
            CheatClient.CONFIG.save();
        }
    }

    private int rowAt(double mouseX, double mouseY) {
        int listX = x + 14;
        int listW = W - 28;
        int listH = VISIBLE_ROWS * ROW_H;
        if (!inside(mouseX, mouseY, listX, listY, listW, listH)) {
            return -1;
        }
        int row = (int) ((mouseY - listY) / ROW_H);
        int index = scroll + row;
        return index >= 0 && index < setting.get().size() ? index : -1;
    }

    private boolean removeHovered(int index, double mouseX, double mouseY) {
        int rowY = listY + (index - scroll) * ROW_H;
        return inside(mouseX, mouseY, x + W - 42, rowY + 3, 28, ROW_H - 8);
    }

    private void drawRight(DrawContext context, String value, int right, int top, int color) {
        UiFont.BODY.drawRight(context, textRenderer, value, right, top, color);
    }

    private static boolean inside(double mouseX, double mouseY, int rx, int ry, int rw, int rh) {
        return mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + rh;
    }

    @Override
    public void close() {
        persist();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
