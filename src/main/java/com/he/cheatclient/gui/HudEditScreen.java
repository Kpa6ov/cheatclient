package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.ModuleManager;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Full-screen HUD layout editor.
 * <p>
 * There is no list column any more: the whole logical screen IS the HUD canvas. The
 * editor draws the widgets at {@code sceneScale = 1} in the real GUI-pixel coordinates
 * the live HUD uses - no scene matrix, no scissor, no centring - so a widget shown by
 * the editor is at exactly the place it will occupy in the game. The mouse is mapped to
 * the canvas 1:1 as well, which is what the drag / resize-hitbox / snap / grid code in
 * {@link HudEditor} already expects.
 * <p>
 * The only chrome is a thin top strip ({@value #BAR_BG}): a title chip that collapses
 * the strip, one toggle chip per visual HUD element, and the grid switch plus the exit
 * hint on the right. The strip wraps its chips onto as many rows as the window needs and
 * can be collapsed to the single title chip, which leaves the top edge of the canvas
 * free for placing widgets there.
 */
public class HudEditScreen extends Screen {
    /** Transparent-enough strip requested for the editor chrome. */
    private static final int BAR_BG = 0xAA000000;
    /** Height of one chip row; the whole strip is {@code PAD + rows * ROW_H ...}. */
    private static final int ROW_H = 18;
    /** Outer padding of the strip and the left/right margin of the title chip. */
    private static final int PAD = 2;
    /** Vertical gap between two chip rows. */
    private static final int ROW_GAP = 2;
    /** Horizontal gap between two chips. */
    private static final int CHIP_GAP = 3;
    /** Inner horizontal padding of a chip around its label. */
    private static final int CHIP_PAD_X = 5;
    private static final int CHIP_RADIUS = 3;
    /**
     * Title chip labels. The triangles are U+25BC/U+25BA because the bundled Inter
     * semibold font has those glyphs (the small U+25BE/U+25B8 variants are missing and
     * would render as tofu).
     */
    private static final String TITLE_EXPANDED = "HUD \u25BC";
    private static final String TITLE_COLLAPSED = "HUD \u25BA";
    private static final String GRID_ON = "\u0421\u0435\u0442\u043a\u0430 (G): \u0432\u043a\u043b";
    private static final String GRID_OFF = "\u0421\u0435\u0442\u043a\u0430 (G): \u0432\u044b\u043a\u043b";
    private static final String ESC_HINT = "Esc \u2014 \u0432\u044b\u0445\u043e\u0434";
    private static final String HINT_SEPARATOR = " \u00b7 ";

    /**
     * Short chip names for the HUD elements, keyed by the module's internal name. The
     * labels are deliberately shorter than the module names: the strip has to hold every
     * element without scrolling.
     */
    private static final Map<String, String> CHIP_LABELS = Map.ofEntries(
            Map.entry("CoordWidget", "Coord"),
            Map.entry("FpsWidget", "FPS"),
            Map.entry("TpsWidget", "TPS"),
            Map.entry("SpeedWidget", "Speed"),
            Map.entry("PotionsWidget", "Potions"),
            Map.entry("CooldownsWidget", "Cooldowns"),
            Map.entry("KeybindsWidget", "Keybinds"),
            Map.entry("PlayerListWidget", "PlayerList"),
            Map.entry("StaffWidget", "Staff"),
            Map.entry("Notifications", "Notifications"),
            Map.entry("MediaPlayer", "MediaPlayer"),
            Map.entry("HudStats", "HudStats"),
            Map.entry("TargetHUD", "TargetHUD"),
            Map.entry("Nametags", "Nametags"),
            Map.entry("InventoryWidget", "Inventory"),
            Map.entry("ContainerWidget", "Container"));

    /**
     * Chip order, mirroring the requested element list. Inventory and Container are
     * listed after it: they are {@code HudWidget}s as well, and once the ClickGUI list
     * hides every HudWidget they would have no other place to be switched on.
     */
    private static final List<String> CHIP_ORDER = List.of(
            "CoordWidget", "FpsWidget", "TpsWidget", "SpeedWidget",
            "PotionsWidget", "CooldownsWidget", "KeybindsWidget", "PlayerListWidget",
            "StaffWidget", "Notifications", "MediaPlayer", "HudStats",
            "TargetHUD", "Nametags", "InventoryWidget", "ContainerWidget");

    /**
     * Collapsed/expanded state of the chip strip. Static on purpose: it survives closing
     * and reopening the editor during one session, and it is intentionally NOT persisted
     * to the config (the next launch always starts expanded).
     */
    private static boolean panelCollapsed;

    /** Guards key-repeat for G, which only stops on key release. */
    private boolean gridKeyHeld;
    /** Guards key-repeat for H, which only stops on key release. */
    private boolean panelKeyHeld;

    private record Chip(Module module, String label, int x, int y, int w, int h) {
    }

    private final List<Chip> chips = new ArrayList<>();

    // Geometry of the last frame, recomputed by layoutBar() in render().
    private int barHeight;
    private int headerX;
    private int headerY;
    private int headerW;
    private int headerH;
    private int gridX;
    private int gridY;
    private int gridW;
    private int gridH;
    private int escX;
    private int escY;
    private int escW;
    private int escH;
    /** X of the "Сетка (G)" hint when the strip is collapsed (passive text). */
    private int collapsedGridX;
    /** X of the "Esc — выход" hint when the strip is collapsed (passive text). */
    private int collapsedEscX;

    private final Screen parent;

    public HudEditScreen(Screen parent) {
        super(Text.literal("HUD"));
        this.parent = parent;
        HudEditor.setOpen(true);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        UiFont.setScale(1f);
        GuiMetrics metrics = GuiMetrics.of(1f);
        // A light dim keeps the editor readable without lying about the HUD geometry:
        // the canvas below is the game screen 1:1, only darkened.
        context.fill(0, 0, width, height, 0x66000000);
        layoutBar();
        // sceneScale is exactly 1: the live HUD is drawn straight into screen coordinates
        // - no matrix, no scissor, no centring - so preview and game cannot disagree.
        HudEditor.renderGrid(context);
        HudEditor.render(context, mouseX, mouseY, metrics);
        HudEditor.renderGuides(context);
        // The strip is chrome: it is drawn last and swallows clicks inside its own bounds
        // only (collapsed, those are just the title chip).
        renderBar(context, mouseX, mouseY);
    }

    /**
     * Fills in the strip geometry for the current frame: the title chip, the grid switch
     * and the exit hint on the right of the first row, then every visual element chip,
     * wrapped to a new row whenever the remaining width of the current row is too small.
     */
    private void layoutBar() {
        chips.clear();
        headerX = PAD;
        headerY = PAD;
        headerH = ROW_H;
        headerW = chipWidth(panelCollapsed ? TITLE_COLLAPSED : TITLE_EXPANDED);

        String gridLabel = gridLabel();
        gridW = chipWidth(gridLabel);
        gridH = ROW_H;
        gridY = PAD;
        escW = UiFont.SMALL.width(textRenderer, ESC_HINT);
        escH = ROW_H;
        escY = PAD;
        escX = Math.max(PAD, width - PAD - escW);
        gridX = Math.max(PAD, escX - CHIP_GAP - gridW);

        if (panelCollapsed) {
            // Only the title chip plus a passive hint remain on the canvas; barHeight = 0
            // means no full-width strip and nothing but the chip can capture a click.
            barHeight = 0;
            collapsedGridX = headerX + headerW + CHIP_GAP + 2;
            collapsedEscX = collapsedGridX + UiFont.SMALL.width(textRenderer, gridLabel)
                    + UiFont.SMALL.width(textRenderer, HINT_SEPARATOR) + 1;
            return;
        }

        List<Module> elements = visualElements();
        // First row shares its space with the right-hand grid/exit block; later rows use
        // the whole width because that block lives on the title row only.
        int limit = Math.max(PAD, gridX - CHIP_GAP);
        int x = headerX + headerW + CHIP_GAP;
        int y = PAD;
        for (Module module : elements) {
            String label = chipLabel(module);
            int w = Math.min(chipWidth(label), Math.max(1, width - PAD * 2));
            if (x + w > limit) {
                x = PAD;
                y += ROW_H + ROW_GAP;
                limit = Math.max(PAD, width - PAD);
            }
            chips.add(new Chip(module, label, x, y, w, ROW_H));
            x += w + CHIP_GAP;
        }
        int rows = 1 + Math.max(0, y - PAD) / (ROW_H + ROW_GAP);
        barHeight = PAD + rows * ROW_H + (rows - 1) * ROW_GAP + PAD;
    }

    /** Every visual HUD element (HudWidget, TargetHUD, HudStats, Nametags) in chip order. */
    private List<Module> visualElements() {
        List<Module> result = new ArrayList<>();
        if (CheatClient.MODULES == null) {
            return result;
        }
        Map<String, Module> byName = new LinkedHashMap<>();
        for (Module module : CheatClient.MODULES.all()) {
            if (ModuleManager.isHudElement(module)) {
                byName.put(module.name, module);
            }
        }
        for (String name : CHIP_ORDER) {
            Module module = byName.remove(name);
            if (module != null) {
                result.add(module);
            }
        }
        // Anything a future HUD widget adds still gets a chip instead of disappearing.
        result.addAll(byName.values());
        return result;
    }

    private String chipLabel(Module module) {
        String label = CHIP_LABELS.get(module.name);
        if (label != null) {
            return label;
        }
        return module.name.endsWith("Widget")
                ? module.name.substring(0, module.name.length() - "Widget".length())
                : module.name;
    }

    private int chipWidth(String label) {
        return UiFont.SMALL_BOLD.width(textRenderer, label) + CHIP_PAD_X * 2;
    }

    private static String gridLabel() {
        return HudEditor.isGridVisible() ? GRID_ON : GRID_OFF;
    }

    /** Draws the strip and its chips; nothing is drawn outside the strip when collapsed. */
    private void renderBar(DrawContext context, int mouseX, int mouseY) {
        if (panelCollapsed) {
            // No full-width backing: only the title chip and the passive hint remain, so
            // the rest of the top edge is clean canvas and clicks there reach the widgets.
            drawTitleChip(context, mouseX, mouseY);
            drawCollapsedHint(context, gridLabel(), collapsedGridX);
            drawCollapsedHint(context, ESC_HINT, collapsedEscX);
            return;
        }
        context.fill(0, 0, width, barHeight, BAR_BG);
        context.fill(0, Math.max(0, barHeight - 1), width, barHeight, 0x22FFFFFF);

        drawTitleChip(context, mouseX, mouseY);
        for (Chip chip : chips) {
            boolean hovered = inside(mouseX, mouseY, chip.x(), chip.y(), chip.w(), chip.h());
            drawToggleChip(context, chip.x(), chip.y(), chip.w(), chip.h(), chip.label(),
                    chip.module().isEnabled(), hovered);
        }
        boolean gridHovered = inside(mouseX, mouseY, gridX, gridY, gridW, gridH);
        drawToggleChip(context, gridX, gridY, gridW, gridH, gridLabel(),
                HudEditor.isGridVisible(), gridHovered);
        boolean escHovered = inside(mouseX, mouseY, escX, escY, escW, escH);
        UiFont.SMALL.drawBaseline(context, textRenderer, ESC_HINT, escX,
                UiFont.SMALL.baselineInBox(escY, escH),
                escHovered ? Theme.TEXT : Theme.TEXT_DIM);
    }

    /** Compact {@code HUD ▾} / {@code HUD ▸} chip that toggles the whole strip. */
    private void drawTitleChip(DrawContext context, int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, headerX, headerY, headerW, headerH);
        Theme.rounded(context, headerX, headerY, headerW, headerH, CHIP_RADIUS,
                hovered ? 0x38FFFFFF : 0x26FFFFFF);
        Theme.border(context, headerX, headerY, headerW, headerH, CHIP_RADIUS, 0x40FFFFFF);
        UiFont.SMALL_BOLD.drawCenteredY(context, textRenderer,
                panelCollapsed ? TITLE_COLLAPSED : TITLE_EXPANDED,
                headerX + headerW / 2, headerY + headerH / 2, Theme.TEXT);
    }

    /** One chip of the strip: the label in the accent colour when the module is on. */
    private void drawToggleChip(DrawContext context, int x, int y, int w, int h, String label,
                                boolean enabled, boolean hovered) {
        int fill;
        int border;
        int text;
        if (enabled) {
            fill = Theme.alpha(Theme.ACCENT, hovered ? 62 : 40);
            border = Theme.alpha(Theme.ACCENT, hovered ? 230 : 180);
            text = Theme.ACCENT;
        } else {
            fill = hovered ? 0x2EFFFFFF : 0x14FFFFFF;
            border = hovered ? 0x4AFFFFFF : 0x2AFFFFFF;
            text = Theme.TEXT_DIM;
        }
        Theme.rounded(context, x, y, w, h, CHIP_RADIUS, fill);
        Theme.border(context, x, y, w, h, CHIP_RADIUS, border);
        String fitted = UiFont.SMALL_BOLD.trim(textRenderer, label,
                Math.max(8, w - CHIP_PAD_X * 2));
        UiFont.SMALL_BOLD.drawCenteredY(context, textRenderer, fitted, x + w / 2,
                y + h / 2, text);
    }

    /** Small passive hint next to the collapsed title chip; it never captures clicks. */
    private void drawCollapsedHint(DrawContext context, String text, int x) {
        int top = Math.round(headerY + (ROW_H - UiFont.SMALL.capHeight()) / 2f);
        UiFont.SMALL.drawShadow(context, textRenderer, text, x, top, Theme.TEXT_DIM);
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mouseX = click.x();
        double mouseY = click.y();
        // The title chip is always live: when the strip is collapsed it is the only
        // chrome on screen, so it is checked before anything else.
        if (inside(mouseX, mouseY, headerX, headerY, headerW, headerH)) {
            panelCollapsed = !panelCollapsed;
            return true;
        }
        if (!panelCollapsed && inside(mouseX, mouseY, 0, 0, width, barHeight)) {
            for (Chip chip : chips) {
                if (inside(mouseX, mouseY, chip.x(), chip.y(), chip.w(), chip.h())) {
                    chip.module().setEnabled(!chip.module().isEnabled());
                    if (CheatClient.CONFIG != null) {
                        CheatClient.CONFIG.save();
                    }
                    return true;
                }
            }
            if (inside(mouseX, mouseY, gridX, gridY, gridW, gridH)) {
                HudEditor.toggleGrid();
                return true;
            }
            if (inside(mouseX, mouseY, escX, escY, escW, escH)) {
                exitEditor();
            }
            // The whole strip is chrome: a click on the backing must never fall through
            // to a widget hidden underneath it.
            return true;
        }
        // Everything outside the strip belongs to the HUD canvas, in the very same
        // coordinates the live HUD uses: no scene-scale mapping is involved.
        HudEditor.click(mouseX, mouseY);
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        // 1:1 canvas coordinates: the drag code needs no inverse scene transform.
        HudEditor.drag(click.x(), click.y());
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        HudEditor.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount,
                                 double verticalAmount) {
        // The strip has no scrollable list any more; the wheel is not used by the canvas.
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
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
        if (key == GLFW.GLFW_KEY_H) {
            // H collapses/expands the chip strip, so the canvas can be used without
            // the mouse reaching the title chip.
            if (!panelKeyHeld) {
                panelKeyHeld = true;
                panelCollapsed = !panelCollapsed;
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            exitEditor();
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
        if (input.key() == GLFW.GLFW_KEY_H) {
            panelKeyHeld = false;
            return true;
        }
        return super.keyReleased(input);
    }

    /** Closes the editor, releasing any drag and saving the final offsets. */
    private void exitEditor() {
        HudEditor.setOpen(false);
        HudEditor.release();
        if (CheatClient.CONFIG != null) {
            CheatClient.CONFIG.save();
        }
        client.setScreen(null);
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
