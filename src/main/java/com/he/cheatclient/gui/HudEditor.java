package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.HudWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.List;

/**
 * HUD edit mode. Every element is drawn with a sample of its real content, so the
 * layout can be judged without guessing what a box will contain.
 * <p>
 * All geometry here is in real scaled-screen GUI pixels - the same coordinates the live
 * HUD renderer uses. The full-screen {@link HudEditScreen} draws this class at
 * {@code sceneScale = 1} (no matrix, no scissor, no centring), so the hitboxes, the snap
 * targets and the grid below need no coordinate mapping and a preview sits exactly where
 * the game will draw the widget.
 * <p>
 * The screen also carries the layout aids of the HTML drag constructor: an 8 px grid
 * (G toggles it), the centre axes, and snapping of the dragged box to the axes, to
 * the other previews and to the grid lines.
 * <p>
 * Every HUD widget also carries a 6x6 resize handle in its bottom-right corner, like a
 * window: dragging it scales the widget itself from 50% to 200% while the top-left
 * corner stays put. The body drag stays a pure move.
 */
public final class HudEditor {
    /** Grid step in logical GUI pixels, the same 8 px lattice the constructor uses. */
    private static final int GRID_STEP = 8;
    /** Very faint grid: it must never compete with the widget text. */
    private static final int GRID_COLOR = 0x0CFFFFFF;
    /** Centre axes follow the grid toggle, one stop more visible than the grid. */
    private static final int AXIS_COLOR = 0x24FFFFFF;
    /** Snap line while dragging: bright white over the grid/axis it caught. */
    private static final int GUIDE_COLOR = 0x80FFFFFF;
    /** Snap range for the centre axis, other previews' edges and the grid lines. */
    private static final int SNAP = 3;
    /** The old screen-edge pull stays at six pixels, it is easier to hit than a line. */
    private static final int EDGE_SNAP = 6;
    /** Size of the stats row the editor draws, shared by hit-test and snapping. */
    private static final int STATS_PREVIEW_WIDTH = 150;
    private static final int STATS_PREVIEW_HEIGHT = 30;
    /** Bottom-right resize handle: a 6x6 accent square, like a window corner. */
    private static final int RESIZE_MARKER = 6;
    /** Solid accent fill of the handle, always drawn so the corner can be found. */
    private static final int RESIZE_MARKER_FILL = 0xFF6BD98A;
    /** Dark 1 px outline around the handle: the green corner must read on light content too. */
    private static final int RESIZE_MARKER_OUTLINE = 0xFF000000;
    /** Extra pixels around the handle that still start the resize, so it is easy to grab. */
    private static final int RESIZE_GRAB = 3;
    /** Gap between a frame and its caption, in logical GUI pixels. */
    private static final int LABEL_GAP = 2;
    /** Caption plate: dark translucent, so the dim name reads over any HUD content. */
    private static final int LABEL_BACKGROUND = 0x88000000;
    /** Caption plate corner radius, the same 2 px chip radius the rest of the HUD uses. */
    private static final int LABEL_RADIUS = 2;
    /** Inner padding of the caption plate around the name. */
    private static final int LABEL_PAD_X = 2;
    private static final int LABEL_PAD_Y = 1;

    private static boolean open;
    /** Off by default: the user asked for a calm screen and turns the grid on with G. */
    private static boolean gridVisible;
    private static int dragging = -1;
    private static int grabX;
    private static int grabY;
    private static int startX;
    private static int startY;
    /** Dragged box bounds at drag start, in scaled screen coordinates. */
    private static int dragLeft;
    private static int dragTop;
    private static HudWidget draggingWidget;
    /** Widget scale and box size at the moment the corner handle was pressed. */
    private static float resizeStartScale;
    private static int resizeStartWidth;
    private static int resizeStartHeight;
    /** True once the current corner drag actually changed the widget scale. */
    private static boolean resizeChanged;
    private static int guideX = -1;
    private static int guideY = -1;

