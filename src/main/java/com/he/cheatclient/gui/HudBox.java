// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.HudWidget;
import com.he.cheatclient.module.render.MediaPlayer;
import net.minecraft.client.MinecraftClient;

/** Immutable measurement for a single frame/gesture. dx and dy are the saved anchor offsets. */
record HudBox(Module owner, int x, int y, int w, int h, int dx, int dy, HudAppearance style) {
    static HudBox of(Module module) {
        int w, h, dx, dy;
        HudAppearance style;
        if (module instanceof HudWidget widget) {
            w = widget.scaledWidth();
            h = widget.scaledHeight();
            dx = widget.offsetX();
            dy = widget.offsetY();
            style = widget.appearance;
        } else if (module instanceof TargetHUD target) {
            w = target.panelWidth();
            h = target.panelHeight();
            dx = target.offsetX();
            dy = target.offsetY();
            style = target.appearance;
        } else if (module instanceof HudStats stats) {
            w = stats.panelWidth();
            h = stats.panelHeight();
            dx = stats.offsetX();
            dy = stats.offsetY();
            style = stats.appearance;
        } else return null;
        var window = MinecraftClient.getInstance().getWindow();
        return new HudBox(module, style.screenX(window.getScaledWidth(), w, dx),
                style.screenY(window.getScaledHeight(), h, dy), w, h, dx, dy, style);
    }

    boolean contains(double mx, double my) {
        return mx >= x-2 && mx < x+w+2 && my >= y-2 && my < y+h+2;
    }

    boolean overlaps(HudBox b) {
        return b.owner != owner && x < b.x+b.w && b.x < x+w && y < b.y+b.h && b.y < y+h;
    }

    int anchorIndex() {
        HudAnchor point = style.point();
        return point == null ? -1 : point.ordinal();
    }

    void anchor(int index) {
        if (style.locked.get()) return;
        HudAnchor point = HudAnchor.at(index);
        style.anchor.set(point.label());
        offset(0, 0);
        HudEditor.flashCenter(point.column() == 1, point.row() == 1);
    }

    void center(boolean horizontal, boolean vertical) {
        if (style.locked.get() || (!horizontal && !vertical)) return;
        var window = MinecraftClient.getInstance().getWindow();
        HudAnchor point = style.point();
        HudAnchor next = (point == null ? HudAnchor.CENTER : point).centered(horizontal, vertical);
        int oldBaseY=style.baseY(window.getScaledHeight(),h);
        style.anchor.set(next.label());
        // Preserve the saved value of an untouched axis. Fight Tracker's automatic
        // bottom-center reserve can change even on an otherwise horizontal operation.
        int nextBaseY=style.baseY(window.getScaledHeight(),h);
        offset(horizontal ? 0 : point == null ? x - next.baseX(window.getScaledWidth(), w) : dx,
                vertical ? 0 : point == null ? y - nextBaseY : dy + oldBaseY - nextBaseY);
        HudEditor.flashCenter(horizontal, vertical);
    }

    void resize(Runnable change) {
        // Media layout and scale are visual preferences. With an explicit pivot
        // they do not alter the lock, the anchor or either saved offset.
        if (style.locked.get() && (!(owner instanceof MediaPlayer) || style.point() == null)) return;
        if (style.point() == null) {
            // Use the visible center as a pivot for previously unanchored widgets.
            var window = MinecraftClient.getInstance().getWindow();
            style.anchor.set(HudAnchor.CENTER.label());
            offset(x - HudAnchor.CENTER.baseX(window.getScaledWidth(), w),
                    y - HudAnchor.CENTER.baseY(window.getScaledHeight(), h));
        }
        // Dimensions can change only on the next draw (e.g. HudStats). The origin
        // is always recomputed then, so no previous-frame correction is necessary.
        change.run();
    }

    void move(int left, int top) {
        if (style.locked.get()) return;
        var window = MinecraftClient.getInstance().getWindow();
        int sw = window.getScaledWidth(), sh = window.getScaledHeight();
        // Preserve the saved value of an untouched axis if it is only temporarily
        // clamped by a smaller window. A horizontal nudge must not move Y later.
        offset(left == x ? dx : HudAnchor.constrain(left, sw, w) - style.baseX(sw, w),
                top == y ? dy : HudAnchor.constrain(top, sh, h) - style.baseY(sh, h));
    }

    void offset(int xOffset, int yOffset) {
        if (style.locked.get()) return;
        if (owner instanceof HudWidget widget) widget.setOffset(xOffset, yOffset);
        else if (owner instanceof TargetHUD target) target.setOffset(xOffset, yOffset);
        else if (owner instanceof HudStats stats) stats.setOffset(xOffset, yOffset);
    }
}
