package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.setting.SpearItemsSetting;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Single pick returns to the caller; list mode toggles in place and preserves its viewport. */
public class ItemPickerScreen extends Screen {
    private static final int CELL = 22;
    private static final Map<Screen, View> LAST_VIEW = new WeakHashMap<>();
    private record View(String query, int first) {}
    private record Entry(String id, ItemStack stack, String name, String searchText) {}

    private final Screen parent;
    private final Consumer<String> onPick;
    private final SpearItemsSetting selection;
    private final List<Entry> catalog = new ArrayList<>();
    private final List<Entry> results = new ArrayList<>();
    private TextFieldWidget search;
    private int scroll;

    public ItemPickerScreen(Screen parent, Consumer<String> onPick) {
        this(parent, onPick, null);
    }

    public ItemPickerScreen(Screen parent, SpearItemsSetting selection) {
        this(parent, null, selection);
    }

    private ItemPickerScreen(Screen parent, Consumer<String> onPick, SpearItemsSetting selection) {
        super(Text.literal(selection == null ? "Предмет" : "Предметы SpearSwap"));
        this.parent = parent;
        this.onPick = onPick;
        this.selection = selection;
    }

    private boolean multi() { return selection != null; }
    private int left() { return multi() ? (width - panelW()) / 2 + 12 : 20; }
    private int panelW() { return Math.min(524, Math.max(50, width - 12)); }
    private int panelH() { return Math.min(378, Math.max(90, height - 12)); }
    private int panelY() { return (height - panelH()) / 2; }
    private int listW() { return multi() ? panelW() - 24 : Math.max(1, width - 40); }
    private int fieldY() { return multi() ? panelY() + 30 : 30; }
    private int top() { return fieldY() + 28; }
    private int cols() { return multi() ? (listW() >= 360 ? 2 : 1) : Math.max(1, listW() / CELL); }
    private int cellW() { return multi() ? listW() / cols() : CELL; }
    private int cellH() { return multi() ? 28 : CELL; }
    private int rows() { return Math.max(1, ((multi() ? panelY() + panelH() : height) - 20 - top()) / cellH()); }
    private int limit() {
        int n = (results.size() + cols() - 1) / cols();
        return Math.max(0, n - rows()) * cols();
    }

    @Override protected void init() {
        View previous = search == null ? (multi() ? LAST_VIEW.get(parent) : null) : new View(search.getText(), scroll);
        if (catalog.isEmpty()) buildCatalog();
        search = new TextFieldWidget(textRenderer, left() + (multi() ? 5 : 0), fieldY() + 4,
                Math.max(1, listW() - 10), 12, Text.literal("Поиск предметов"));
        search.setMaxLength(multi() ? 256 : 32);
        search.setDrawsBackground(false);
        search.setEditableColor(Theme.TEXT);
        search.setUneditableColor(Theme.TEXT_DIM);
        search.setTextShadow(false);
        search.setPlaceholder(Text.literal("Название или ID"));
        if (previous != null) search.setText(previous.query());
        addDrawableChild(search);
        setInitialFocus(search);
        refresh(search.getText(), previous == null ? 0 : previous.first());
        search.setChangedListener(value -> refresh(value, 0));
    }

    private void buildCatalog() {
        // The user can search in Russian even if the current game language is different.
        var russian = new HashMap<String, String>();
        if (multi()) {
            var resources = client.getResourceManager();
            for (String namespace : resources.getAllNamespaces()) {
                for (var resource : resources.getAllResources(Identifier.of(namespace, "lang/ru_ru.json"))) {
                    try (var stream = resource.getInputStream()) {
                        Language.load(stream, russian::put);
                    } catch (IOException | RuntimeException ignored) {
                        // A broken optional language pack must not disable search by ID or active language.
                    }
                }
            }
        }
        for (var item : Registries.ITEM) {
            if (item == Items.AIR) continue;
            var id = Registries.ITEM.getId(item).toString();
            var stack = new ItemStack(item);
            String name = stack.getName().getString();
            String terms = id + "\n" + name + "\n" + russian.getOrDefault(item.getTranslationKey(), "");
            catalog.add(new Entry(id, stack, name, terms.toLowerCase(Locale.ROOT)));
        }
        if (multi()) for (String id : selection.get()) {
            // Keep a currently unavailable modded ID editable, never substitute another item.
            if (!Registries.ITEM.containsId(Identifier.of(id)))
                catalog.add(new Entry(id, ItemStack.EMPTY, id, id));
        }
    }