    private HudEditor() {
    }

    public static boolean isOpen() {
        return open;
    }

    /** Grid visibility, toggled with G; it is deliberately not persisted. */
    public static boolean isGridVisible() {
        return gridVisible;
    }

    public static void toggleGrid() {
        gridVisible = !gridVisible;
    }

    public static void setOpen(boolean value) {
        open = value;
        dragging = -1;
        draggingWidget = null;
        resizeChanged = false;
        guideX = -1;
        guideY = -1;
    }

    public static void toggle() {
        open = !open;
        dragging = -1;
        draggingWidget = null;
        resizeChanged = false;
        guideX = -1;
        guideY = -1;
    }

    public static void drawButton(DrawContext context, net.minecraft.client.font.TextRenderer textRenderer,
                                  GuiMetrics m, int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int fill = hovered ? Theme.alpha(Theme.TEXT, 28) : Theme.SURFACE_ALT;
        Theme.rounded(context, x, y, w, h, m.radius(3), fill);
        UiFont.SMALL_BOLD.drawCenteredY(context, textRenderer, "HUD", x + w / 2, y + h / 2, Theme.TEXT_DIM);
    }

    /**
     * Grid and centre axes of the layout editor. Drawn before the previews, so the
     * grid is behind every frame and every label and never hides data. One toggle
     * turns both the grid and the axes off.
     */
    public static void renderGrid(DrawContext context) {
        if (!open || !gridVisible) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        for (int x = 0; x <= screenW; x += GRID_STEP) {
            context.fill(x, 0, x + 1, screenH, GRID_COLOR);
        }
        for (int y = 0; y <= screenH; y += GRID_STEP) {
            context.fill(0, y, screenW, y + 1, GRID_COLOR);
        }
        context.fill(screenW / 2, 0, screenW / 2 + 1, screenH, AXIS_COLOR);
        context.fill(0, screenH / 2, screenW, screenH / 2 + 1, AXIS_COLOR);
    }

    /** One element frame plus the caption that has to be drawn outside it. */
    private record Caption(int frameX, int frameY, int frameH, String text) {
    }

    /** A drawn widget preview and its hover state, kept for the handle pass. */
    private record Preview(HudWidget widget, boolean hovered) {
    }

    public static void render(DrawContext context, int mouseX, int mouseY, GuiMetrics m) {
        if (!open || CheatClient.MODULES == null) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        List<Caption> captions = new ArrayList<>();
        List<Preview> previews = new ArrayList<>();

        TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
        if (target != null) {
            previewTarget(context, m, target, mouseX, mouseY);
            captions.add(new Caption(target.panelLeft() - 2, target.panelTop() - 2,
                    target.panelHeight() + 4, target.name));
        }

        HudStats stats = CheatClient.MODULES.get(HudStats.class);
        if (stats != null) {
            int w = STATS_PREVIEW_WIDTH;
            int h = STATS_PREVIEW_HEIGHT;
            int left = screenW / 2 - 60 + stats.offsetX();
            int top = screenH / 2 + stats.offsetY();
            previewStats(context, m, left, top, w, h, mouseX, mouseY);
        }

        for (var module : CheatClient.MODULES.all()) {
            if (module instanceof HudWidget widget) {
                renderPreview(context, widget);
                // The frame and the handle follow the scaled size, never the raw one.
                int frameX = widget.screenX() - 2;
                int frameY = widget.screenY() - 2;
                int frameW = widget.scaledWidth() + 4;
                int frameH = widget.scaledHeight() + 4;
                boolean hovered = frame(context, m, frameX, frameY, frameW, frameH, mouseX, mouseY);
                previews.add(new Preview(widget, hovered));
                captions.add(new Caption(frameX, frameY, frameH, widget.name));
            }
        }
        // The names are chrome, not part of the HUD they describe: draw every caption
        // after all previews and frames, so no later preview can paint over it, and
        // before the handles, so a caption can never hide a resize marker.
        for (Caption caption : captions) {
            drawCaption(context, caption);
        }
        for (Preview preview : previews) {
            HudWidget widget = preview.widget();
            if (widget.hasOwnScale()) {
                continue;
            }
            // Always visible, not only on hover: the corner is the only resize
            // affordance, and a hover-only handle looked like "no handle at all"
            // in the editor (a still screenshot never shows it).
            drawResizeHandle(context, widget);
            if (preview.hovered() || (dragging == 3 && widget == draggingWidget)) {
                drawScaleLabel(context, widget);
            }
        }
    }

