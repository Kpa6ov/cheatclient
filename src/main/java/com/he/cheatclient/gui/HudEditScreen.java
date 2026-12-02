package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.HudWidget;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Standalone HUD layout screen: a list of every element with a checkbox on the left,
 * the draggable previews on the right. The ClickGUI is closed while this is open.
 */
public class HudEditScreen extends Screen {
    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private final List<int[]> slots = new ArrayList<>();
    private static final String[] SLOT_NAMES = {"layout1", "layout2", "layout3"};

    private record Row(Module module, int x, int y, int w, int h) {
    }

    public HudEditScreen(Screen parent) {
        super(Text.literal("HUD"));
        this.parent = parent;
        HudEditor.setOpen(true);
    }

    private List<Module> elements() {
        List<Module> list = new ArrayList<>();
        if (CheatClient.MODULES == null) {
            return list;
        }
        for (Module module : CheatClient.MODULES.all()) {
            if (module instanceof HudWidget || module instanceof TargetHUD || module instanceof HudStats) {
                list.add(module);
            }
        }
        return list;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UiFont.setScale(1f);
        context.fill(0, 0, width, height, 0x8A000000);
        GuiMetrics metrics = GuiMetrics.of(1f);
        UiFont.TAB_BOLD.draw(context, textRenderer, "HUD — расстановка", 16, 14, Theme.TEXT);
        UiFont.SMALL.draw(context, textRenderer,
                "Галочка — показать элемент · тяни рамку мышью · Esc — выход",
                16, 32, Theme.TEXT_DIM);

        rows.clear();
        int x = 16;
        int y = 56;
        int rowW = 190;
        int rowH = 20;
        int barBottom = height - 20;
        for (Module module : elements()) {
            if (y + rowH > barBottom) {
                break;
            }
            boolean enabled = module.isEnabled();
            boolean hovered = inside(mouseX, mouseY, x, y, rowW, rowH - 2);
            if (hovered) {
                Theme.rounded(context, x, y, rowW, rowH - 2, metrics.radius(3), Theme.alpha(Theme.TEXT, 18));
            }
            int box = 12;
            Theme.rounded(context, x + 4, y + 4, box, box, 3,
                    enabled ? Theme.ACCENT : Theme.SURFACE_ALT);
            if (enabled) {
                UiFont.SMALL_BOLD.draw(context, textRenderer, "v", x + 7, y + 5, 0xFF0B0C0F);
            }
            UiFont.SMALL.draw(context, textRenderer, module.name, x + 22, y + 5,
                    enabled ? Theme.TEXT : Theme.TEXT_DIM);
            UiFont.SMALL_BOLD.drawRight(context, textRenderer, enabled ? "вкл" : "выкл",
                    x + rowW - 6, y + 5, enabled ? Theme.ACCENT : Theme.TEXT_DIM);
            rows.add(new Row(module, x, y, rowW, rowH - 2));
            y += rowH;
        }

        slots.clear();
        int slotY = height - 84;
        List<String> existing = HudLayouts.names();
        for (String name : SLOT_NAMES) {
            boolean has = existing.contains(name);
            boolean hovered = inside(mouseX, mouseY, 16, slotY, 190, 18);
            if (hovered) {
                Theme.rounded(context, 16, slotY, 190, 18, metrics.radius(3), Theme.alpha(Theme.TEXT, 18));
            }
            UiFont.SMALL.draw(context, textRenderer, name, 22, slotY + 5,
                    has ? Theme.TEXT : Theme.TEXT_DIM);
            UiFont.SMALL_BOLD.drawRight(context, textRenderer, has ? "загрузить" : "пусто",
                    200, slotY + 5, has ? Theme.ACCENT : Theme.TEXT_DIM);
            slots.add(new int[]{16, slotY, 190, 18});
            slotY += 20;
        }
        UiFont.SMALL.draw(context, textRenderer, "ЛКМ по слоту — сохранить · ПКМ — загрузить",
                16, height - 16, Theme.TEXT_DIM);

        HudEditor.render(context, mouseX, mouseY, metrics);
        HudEditor.renderGuides(context);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        for (int i = 0; i < slots.size() && i < SLOT_NAMES.length; i++) {
            int[] slot = slots.get(i);
            if (inside(click.x(), click.y(), slot[0], slot[1], slot[2], slot[3])) {
                String name = SLOT_NAMES[i];
                boolean saved = click.button() == 1 ? HudLayouts.load(name) : HudLayouts.save(name);
                com.he.cheatclient.CheatClient.LOGGER.info("[hud] layout {} {}", name,
                        saved ? "ok" : "failed");
                return true;
            }
        }
        for (Row row : rows) {
            if (inside(click.x(), click.y(), row.x(), row.y(), row.w(), row.h())) {
                row.module().setEnabled(!row.module().isEnabled());
                if (CheatClient.CONFIG != null) {
                    CheatClient.CONFIG.save();
                }
                return true;
            }
        }
        HudEditor.click(click.x(), click.y());
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        HudEditor.drag(click.x(), click.y());
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        HudEditor.release();
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_H) {
            HudEditor.setOpen(false);
            HudEditor.release();
            if (CheatClient.CONFIG != null) {
                CheatClient.CONFIG.save();
            }
            client.setScreen(null);
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void close() {
        HudEditor.setOpen(false);
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
