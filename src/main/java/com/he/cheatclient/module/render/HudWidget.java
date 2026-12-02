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
    private final NumberSetting offsetX = add(new NumberSetting("Offset X", 0, -400, 400, 1));
    private final NumberSetting offsetY = add(new NumberSetting("Offset Y", 0, -400, 400, 1));

    protected HudWidget(String name, String description) {
        super(name, description, Category.RENDER);
    }

    protected HudWidget(String name, String description, int defaultX, int defaultY) {
        this(name, description);
        setOffset(defaultX, defaultY);
    }

    public final int offsetX() {
        return offsetX.get().intValue();
    }

    public final int offsetY() {
        return offsetY.get().intValue();
    }

    public final void setOffset(int x, int y) {
        offsetX.set((double) Math.max(-400, Math.min(400, x)));
        offsetY.set((double) Math.max(-400, Math.min(400, y)));
    }

    /** Left edge in scaled screen coordinates. */
    public final int screenX() {
        return mc.getWindow().getScaledWidth() / 2 + offsetX();
    }

    public final int screenY() {
        return mc.getWindow().getScaledHeight() / 2 + offsetY();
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