    /**
     * Draws the editor preview with the exact same corner-anchored scale matrix the live
     * HUD uses, so the editor never lies about the final size or position.
     */
    private static void renderPreview(DrawContext context, HudWidget widget) {
        float scale = widget.renderScale();
        if (scale == 1.0f) {
            widget.renderWidget(context, true);
            return;
        }
        int x = widget.screenX();
        int y = widget.screenY();
        Matrix3x2fStack matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(x, y);
        matrices.scale(scale, scale);
        matrices.translate(-x, -y);
        widget.renderWidget(context, true);
        matrices.popMatrix();
    }

    /** Bottom-right corner of the widget's scaled box, i.e. the resize handle anchor. */
    private static int resizeHandleLeft(HudWidget widget) {
        return widget.screenX() + widget.scaledWidth() - RESIZE_MARKER;
    }

    private static int resizeHandleTop(HudWidget widget) {
        return widget.screenY() + widget.scaledHeight() - RESIZE_MARKER;
    }

    /** True on the handle or within a few pixels of it, so the corner is easy to grab. */
    private static boolean onResizeHandle(HudWidget widget, double mouseX, double mouseY) {
        int left = resizeHandleLeft(widget);
        int top = resizeHandleTop(widget);
        return mouseX >= left - RESIZE_GRAB
                && mouseX <= left + RESIZE_MARKER + RESIZE_GRAB
                && mouseY >= top - RESIZE_GRAB
                && mouseY <= top + RESIZE_MARKER + RESIZE_GRAB;
    }

    /**
     * The 6x6 accent square that starts a resize. It is drawn for every resizable widget
     * on every frame: with the handle visible only while hovered it was impossible to
     * discover, and the downscaled editor viewport hides a subtle 3 px hint completely.
     * A dark 1 px frame keeps the green corner readable over bright HUD content.
     */
    private static void drawResizeHandle(DrawContext context, HudWidget widget) {
        int left = resizeHandleLeft(widget);
        int top = resizeHandleTop(widget);
        Theme.rounded(context, left - 1, top - 1, RESIZE_MARKER + 2, RESIZE_MARKER + 2, 2,
                RESIZE_MARKER_OUTLINE);
        Theme.rounded(context, left, top, RESIZE_MARKER, RESIZE_MARKER, 1, RESIZE_MARKER_FILL);
    }

    /** "150%" above the handle while the widget is hovered or being resized. */
    private static void drawScaleLabel(DrawContext context, HudWidget widget) {
        String label = Math.round(widget.scale() * 100f) + "%";
        UiFont.SMALL_BOLD.drawRight(context, MinecraftClient.getInstance().textRenderer, label,
                widget.screenX() + widget.scaledWidth() + 2,
                widget.screenY() + widget.scaledHeight() - RESIZE_MARKER - 11,
                Theme.ACCENT);
    }

