package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.HudWidget;
import com.he.cheatclient.module.render.MediaPlayer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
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
 * Generic HUD widgets have a 6x6 resize handle opposite their chosen anchor.
 * Dragging it scales from 50% to 200% around that anchor. Legacy layouts keep
 * their original top-left pivot. The body drag stays a pure move.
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
    /** Bottom-right resize handle: a 6x6 accent square, like a window corner. */
    private static final int RESIZE_MARKER = 6;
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
    static final java.util.Set<Module> selected = new java.util.LinkedHashSet<>();
    static boolean previewOnly;
    private static HudBox moving;
    private static List<HudBox> movingGroup = List.of();
    private static boolean flashX, flashY;
    private static long flashUntil;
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
        selected.clear();
        previewOnly = false;
        flashUntil = 0;
        open = value;
        dragging = -1;
        moving = null;
        movingGroup = List.of();
        draggingWidget = null;
        resizeChanged = false;
        guideX = -1;
        guideY = -1;
    }

    public static void toggle() {
        flashUntil = 0;
        open = !open;
        dragging = -1;
        moving = null;
        movingGroup = List.of();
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

    static boolean visible(Module module) {
        // Audition the selected player without starting its Windows media helper.
        return module.isEnabled() || (selected.contains(module)
                && (!previewOnly || module instanceof MediaPlayer
                    || module instanceof com.he.cheatclient.module.render.StatisticsHud
                    || module instanceof com.he.cheatclient.module.render.FightTracker));
    }

    static List<HudBox> boxes() {
        return CheatClient.MODULES.all().stream().filter(HudEditor::visible)
                .map(HudBox::of).filter(java.util.Objects::nonNull).toList();
    }

    public static void render(DrawContext context, int mouseX, int mouseY, GuiMetrics m) {
        if (!open || CheatClient.MODULES == null) return;
        for (Module module : CheatClient.MODULES.all()) {
            if (!visible(module)) continue;
            if (module instanceof TargetHUD target) target.renderPreview(context);
            if (module instanceof HudStats stats) stats.renderPreview(context);
            if (module instanceof HudWidget widget) renderPreview(context, widget);
        }
        if (previewOnly) return;
        List<HudBox> boxes = boxes();
        List<Caption> labels = new ArrayList<>();
        for (HudBox box : boxes) {
            boolean hover = box.contains(mouseX, mouseY);
            boolean focus = selected.contains(box.owner());
            boolean conflict = boxes.stream().anyMatch(box::overlaps);
            int color = conflict ? Theme.DANGER : Theme.ACCENT;
            if (focus || hover || conflict) {
                Theme.border(context, box.x()-2, box.y()-2, box.w()+4, box.h()+4, 3,
                        Theme.alpha(color, focus || hover ? 240 : 140));
            }
            if (!hover && !focus) continue;
            String name = box.owner().name.replace("Widget", "");
            if (box.style().locked.get()) name += " · закреплён";
            if (!box.owner().isEnabled()) name += " · выкл";
            if (conflict) name += " · пересечение";
            if (hover || selected.size() == 1) labels.add(new Caption(box.x()-2, box.y()-2, box.h()+4, name));
            if (box.owner() instanceof HudWidget widget && !widget.hasOwnScale() && !box.style().locked.get()) {
                drawResizeHandle(context, widget);
                if (dragging == 3 && widget == draggingWidget) drawScaleLabel(context, widget);
            }
        }
        for (Caption label : labels) drawCaption(context, label);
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

    /** The handle must not coincide with a fixed right/bottom anchor. */
    private static int resizeHandleLeft(HudWidget widget) {
        HudAnchor point = widget.appearance.point();
        return widget.screenX() + (point != null && point.column() == 2 ? 0
                : Math.max(0, widget.scaledWidth() - RESIZE_MARKER));
    }

    private static int resizeHandleTop(HudWidget widget) {
        HudAnchor point = widget.appearance.point();
        return widget.screenY() + (point != null && point.row() == 2 ? 0
                : Math.max(0, widget.scaledHeight() - RESIZE_MARKER));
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
        Theme.rounded(context, left, top, RESIZE_MARKER, RESIZE_MARKER, 1, Theme.ACCENT);
    }

    /** "150%" above the handle while the widget is hovered or being resized. */
    private static void drawScaleLabel(DrawContext context, HudWidget widget) {
        String label = Math.round(widget.scale() * 100f) + "%";
        UiFont.SMALL_BOLD.drawRight(context, MinecraftClient.getInstance().textRenderer, label,
                Math.max(28, resizeHandleLeft(widget) + RESIZE_MARKER),
                Math.max(1, resizeHandleTop(widget) - 11),
                Theme.ACCENT);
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
        for (HudBox box : boxes()) {
            if (left < box.x()+box.w() && left+plateWidth > box.x()
                    && top < box.y()+box.h() && top+plateHeight > box.y()) return;
        }
        Theme.rounded(context, left, top, plateWidth, plateHeight, LABEL_RADIUS, LABEL_BACKGROUND);
        UiFont.HUD.drawBaseline(context, textRenderer, text, left + LABEL_PAD_X,
                UiFont.HUD.baselineInBox(top, plateHeight), Theme.TEXT_DIM);
    }

    public static boolean click(double mouseX, double mouseY) {
        return select(mouseX, mouseY, false);
    }

    static boolean select(double mouseX, double mouseY, boolean multi) {
        if (!open || previewOnly || CheatClient.MODULES == null) return false;
        flashUntil = 0;
        for (HudBox box : boxes().reversed()) {
            boolean corner = box.owner() instanceof HudWidget w && !w.hasOwnScale()
                    && onResizeHandle(w, mouseX, mouseY);
            if (!corner && !box.contains(mouseX, mouseY)) continue;
            if (multi) {
                if (!selected.add(box.owner())) selected.remove(box.owner());
                return true;
            }
            boolean group = !corner && selected.size() > 1 && selected.contains(box.owner());
            if (!group) {
                selected.clear();
                selected.add(box.owner());
            }
            if (box.style().locked.get()) return true;
            moving = box;
            movingGroup = group ? HudArrange.movable() : List.of(box);
            grabX = (int)mouseX;
            grabY = (int)mouseY;
            dragging = corner ? 3 : 2;
            if (corner) {
                draggingWidget = (HudWidget)box.owner();
                resizeStartScale = draggingWidget.scale();
                resizeStartWidth = box.w();
                resizeStartHeight = box.h();
                resizeChanged = false;
            }
            return true;
        }
        selected.clear();
        return false;
    }

    public static boolean drag(double mouseX, double mouseY) {
        if (!open || previewOnly || moving == null || dragging < 0 || moving.style().locked.get()) return false;
        if (dragging == 3) {
            resize(draggingWidget, mouseX, mouseY);
            if (moving.anchorIndex() < 0) HudBox.of(draggingWidget).move(moving.x(), moving.y());
        } else {
            int[] xy = snap(moving.x() + (int)mouseX - grabX, moving.y() + (int)mouseY - grabY,
                    moving.w(), moving.h());
            HudArrange.translate(movingGroup, xy[0] - moving.x(), xy[1] - moving.y());
        }
        return true;
    }

    private static void resize(HudWidget widget, double mouseX, double mouseY) {
        if (resizeStartWidth <= 0 || resizeStartHeight <= 0) {
            return;
        }
        float dx = (float) (mouseX - grabX) / resizeStartWidth;
        float dy = (float) (mouseY - grabY) / resizeStartHeight;
        HudAnchor point = widget.appearance.point();
        if (point != null) {
            // Moving one edge by a pixel grows a centered widget by two pixels.
            dx *= point.column() == 2 ? -1 : point.column() == 1 ? 2 : 1;
            dy *= point.row() == 2 ? -1 : point.row() == 1 ? 2 : 1;
        }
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

    /** Exclude every member of the drag; a group must not snap to itself. */
    private static List<int[]> otherBounds() {
        return boxes().stream().filter(b -> movingGroup.stream().noneMatch(m -> m.owner() == b.owner()))
                .map(b -> new int[]{b.x(), b.y(), b.w(), b.h()}).toList();
    }

    static void flashCenter(boolean horizontal, boolean vertical) {
        flashX = horizontal;
        flashY = vertical;
        flashUntil = System.nanoTime() + 850_000_000L;
    }

    public static void renderGuides(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        int screenW = client.getWindow().getScaledWidth();
        int screenH = client.getWindow().getScaledHeight();
        if (flashUntil != 0 && flashUntil - System.nanoTime() > 0) {
            if (flashX) context.fill(screenW/2, 0, screenW/2+1, screenH, GUIDE_COLOR);
            if (flashY) context.fill(0, screenH/2, screenW, screenH/2+1, GUIDE_COLOR);
        }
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
        moving = null;
        movingGroup = List.of();
        draggingWidget = null;
        resizeChanged = false;
        guideX = -1;
        guideY = -1;
    }
}
