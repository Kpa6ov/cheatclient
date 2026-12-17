// Java 21 | Minecraft 1.21.11 | Fabric
package com.he.cheatclient.gui;

import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.MediaPlayer;
import com.he.cheatclient.setting.*;
import net.minecraft.client.gui.DrawContext;

/** Kept in each module's settings so HUD profiles and normal config share one format. */
public final class HudAppearance {
    private final Module owner;
    final ModeSetting anchor;
    public final BoolSetting locked;
    public final NumberSetting opacity, radius, border, zoom;
    public final ColorSetting tint;

    public HudAppearance(Module owner) {
        this.owner = owner;
        Settings s = owner.settings;
        boolean media = owner instanceof MediaPlayer;
        boolean stats = owner instanceof com.he.cheatclient.module.render.StatisticsHud
                || owner instanceof com.he.cheatclient.module.render.FightTracker;
        anchor = s.add(new ModeSetting(HudAnchor.SETTING,
                media ? HudAnchor.CENTER.label() : HudAnchor.LEGACY,
                HudAnchor.modes()));
        anchor.visibleWhen(() -> false);
        zoom = owner instanceof com.he.cheatclient.module.render.HudWidget ? null :
                s.add(new NumberSetting("Panel Zoom", 100, 50, 200, 5));
        if (zoom != null) zoom.visibleWhen(() -> false);
        locked = s.add(new BoolSetting("Position Lock", false));
        opacity = s.get("Opacity") instanceof NumberSetting n ? n :
                s.add(new NumberSetting("Panel Opacity", media ? 94 : stats ? 92 : 54, 0, 100, 1));
        radius = s.add(new NumberSetting("Panel Radius", media || stats ? 11 : 4, 0, media ? 16 : stats ? 11 : 8, 1));
        border = s.add(new NumberSetting("Panel Border", 1, 0, 3, 1));
        tint = s.add(new ColorSetting("Panel Color", 0));
        locked.visibleWhen(() -> false);
        tint.visibleWhen(() -> false);
        for (var n : new NumberSetting[]{radius, border}) n.visibleWhen(() -> false);
    }

    HudAnchor point() { return HudAnchor.fromLabel(anchor.get()); }

    // Non-media offsets in existing configs refer to class-specific origins. Preserve
    // them exactly (even for data-dependent widths) until an anchor is chosen.
    int baseX(int screen, int width) {
        HudAnchor point = point();
        if (point != null) return point.baseX(screen, width);
        return screen / 2 - (owner instanceof HudStats ? 60 : owner instanceof TargetHUD ? width / 2 : 0);
    }

    int baseY(int screen, int height) {
        HudAnchor point = point();
        if (point != null) {
            int reserve = point==HudAnchor.BOTTOM_CENTER
                    && owner instanceof com.he.cheatclient.module.render.FightTracker tracker
                    ? tracker.bottomReserve() : 0;
            return point.baseY(screen, height)-reserve;
        }
        return screen / 2 + (owner instanceof TargetHUD ? TargetHUD.CENTER_OFFSET_Y : 0);
    }

    public int screenX(int screen, int width, int dx) {
        return HudAnchor.constrain(baseX(screen, width) + dx, screen, width);
    }

    public int screenY(int screen, int height, int dy) {
        return HudAnchor.constrain(baseY(screen, height) + dy, screen, height);
    }

    public float scale() { return zoom == null ? 1f : zoom.get().floatValue()/100f; }

    public void pushScale(DrawContext c, int x, int y) {
        var matrices = c.getMatrices();
        matrices.pushMatrix();
        matrices.translate(x, y);
        matrices.scale(scale(), scale());
        matrices.translate(-x, -y);
    }

    public void draw(DrawContext c, int x, int y, int w, int h) {
        draw(c, x, y, w, h, 255);
    }

    public void draw(DrawContext c, int x, int y, int w, int h, int alpha) {
        int color = tint.get() == 0 ? Theme.BACKGROUND : tint.get();
        int r = radius.get().intValue();
        Theme.rounded(c, x, y, w, h, r, Theme.alpha(color, (int)Math.round(alpha * opacity.get() / 100)));
        for (int i = 0; i < border.get().intValue() && 2*i < Math.min(w,h); i++)
            Theme.border(c, x+i, y+i, w-2*i, h-2*i, Math.max(0, r-i), Theme.alpha(Theme.TEXT, alpha * 34 / 255));
    }
}