    private void refresh(String text, int first) {
        String query = text.trim().toLowerCase(Locale.ROOT);
        results.clear();
        for (Entry entry : catalog) if (query.isEmpty() || entry.searchText().contains(query)) results.add(entry);
        scroll = Math.max(0, Math.min(first / cols() * cols(), limit()));
    }

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UiFont.setScale(1f);
        context.fill(0, 0, width, height, multi() ? 0x6A000000 : 0xB4000000);
        if (multi()) {
            Theme.panel(context, left() - 12, panelY(), panelW(), panelH(), Theme.RADIUS + 2, Theme.BACKGROUND);
            UiFont.TAB_BOLD.draw(context, textRenderer, "Предметы SpearSwap", left(), panelY() + 10, Theme.TEXT);
            UiFont.SMALL.drawRight(context, textRenderer, "Esc", left() + listW(), panelY() + 12, Theme.TEXT_DIM);
        } else UiFont.TAB_BOLD.draw(context, textRenderer, "Выбор предмета", left(), 12, Theme.TEXT);
        Theme.rounded(context, left(), fieldY(), listW(), 18, 4, Theme.SURFACE_ALT);
        Theme.border(context, left(), fieldY(), listW(), 18, 4, search.isFocused() ? Theme.ACCENT : Theme.BORDER);
        search.render(context, mouseX, mouseY, delta);

        int end = Math.min(results.size(), scroll + cols() * rows());
        for (int i = scroll; i < end; i++) {
            int x = left() + (i - scroll) % cols() * cellW();
            int y = top() + (i - scroll) / cols() * cellH();
            Entry entry = results.get(i);
            boolean hovered = inside(mouseX, mouseY, x, y, cellW() - 2, cellH() - 2);
            if (multi()) {
                boolean chosen = selection.get().contains(entry.id());
                int fill = chosen ? Theme.mix(Theme.SURFACE, Theme.ACCENT, 0.19f) : hovered ? Theme.SURFACE_ALT : Theme.SURFACE;
                Theme.rounded(context, x, y, cellW() - 2, cellH() - 2, 3, fill);
                if (chosen) Theme.border(context, x, y, cellW() - 2, cellH() - 2, 3, Theme.ACCENT);
                context.drawItem(entry.stack(), x + 5, y + 5);
                int maxText = Math.max(1, cellW() - 46);
                UiFont.BODY.draw(context, textRenderer, UiFont.BODY.trim(textRenderer, entry.name(), maxText), x + 25, y + 3, Theme.TEXT);
                UiFont.SMALL.draw(context, textRenderer, UiFont.SMALL.trim(textRenderer, entry.id(), maxText), x + 25, y + 15, Theme.TEXT_DIM);
                Theme.border(context, x + cellW() - 15, y + 9, 8, 8, 2, chosen ? Theme.ACCENT : Theme.BORDER);
                if (chosen) context.fill(x + cellW() - 13, y + 11, x + cellW() - 9, y + 15, Theme.ACCENT);
            } else {
                if (hovered) Theme.rounded(context, x, y, CELL - 2, CELL - 2, 3, Theme.alpha(Theme.ACCENT, 70));
                context.drawItem(entry.stack(), x + 3, y + 3);
            }
        }
        if (multi() && results.isEmpty()) UiFont.BODY.draw(context, textRenderer, "Ничего не найдено", left(), top() + 5, Theme.TEXT_DIM);
        String footer = (multi() ? "Выбрано: " + selection.get().size() + "   ·   Найдено: " : "найдено: ") + results.size();
        UiFont.SMALL.draw(context, textRenderer, UiFont.SMALL.trim(textRenderer, footer, listW()), left(),
                (multi() ? panelY() + panelH() : height) - 14, Theme.TEXT_DIM);
    }

    private static boolean inside(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        int cw = cellW(), ch = cellH();
        if (inside(click.x(), click.y(), left(), top(), cols() * cw, rows() * ch)) {
            int dx = (int) (click.x() - left()), dy = (int) (click.y() - top());
            int index = scroll + dy / ch * cols() + dx / cw;
            if (dx % cw < cw - 2 && dy % ch < ch - 2 && index < results.size()) {
                if (multi()) {
                    if (click.button() != 0) return false;
                    selection.toggle(results.get(index).id());
                    if (CheatClient.CONFIG != null) CheatClient.CONFIG.save();
                } else {
                    onPick.accept(results.get(index).id());
                    close();
                }
                Theme.uiSound();
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override public boolean mouseScrolled(double x, double y, double h, double v) {
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(v) * cols(), limit()));
        return true;
    }

    @Override public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override public void close() {
        if (multi() && search != null) LAST_VIEW.put(parent, new View(search.getText(), scroll));
        client.setScreen(parent);
    }

    @Override public boolean shouldPause() { return false; }
}
