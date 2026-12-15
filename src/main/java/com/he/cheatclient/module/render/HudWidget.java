package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.client.gui.DrawContext;

/**
 * Base for every HUD readout. Each widget owns its offset, size and drawing, so the
 * HUD editor can list them generically instead of knowing every class by name.
 */
public abstract class HudWidget extends Module {
    /** Lower bound of the HUD editor's corner resize, 50%. */
    public static final float MIN_SCALE = 0.5f;
    /** Upper bound of the HUD editor's corner resize, 200%. */
    public static final float MAX_SCALE = 2.0f;

    private final NumberSetting offsetX = add(new NumberSetting("Offset X", 0, -8192, 8192, 1));
    private final NumberSetting offsetY = add(new NumberSetting("Offset Y", 0, -8192, 8192, 1));
    /**
     * Whole-widget multiplier from the HUD editor's bottom-right handle, 1.0 = 100%.
     * Stored as a {@link NumberSetting} so it lives next to {@code Offset X/Y} and is
     * serialized by the config with every other widget setting. The renderer applies it
     * as a matrix around the widget's top-left corner; the widget's own drawing code
     * stays in unscaled coordinates.
     */
    private final NumberSetting scale = addScaleSetting();

    /**
     * "Widget Scale" for the HUD editor's corner handle. {@link MediaPlayer} already has
     * its own Scale setting that scales both its drawing and its button hit zones, so the
     * outer multiplier is hidden there instead of duplicating the control (and the corner
     * handle is not offered for it either, see {@link #hasOwnScale()}).
     */
    private NumberSetting addScaleSetting() {
        NumberSetting setting = new NumberSetting("Widget Scale", 1.0, MIN_SCALE, MAX_SCALE, 0.01);
        setting.visibleWhen(() -> !hasOwnScale());
        add(setting);
        return setting;
    }

    /**
     * True for widgets that scale themselves through their own setting: MediaPlayer's
     * own "Scale" changes the layout and the click zones together, so the outer matrix
     * and the corner handle must stay away from it.
     */
    public final boolean hasOwnScale() {
        return this instanceof MediaPlayer;
    }

    /** Multiplier the HUD renderer applies around the widget's top-left corner. */
    public final float renderScale() {
        return hasOwnScale() ? 1.0f : scale();
    }

    protected HudWidget(String name, String description) {
        super(name, description, Category.RENDER);
    }

    protected HudWidget(String name, String description, int defaultX, int defaultY) {
        this(name, description);
        setOffset(defaultX, defaultY);
    }

    public final com.he.cheatclient.gui.HudAppearance appearance =
            new com.he.cheatclient.gui.HudAppearance(this);

    public final int offsetX() {
        return offsetX.get().intValue();
    }

    public final int offsetY() {
        return offsetY.get().intValue();
    }

    public final void setOffset(int x, int y) {
        offsetX.set((double) Math.max(-8192, Math.min(8192, x)));
        offsetY.set((double) Math.max(-8192, Math.min(8192, y)));
    }

    /** Whole-widget multiplier from the HUD editor's corner handle, 0.5 .. 2.0. */
    public final float scale() {
        return scale.get().floatValue();
    }

    /** Sets the whole-widget multiplier; the value is clamped to 0.5 .. 2.0. */
    public final void setScale(float value) {
        scale.set((double) Math.max(MIN_SCALE, Math.min(MAX_SCALE, value)));
    }

    /** Width on screen: the widget's own width multiplied by {@link #renderScale()}. */
    public final int scaledWidth() {
        return Math.max(1, Math.round(widgetWidth() * renderScale()));
    }

    /** Height on screen: the widget's own height multiplied by {@link #renderScale()}. */
    public final int scaledHeight() {
        return Math.max(1, Math.round(widgetHeight() * renderScale()));
    }

    /** Left edge in scaled screen coordinates. */
    public final int screenX() {
        return appearance.screenX(mc.getWindow().getScaledWidth(), scaledWidth(), offsetX());
    }

    public final int screenY() {
        return appearance.screenY(mc.getWindow().getScaledHeight(), scaledHeight(), offsetY());
    }

    /** Height of the last drawn frame; list widgets keep it in sync with their rows. */
    protected int dynamicHeight = com.he.cheatclient.gui.HudStyle.HEIGHT;

    protected final void setRows(int rows) {
        dynamicHeight = rows <= 0 ? 0 : rows * (com.he.cheatclient.gui.HudStyle.HEIGHT + 2) - 2;
    }

    public abstract int widgetWidth();

    public int widgetHeight() {
        return dynamicHeight;
    }

    /** Draws the widget; {@code preview} swaps live data for sample data. */
    public abstract void renderWidget(DrawContext context, boolean preview);

    /** Called by the HUD renderer every frame when the module is enabled. */
    public final void renderHud(DrawContext context) {
        if (mc.player == null) {
            return;
        }
        renderWidget(context, false);
    }
}