    /** Thin outline drawn around every draggable element; the name is a separate pass. */
    private static boolean frame(DrawContext context, GuiMetrics m, int x, int y, int w, int h,
                                 int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, x, y, w, h);
        Theme.rounded(context, x, y, w, h, m.radius(3), Theme.alpha(Theme.ACCENT, hovered ? 26 : 12));
        Theme.border(context, x, y, w, h, m.radius(3), Theme.alpha(Theme.ACCENT, hovered ? 200 : 100));
        return hovered;
    }

    /**
     * Draws the name of one editor element outside its frame: a small dim caption on a
     * translucent dark plate, {@link #LABEL_GAP} px above the frame. A widget at the top
     * edge has no room above, so its caption flips below the frame. The plate is capped
     * to the HUD canvas and the name is trimmed with an ellipsis, so the viewport scissor
     * can never cut it off.
     */
    private static void drawCaption(DrawContext context, Caption caption) {
        if (caption.text() == null || caption.text().isEmpty()) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        var textRenderer = client.textRenderer;
        int canvasW = client.getWindow().getScaledWidth();
        int canvasH = client.getWindow().getScaledHeight();
        int textHeight = Math.max(1, Math.round(UiFont.HUD.capHeight()));
        int plateHeight = textHeight + LABEL_PAD_Y * 2;
        int left = Math.max(0, caption.frameX() + LABEL_GAP);
        int top = caption.frameY() - LABEL_GAP - plateHeight;
        if (top < 0) {
            // No room above the frame: the element sits at the top edge, so go below.
            top = caption.frameY() + caption.frameH() + LABEL_GAP;
        }
        top = Math.max(0, Math.min(canvasH - plateHeight, top));
        int maxText = canvasW - left - LABEL_PAD_X * 2;
        if (maxText <= 0) {
            return;
        }
        String text = UiFont.HUD.trim(textRenderer, caption.text(), maxText);
        if (text.isEmpty()) {
            return;
        }
        int plateWidth = UiFont.HUD.width(textRenderer, text) + LABEL_PAD_X * 2;
        Theme.rounded(context, left, top, plateWidth, plateHeight, LABEL_RADIUS, LABEL_BACKGROUND);
        UiFont.HUD.drawBaseline(context, textRenderer, text, left + LABEL_PAD_X,
                UiFont.HUD.baselineInBox(top, plateHeight), Theme.TEXT_DIM);
    }

    /**
     * Sample target pill. The module draws the sample itself, so the editor shows
     * exactly the live layout - icon, name, HP, distance and held item - and the frame
     * follows the real panelWidth()/panelHeight() instead of a fixed 146x46 box.
     */
    private static void previewTarget(DrawContext context, GuiMetrics m, TargetHUD target,
                                      int mouseX, int mouseY) {
        target.renderPreview(context);
        int w = target.panelWidth();
        int h = target.panelHeight();
        frame(context, m, target.panelLeft() - 2, target.panelTop() - 2, w + 4, h + 4,
                mouseX, mouseY);
    }

    /** Sample stats row: armor icons with durability, food, pearls, apples. */
    private static void previewStats(DrawContext context, GuiMetrics m, int x, int y, int w, int h,
                                     int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, x, y, w, h);
        Theme.panel(context, x, y, w, h, m.radius(4), 0xE00E0F12);
        Theme.border(context, x, y, w, h, m.radius(4), Theme.alpha(Theme.ACCENT, hovered ? 220 : 120));
        var tr = MinecraftClient.getInstance().textRenderer;
        ItemStack[] icons = {
                new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
                new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS)
        };
        int cx = x + 6;
        int cy = y + h / 2 - 8;
        int[] durability = {142, 210, 198, 155};
        for (int i = 0; i < icons.length; i++) {
            context.drawItem(icons[i], cx, cy);
            UiFont.SMALL_BOLD.draw(context, tr, String.valueOf(durability[i]), cx + 1, cy + 9, 0xFFEAEAEA);
            cx += 18;
        }
        cx += 6;
        context.drawItem(new ItemStack(Items.COOKED_BEEF), cx, cy);
        UiFont.SMALL_BOLD.draw(context, tr, "5", cx + 17, cy + 9, 0xFFFFC24A);
        cx += 26;
        context.drawItem(new ItemStack(Items.ENDER_PEARL), cx, cy);
        UiFont.SMALL_BOLD.draw(context, tr, "16", cx + 17, cy + 9, Theme.ACCENT);
        cx += 26;
        context.drawItem(new ItemStack(Items.GOLDEN_APPLE), cx, cy);
        UiFont.SMALL_BOLD.draw(context, tr, "8", cx + 17, cy + 9, Theme.ACCENT);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    /**
     * Press on the HUD canvas. The resize check is deliberately a separate branch that
     * runs before any move: the corner handle lives inside the widget frame, so if the
     * body-drag check ran first it would swallow every corner press (the widget would
     * move instead of scaling, which is exactly what the corner looked like: "not
     * draggable"). A press on the handle always starts a resize, no prior selection is
     * needed, because the handle is now always visible and is its own target.
     */
    public static boolean click(double mouseX, double mouseY) {
        if (!open || CheatClient.MODULES == null) {
            return false;
        }
        // 1) The corner handle: start a resize and stop here, never a move.
        if (startResize(mouseX, mouseY)) {
            return true;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();

        // 2) Body drag for the elements that are not widgets: TargetHUD and HudStats.
        TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
        if (target != null) {
            int left = target.panelLeft();
            int top = target.panelTop();
            if (inside(mouseX, mouseY, left, top, target.panelWidth(), target.panelHeight())) {
                dragging = 0;
                grabX = (int) mouseX;
                grabY = (int) mouseY;
                startX = target.offsetX();
                startY = target.offsetY();
                dragLeft = left;
                dragTop = top;
                return true;
            }
        }
        HudStats stats = CheatClient.MODULES.get(HudStats.class);
        if (stats != null) {
            int left = screenW / 2 - 60 + stats.offsetX();
            int top = screenH / 2 + stats.offsetY();
            if (inside(mouseX, mouseY, left, top, STATS_PREVIEW_WIDTH, STATS_PREVIEW_HEIGHT)) {
                dragging = 1;
                grabX = (int) mouseX;
                grabY = (int) mouseY;
                startX = stats.offsetX();
                startY = stats.offsetY();
                dragLeft = left;
                dragTop = top;
                return true;
            }
        }
        // 3) Body drag for HUD widgets, using the scaled box (widgetWidth() * scale).
        for (var module : CheatClient.MODULES.all()) {
            if (module instanceof HudWidget widget
                    && inside(mouseX, mouseY, widget.screenX() - 2, widget.screenY() - 2,
                    widget.scaledWidth() + 4, widget.scaledHeight() + 4)) {
                dragging = 2;
                draggingWidget = widget;
                grabX = (int) mouseX;
                grabY = (int) mouseY;
                startX = widget.offsetX();
                startY = widget.offsetY();
                dragLeft = widget.screenX();
                dragTop = widget.screenY();
                return true;
            }
        }
        return false;
    }

    /**
     * Starts a corner resize if the press landed in any resizable widget's handle
     * (the 6x6 marker plus {@link #RESIZE_GRAB} px of slack on each side). The state
     * grabbed here is the baseline for {@link #resize(HudWidget, double, double)}.
     */
    private static boolean startResize(double mouseX, double mouseY) {
        for (var module : CheatClient.MODULES.all()) {
            if (!(module instanceof HudWidget widget) || widget.hasOwnScale()
                    || !onResizeHandle(widget, mouseX, mouseY)) {
                continue;
            }
            dragging = 3;
            draggingWidget = widget;
            grabX = (int) mouseX;
            grabY = (int) mouseY;
            dragLeft = widget.screenX();
            dragTop = widget.screenY();
            resizeStartScale = widget.scale();
            resizeStartWidth = widget.scaledWidth();
            resizeStartHeight = widget.scaledHeight();
            resizeChanged = false;
            return true;
        }
        return false;
    }

    public static boolean drag(double mouseX, double mouseY) {
        if (!open || dragging < 0 || CheatClient.MODULES == null) {
            return false;
        }
        // The corner handle is a pure resize: it never moves the widget and it skips
        // the move snapping, because the anchor (the top-left corner) does not change.
        if (dragging == 3 && draggingWidget != null) {
            resize(draggingWidget, mouseX, mouseY);
            return true;
        }
        int dx = (int) mouseX - grabX;
        int dy = (int) mouseY - grabY;
        int[] snapped = snap(dragLeft + dx, dragTop + dy, currentWidth(), currentHeight());
        // Convert the snapped screen box back into the module's offset. The base of
        // every offset is the drag-start left/top minus the drag-start offset, so the
        // existing click/drag path keeps working unchanged.
        int offsetX = startX + snapped[0] - dragLeft;
        int offsetY = startY + snapped[1] - dragTop;
        if (dragging == 0) {
            TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
            if (target != null) {
                target.setOffset(offsetX, offsetY);
            }
        } else if (dragging == 2 && draggingWidget != null) {
            draggingWidget.setOffset(offsetX, offsetY);
        } else {
            HudStats stats = CheatClient.MODULES.get(HudStats.class);
            if (stats != null) {
                stats.setOffset(offsetX, offsetY);
            }
        }
        return true;
    }

    /**
     * Resizes the widget from the bottom-right handle. The scale follows the mouse
     * movement proportionally to the box the handle was grabbed on: dragging the handle
     * right/down grows the widget, left/up shrinks it, by half of the relative movement
     * on both axes. The top-left corner is the anchor, so the widget never moves.
     * {@link HudWidget#setScale(float)} clamps the result to 50..200%.
     */
    private static void resize(HudWidget widget, double mouseX, double mouseY) {
        if (resizeStartWidth <= 0 || resizeStartHeight <= 0) {
            return;
        }
        float dx = (float) (mouseX - grabX) / resizeStartWidth;
        float dy = (float) (mouseY - grabY) / resizeStartHeight;
        float previous = widget.scale();
        widget.setScale(resizeStartScale * (1.0f + (dx + dy) * 0.5f));
        if (widget.scale() != previous) {
            resizeChanged = true;
        }
    }

    /**
     * Snaps the dragged box (left/top, centre and far edges) to the centre axes, the
     * screen edges, the other previews and the 8 px grid. Returns the snapped left/top
     * and stores the guide line positions in screen coordinates.
     */
    private static int[] snap(int left, int top, int w, int h) {
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        List<int[]> others = otherBounds();
        guideX = -1;
        guideY = -1;
        int[] x = snapAxis(left, w, screenW, others, true);
        int[] y = snapAxis(top, h, screenH, others, false);
        if (x[1] >= 0) {
            guideX = x[1];
        }
        if (y[1] >= 0) {
            guideY = y[1];
        }
        return new int[]{x[0], y[0]};
    }

    private static int[] snapAxis(int start, int size, int screen, List<int[]> others, boolean horizontal) {
        int[] features = {start, start + size / 2, start + size};
        int[] best = null;
        // The centre axis is the main guide; the screen edges keep the old 6 px feel.
        best = consider(best, features, screen / 2, SNAP, 0, screen);
        best = consider(best, new int[]{features[0]}, 0, EDGE_SNAP, 1, screen);
        best = consider(best, new int[]{features[2]}, screen, EDGE_SNAP, 1, screen);
        // Edges and centres of every other preview.
        for (int[] other : others) {
            int otherStart = horizontal ? other[0] : other[1];
            int otherSize = horizontal ? other[2] : other[3];
            best = consider(best, features, otherStart, SNAP, 2, screen);
            best = consider(best, features, otherStart + otherSize / 2, SNAP, 2, screen);
            best = consider(best, features, otherStart + otherSize, SNAP, 2, screen);
        }
        // Grid lines stay active only while the grid is visible.
        if (gridVisible) {
            for (int feature : features) {
                int target = Math.round((float) feature / GRID_STEP) * GRID_STEP;
                best = consider(best, new int[]{feature}, target, SNAP, 3, screen);
            }
        }
        return best == null ? new int[]{start, -1} : new int[]{start + best[0], best[1]};
    }

    /**
     * Candidate = {delta, guide line, priority}. The smallest distance wins; on a
     * tie the lower priority wins, so a real axis or edge beats a grid line.
     */
    private static int[] consider(int[] best, int[] features, int target,
                                  int limit, int priority, int screen) {
        if (target < 0 || target > screen) {
            return best;
        }
        for (int feature : features) {
            int delta = target - feature;
            int distance = Math.abs(delta);
            if (distance > limit) {
                continue;
            }
            if (best == null || distance < Math.abs(best[0])
                    || (distance == Math.abs(best[0]) && priority < best[2])) {
                best = new int[]{delta, target, priority};
            }
        }
        return best;
    }

    /** Bounds of every preview except the one being dragged, in screen coordinates. */
    private static List<int[]> otherBounds() {
        List<int[]> bounds = new ArrayList<>();
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        if (dragging != 0) {
            TargetHUD target = CheatClient.MODULES.get(TargetHUD.class);
            if (target != null) {
                bounds.add(new int[]{target.panelLeft(), target.panelTop(),
                        target.panelWidth(), target.panelHeight()});
            }
        }
        if (dragging != 1) {
            HudStats stats = CheatClient.MODULES.get(HudStats.class);
            if (stats != null) {
                bounds.add(new int[]{screenW / 2 - 60 + stats.offsetX(),
                        screenH / 2 + stats.offsetY(),
                        STATS_PREVIEW_WIDTH, STATS_PREVIEW_HEIGHT});
            }
        }
        for (var module : CheatClient.MODULES.all()) {
            if (module instanceof HudWidget widget && (dragging != 2 || widget != draggingWidget)) {
                // Scaled bounds: snapping must see the box the user actually sees.
                bounds.add(new int[]{widget.screenX(), widget.screenY(),
                        widget.scaledWidth(), widget.scaledHeight()});
            }
        }
        return bounds;
    }

    private static int currentWidth() {
        if (dragging == 0) {
            TargetHUD target = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(TargetHUD.class);
            return target == null ? 1 : target.panelWidth();
        }
        if (dragging == 2 && draggingWidget != null) {
            return draggingWidget.scaledWidth();
        }
        return STATS_PREVIEW_WIDTH;
    }

    private static int currentHeight() {
        if (dragging == 0) {
            TargetHUD target = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(TargetHUD.class);
            return target == null ? 1 : target.panelHeight();
        }
        if (dragging == 2 && draggingWidget != null) {
            return draggingWidget.scaledHeight();
        }
        return STATS_PREVIEW_HEIGHT;
    }

    /** Alignment guides while dragging: white lines, brighter than axes and grid. */
    public static void renderGuides(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        if (guideX >= 0) {
            int x = Math.max(0, Math.min(screenW - 1, guideX));
            context.fill(x, 0, x + 1, screenH, GUIDE_COLOR);
        }
        if (guideY >= 0) {
            int y = Math.max(0, Math.min(screenH - 1, guideY));
            context.fill(0, y, screenW, y + 1, GUIDE_COLOR);
        }
    }

    public static void release() {
        if (dragging >= 0) {
            if (dragging == 3 && draggingWidget != null && resizeChanged) {
                CheatClient.LOGGER.info("[hud] {} resized to {}%", draggingWidget.name,
                        Math.round(draggingWidget.scale() * 100f));
            }
            // The new Widget Scale lives in the module's NumberSetting, exactly like the
            // offset, so one save here persists both the move and the size.
            if (CheatClient.CONFIG != null) {
                CheatClient.CONFIG.save();
            }
        }
        dragging = -1;
        draggingWidget = null;
        resizeChanged = false;
        guideX = -1;
        guideY = -1;
    }
}
