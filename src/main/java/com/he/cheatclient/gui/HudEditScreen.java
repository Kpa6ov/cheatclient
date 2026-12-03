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
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Standalone HUD layout screen: a fixed list column on the left, the draggable
 * previews on the right. The ClickGUI is closed while this is open.
 * <p>
 * The list is its own column with an opaque backing, so the previews can never
 * paint over the text. The previewes themselves live in a viewport to the right
 * of the column: the whole HUD canvas is scaled down uniformly to fit that
 * viewport and drawn through a scene matrix, and the drawing is scissored to the
 * canvas rectangle. Mouse coordinates are mapped back into HUD canvas space, so
 * the existing drag / snap / resize / grid code in {@link HudEditor} keeps
 * working unchanged.
 */
public class HudEditScreen extends Screen {
    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private final List<int[]> slots = new ArrayList<>();
    private static final String[] SLOT_NAMES = {"layout1", "layout2", "layout3"};
    private static final String HINT = "Галочка — элемент · тяни рамку · уголок — размер · Esc — выход";
    private static final String GRID_BUTTON_ON = "Сетка (G): вкл";
    private static final String GRID_BUTTON_OFF = "Сетка (G): выкл";
    /** One list row, compact enough to fit a whole HUD list on a small window. */
    private static final int ROW_H = 14;
    /** Inner padding of the list column. */
    private static final int PAD = 8;
    /** The list column is capped at this logical width, and takes half on small screens. */
    private static final int COLUMN_MAX = 260;
    /** Opaque enough to read over the game: requested list backing color. */
    private static final int LIST_BG = 0xCC000000;
    private static final int CHECKBOX = 10;
    private static final int GRID_H = 14;
    /** Gap between the element rows and the layout slots. */
    private static final int SLOT_GAP = 8;
    /** Wheel step in rows per notch. */
    private static final int WHEEL_STEP = 3;
    private static final int HINT_LINES = 3;

    /** Guards the G toggle from key-repeat, which only stops on key release. */
    private boolean gridKeyHeld;
    private int gridButtonX;
    private int gridButtonY;
    private int gridButtonW;
    private int gridButtonH;

    /** Bumped by the wheel; clamped to {@link #maxScroll} every layout pass. */
    private float scroll;
    private float maxScroll;

