package com.he.cheatclient.gui;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Searchable item picker: type a name, click the icon. */
public class ItemPickerScreen extends Screen {
    private static final int CELL = 22;

    private final Screen parent;
    private final Consumer<String> onPick;
    private final List<Item> results = new ArrayList<>();

    private TextFieldWidget search;
    private int scroll;

    public ItemPickerScreen(Screen parent, Consumer<String> onPick) {
        super(Text.literal("Предмет"));
        this.parent = parent;
        this.onPick = onPick;
    }

    @Override
    protected void init() {
        search = new TextFieldWidget(textRenderer, 20, 30, width - 40, 18, Text.literal("поиск"));
        search.setMaxLength(32);
        search.setDrawsBackground(false);
        search.setEditableColor(Theme.TEXT);
        search.setUneditableColor(Theme.TEXT_DIM);
        addDrawableChild(search);
        setInitialFocus(search);
        refresh();
    }

    private void refresh() {
        String query = search == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        results.clear();
        for (Item item : Registries.ITEM) {
            if (item == net.minecraft.item.Items.AIR) {
                continue;
            }
            Identifier id = Registries.ITEM.getId(item);
            String name = new ItemStack(item).getName().getString().toLowerCase(Locale.ROOT);
            if (query.isEmpty() || name.contains(query) || id.toString().contains(query)) {
                results.add(item);
            }
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UiFont.setScale(1f);
        context.fill(0, 0, width, height, 0xB4000000);
        UiFont.TAB_BOLD.draw(context, textRenderer, "Выбор предмета", 20, 12, Theme.TEXT);
        Theme.rounded(context, 20, 30, width - 40, 18, 4, Theme.SURFACE_ALT);
        Theme.border(context, 20, 30, width - 40, 18, 4, Theme.BORDER);

        int columns = Math.max(1, (width - 40) / CELL);
        int top = 58;
        int rows = Math.max(1, (height - top - 20) / CELL);
        int start = Math.min(scroll, Math.max(0, results.size() - 1));
        int end = Math.min(results.size(), start + columns * rows);
        for (int index = start; index < end; index++) {
            int cell = index - start;
            int col = cell % columns;
            int rowIndex = cell / columns;
            int x = 20 + col * CELL;
            int y = top + rowIndex * CELL;
            Item item = results.get(index);
            boolean hovered = mouseX >= x && mouseX < x + CELL - 2 && mouseY >= y && mouseY < y + CELL - 2;
            if (hovered) {
                Theme.rounded(context, x, y, CELL - 2, CELL - 2, 3, Theme.alpha(Theme.ACCENT, 70));
            }
            context.drawItem(new ItemStack(item), x + 3, y + 3);
        }
        UiFont.SMALL.draw(context, textRenderer, "найдено: " + results.size(), 20, height - 14, Theme.TEXT_DIM);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        int columns = Math.max(1, (width - 40) / CELL);
        int top = 58;
        int rows = Math.max(1, (height - top - 20) / CELL);
        int start = Math.min(scroll, Math.max(0, results.size() - 1));
        int end = Math.min(results.size(), start + columns * rows);
        for (int index = start; index < end; index++) {
            int cell = index - start;
            int x = 20 + (cell % columns) * CELL;
            int y = top + (cell / columns) * CELL;
            if (click.x() >= x && click.x() < x + CELL - 2 && click.y() >= y && click.y() < y + CELL - 2) {
                Item item = results.get(index);
                onPick.accept(Registries.ITEM.getId(item).toString());
                Theme.uiSound();
                close();
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int columns = Math.max(1, (width - 40) / CELL);
        int top = 58;
        int rows = Math.max(1, (height - top - 20) / CELL);
        scroll -= (int) Math.signum(verticalAmount) * columns;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, results.size() - columns * rows)));
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharInput input) {
        boolean handled = super.charTyped(input);
        refresh();
        return handled;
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