    // Geometry of the current frame, recomputed in layout().
    private int columnW;
    private int previewLeft;
    private float sceneScale = 1f;
    private int sceneTop;
    private int sceneBottom;
    private int titleY;
    private int hintY;
    private int hintStep;
    private int hintLineCount;
    private int gridY;
    private int headerBottom;
    private int listTop;
    private int listBottom;
    private int footerTop;
    private final List<String> hintLines = new ArrayList<>();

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
        rows.clear();
        slots.clear();
        GuiMetrics metrics = GuiMetrics.of(1f);
        context.fill(0, 0, width, height, 0x8A000000);
        layout();
        renderPreviews(context, mouseX, mouseY, metrics);
        renderList(context, metrics, mouseX, mouseY);
        // The grid switch is chrome, so it is drawn last and can never be covered.
        drawGridToggle(context, metrics, mouseX, mouseY);
    }

    /**
     * Splits the logical screen into the fixed list column on the left and the
     * preview viewport on the right. The HUD canvas is the whole logical screen;
     * it is scaled by one factor so its width exactly fills the viewport, and is
     * centred vertically. Above 500 logical pixels the column stays at its cap,
     * below that it takes half the window and the list scrolls instead of
     * squeezing the rows into unreadable noise.
     */
    private void layout() {
        columnW = Math.max(1, Math.min(COLUMN_MAX, width / 2));
        previewLeft = columnW;
        sceneScale = Math.max(0.02f, (width - previewLeft) / (float) Math.max(1, width));
        int sceneHeight = Math.max(1, Math.round(height * sceneScale));
        sceneTop = Math.max(0, (height - sceneHeight) / 2);
        sceneBottom = Math.min(height, sceneTop + sceneHeight);

        titleY = 8;
        int titleCap = Math.round(UiFont.TAB_BOLD.capHeight());
        hintStep = Math.round(UiFont.SMALL.lineHeight()) + 1;
        hintLines.clear();
        hintLines.addAll(wrap(HINT, Math.max(24, columnW - PAD * 2), HINT_LINES));
        hintLineCount = hintLines.size();
        hintY = titleY + titleCap + 5;
        gridY = hintY + hintLineCount * hintStep + 4;
        headerBottom = gridY + GRID_H + 6;

        int footerStep = Math.round(UiFont.SMALL.lineHeight()) + 1;
        footerTop = Math.max(headerBottom + ROW_H, height - 6 - footerStep * 3);
        listTop = headerBottom;
        listBottom = Math.max(listTop + ROW_H, Math.min(footerTop, height));

        int content = elements().size() * ROW_H + SLOT_GAP + SLOT_NAMES.length * ROW_H;
        maxScroll = Math.max(0f, content - (listBottom - listTop));
        scroll = Math.max(0f, Math.min(scroll, maxScroll));
    }

    /**
     * The HUD canvas preview. It is drawn through a scene matrix (uniform scale
     * plus vertical centring), clipped to the canvas rectangle on the right of
     * the list, so widget previews can never reach the list text. Scissor is
     * enabled before the matrix is pushed because the scissor rectangle is
     * transformed by the current matrix.
     */
    private void renderPreviews(DrawContext context, int mouseX, int mouseY, GuiMetrics metrics) {
        if (previewLeft >= width) {
            return;
        }
        context.enableScissor(previewLeft, sceneTop, width, sceneBottom);
        Matrix3x2fStack matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(previewLeft, sceneTop);
        matrices.scale(sceneScale, sceneScale);
        HudEditor.renderGrid(context);
        HudEditor.render(context, sceneX(mouseX), sceneY(mouseY), metrics);
        HudEditor.renderGuides(context);
        matrices.popMatrix();
        context.disableScissor();
        // A faint frame so the preview reads as "the HUD canvas", not as leftover paint.
        Theme.border(context, previewLeft, sceneTop, width - previewLeft, sceneBottom - sceneTop,
                2, 0x22FFFFFF);
    }

    /** Maps a logical screen X into HUD canvas X. */
    private int sceneX(double screenX) {
        return (int) Math.round((screenX - previewLeft) / sceneScale);
    }

    /** Maps a logical screen Y into HUD canvas Y. */
    private int sceneY(double screenY) {
        return (int) Math.round((screenY - sceneTop) / sceneScale);
    }

    /**
     * The fixed left column: header (title, hint, grid switch), the scrollable
     * list of elements and layout slots, and the footer with the mouse hints.
     */
    private void renderList(DrawContext context, GuiMetrics metrics, int mouseX, int mouseY) {
        context.fill(0, 0, columnW, height, LIST_BG);
        context.fill(Math.max(0, columnW - 1), 0, columnW, height, 0xFF1C1E24);

        String title = UiFont.TAB_BOLD.trim(textRenderer, "HUD — расстановка", columnW - PAD * 2);
        UiFont.TAB_BOLD.draw(context, textRenderer, title, PAD, titleY, Theme.TEXT);
        for (int i = 0; i < hintLines.size(); i++) {
            UiFont.SMALL.draw(context, textRenderer, hintLines.get(i), PAD, hintY + i * hintStep,
                    Theme.TEXT_DIM);
        }

        boolean overList = inside(mouseX, mouseY, 0, listTop, columnW, listBottom - listTop);
        List<String> existing = HudLayouts.names();
        context.enableScissor(0, listTop, columnW, listBottom);
        int y = listTop - Math.round(scroll);
        for (Module module : elements()) {
            if (y + ROW_H >= listTop && y <= listBottom) {
                drawElementRow(context, metrics, module, y, mouseX, mouseY, overList);
            }
            rows.add(new Row(module, PAD, y, Math.max(1, columnW - PAD * 2), ROW_H));
            y += ROW_H;
        }
        y += SLOT_GAP;
        for (int i = 0; i < SLOT_NAMES.length; i++) {
            String name = SLOT_NAMES[i];
            boolean saved = existing.contains(name);
            if (y + ROW_H >= listTop && y <= listBottom) {
                drawSlotRow(context, metrics, name, saved, i, y, mouseX, mouseY, overList);
            }
            slots.add(new int[]{PAD, y, Math.max(1, columnW - PAD * 2), ROW_H});
            y += ROW_H;
        }
        context.disableScissor();

        drawScrollbar(context);
        drawFooter(context);
    }

    /** One element row: checkbox, name, on/off state. Exactly {@link #ROW_H} tall. */
    private void drawElementRow(DrawContext context, GuiMetrics metrics, Module module, int y,
                                int mouseX, int mouseY, boolean overList) {
        int x = PAD;
        int w = Math.max(1, columnW - PAD * 2);
        boolean enabled = module.isEnabled();
        boolean hovered = overList && inside(mouseX, mouseY, x, y, w, ROW_H);
        if (hovered) {
            Theme.rounded(context, x - 2, y, w + 4, ROW_H, metrics.radius(3), Theme.alpha(Theme.TEXT, 20));
        }
        int boxY = y + (ROW_H - CHECKBOX) / 2;
        Theme.rounded(context, x, boxY, CHECKBOX, CHECKBOX, 2,
                enabled ? Theme.ACCENT : Theme.SURFACE_ALT);
        if (enabled) {
            UiFont.SMALL_BOLD.drawCenteredY(context, textRenderer, "v",
                    x + CHECKBOX / 2, boxY + CHECKBOX / 2, 0xFF0B0C0F);
        }
        int baseline = UiFont.SMALL.baselineInBox(y, ROW_H);
        String status = enabled ? "вкл" : "выкл";
        int statusW = UiFont.SMALL_BOLD.width(textRenderer, status);
        int textX = x + CHECKBOX + 6;
        int nameMax = Math.max(10, w - CHECKBOX - 6 - statusW - 6);
        String name = UiFont.SMALL.trim(textRenderer, module.name, nameMax);
        UiFont.SMALL.drawBaseline(context, textRenderer, name, textX, baseline,
                enabled ? Theme.TEXT : Theme.TEXT_DIM);
        UiFont.SMALL_BOLD.drawRightBaseline(context, textRenderer, status, x + w, baseline,
                enabled ? Theme.ACCENT : Theme.TEXT_DIM);
    }

    /** One layout slot row: name on the left, action state on the right. */
    private void drawSlotRow(DrawContext context, GuiMetrics metrics, String name, boolean saved,
                             int slotIndex, int y, int mouseX, int mouseY, boolean overList) {
        int x = PAD;
        int w = Math.max(1, columnW - PAD * 2);
        boolean hovered = overList && inside(mouseX, mouseY, x, y, w, ROW_H);
        if (hovered) {
            Theme.rounded(context, x - 2, y, w + 4, ROW_H, metrics.radius(3), Theme.alpha(Theme.TEXT, 20));
        }
        int baseline = UiFont.SMALL.baselineInBox(y, ROW_H);
        String action = saved ? "загрузить" : "пусто";
        int actionW = UiFont.SMALL_BOLD.width(textRenderer, action);
        String label = UiFont.SMALL.trim(textRenderer, name, Math.max(10, w - actionW - 6));
        UiFont.SMALL.drawBaseline(context, textRenderer, label, x, baseline,
                saved ? Theme.TEXT : Theme.TEXT_DIM);
        UiFont.SMALL_BOLD.drawRightBaseline(context, textRenderer, action, x + w, baseline,
                saved ? Theme.ACCENT : Theme.TEXT_DIM);
    }

    /** Thin scroll indicator on the right edge of the list column. */
    private void drawScrollbar(DrawContext context) {
        if (maxScroll <= 0f) {
            return;
        }
        int viewport = listBottom - listTop;
        int trackH = Math.max(1, viewport);
        int thumbH = Math.max(12, Math.round(trackH * (trackH / (trackH + maxScroll))));
        int travel = Math.max(0, trackH - thumbH);
        int thumbY = listTop + Math.round(travel * (scroll / maxScroll));
        int x = Math.max(0, columnW - 4);
        Theme.rounded(context, x, listTop, 2, trackH, 1, 0x22FFFFFF);
        Theme.rounded(context, x, thumbY, 2, thumbH, 1, Theme.alpha(Theme.ACCENT, 190));
    }

    /** Footer with the slot mouse hints and, when it applies, the wheel hint. */
    private void drawFooter(DrawContext context) {
        int step = Math.round(UiFont.SMALL.lineHeight()) + 1;
        int maxW = Math.max(10, columnW - PAD * 2);
        String slotsHint = UiFont.SMALL.trim(textRenderer,
                "ЛКМ — сохранить · ПКМ — загрузить", maxW);
        int baseline = height - 6;
        UiFont.SMALL.drawBaseline(context, textRenderer, slotsHint, PAD, baseline, Theme.TEXT_DIM);
        if (maxScroll > 0f) {
            String scrollHint = UiFont.SMALL.trim(textRenderer, "колесо — прокрутка списка", maxW);
            UiFont.SMALL.drawBaseline(context, textRenderer, scrollHint, PAD, baseline - step,
                    Theme.TEXT_DIM);
        }
    }

    /** Visible grid switch inside the list header. */
    private void drawGridToggle(DrawContext context, GuiMetrics metrics, int mouseX, int mouseY) {
        boolean visible = HudEditor.isGridVisible();
        String label = visible ? GRID_BUTTON_ON : GRID_BUTTON_OFF;
        int w = Math.max(1, columnW - PAD * 2);
        int h = GRID_H;
        int x = PAD;
        int y = gridY;
        gridButtonX = x;
        gridButtonY = y;
        gridButtonW = w;
        gridButtonH = h;
        boolean hovered = inside(mouseX, mouseY, x, y, w, h);
        int fill = hovered ? Theme.alpha(Theme.TEXT, 26) : Theme.SURFACE_ALT;
        Theme.rounded(context, x, y, w, h, metrics.radius(3), fill);
        Theme.border(context, x, y, w, h, metrics.radius(3),
                visible ? Theme.ACCENT : Theme.BORDER);
        String fitted = UiFont.SMALL_BOLD.trim(textRenderer, label, Math.max(10, w - 8));
        UiFont.SMALL_BOLD.drawCenteredY(context, textRenderer, fitted, x + w / 2, y + h / 2,
                visible ? Theme.ACCENT : Theme.TEXT_DIM);
    }

    /**
     * Word-wraps the header hint into at most {@code maxLines} lines, trimming the
     * last one with an ellipsis when the tail does not fit. This keeps the whole
     * hint (including the Esc reminder) readable in a narrow column.
     */
    private List<String> wrap(String text, int maxWidth, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (maxWidth <= 0 || text == null || text.isEmpty()) {
            return lines;
        }
        String current = "";
        boolean truncated = false;
        for (String word : text.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (UiFont.SMALL.width(textRenderer, candidate) <= maxWidth) {
                current = candidate;
                continue;
            }
            if (!current.isEmpty()) {
                lines.add(current);
                current = word;
            } else {
                lines.add(UiFont.SMALL.trim(textRenderer, word, maxWidth));
            }
            if (lines.size() >= maxLines) {
                truncated = true;
                break;
            }
        }
        if (!truncated && !current.isEmpty()) {
            lines.add(current);
        } else if (truncated && !lines.isEmpty()) {
            int last = lines.size() - 1;
            lines.set(last, UiFont.SMALL.trim(textRenderer, lines.get(last) + " …", maxWidth));
        }
        return lines;
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mouseX = click.x();
        double mouseY = click.y();
        if (inside(mouseX, mouseY, gridButtonX, gridButtonY, gridButtonW, gridButtonH)) {
            HudEditor.toggleGrid();
            return true;
        }
        // The list column owns its whole rectangle: a click there must never fall
        // through to a preview behind it.
        if (inside(mouseX, mouseY, 0, 0, columnW, height)) {
            if (inside(mouseX, mouseY, 0, listTop, columnW, listBottom - listTop)) {
                for (int i = 0; i < slots.size() && i < SLOT_NAMES.length; i++) {
                    int[] slot = slots.get(i);
                    if (inside(mouseX, mouseY, slot[0], slot[1], slot[2], slot[3])) {
                        String name = SLOT_NAMES[i];
                        boolean saved = click.button() == 1 ? HudLayouts.load(name) : HudLayouts.save(name);
                        CheatClient.LOGGER.info("[hud] layout {} {}", name, saved ? "ok" : "failed");
                        return true;
                    }
                }
                for (Row row : rows) {
                    if (inside(mouseX, mouseY, row.x(), row.y(), row.w(), row.h())) {
                        row.module().setEnabled(!row.module().isEnabled());
                        if (CheatClient.CONFIG != null) {
                            CheatClient.CONFIG.save();
                        }
                        return true;
                    }
                }
            }
            return true;
        }
        // Everything right of the column is the preview canvas: map the cursor back
        // into HUD coordinates so drag / resize / snap keep their old semantics.
        if (mouseX >= previewLeft) {
            HudEditor.click(sceneX(mouseX), sceneY(mouseY));
        }
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        HudEditor.drag(sceneX(click.x()), sceneY(click.y()));
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        HudEditor.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        // The list is fixed-width and scrolls instead of compressing. This matters most
        // on small logical screens (< 500 px), where the column takes half the window.
        if (maxScroll <= 0f || !inside(mouseX, mouseY, 0, 0, columnW, height)) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        scroll -= (float) verticalAmount * ROW_H * WHEEL_STEP;
        scroll = Math.max(0f, Math.min(scroll, maxScroll));
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == GLFW.GLFW_KEY_G) {
            // Key repeat arrives as extra keyPressed events; only the first press toggles.
            if (!gridKeyHeld) {
                gridKeyHeld = true;
                HudEditor.toggleGrid();
            }
            return true;
        }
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
    public boolean keyReleased(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_G) {
            gridKeyHeld = false;
            return true;
        }
        return super.keyReleased(input);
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
