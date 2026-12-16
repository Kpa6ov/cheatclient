package com.he.cheatclient.gui;

import com.he.cheatclient.gui.CrosshairEditorLayout.Box;
import com.he.cheatclient.gui.crosshair.CrosshairFrame;
import com.he.cheatclient.gui.crosshair.CrosshairImage;
import com.he.cheatclient.gui.crosshair.CrosshairRenderer;
import com.he.cheatclient.gui.crosshair.CrosshairSettings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.util.Map;

/** Synthetic inputs only. No module toggles, player, target resolver or attack hooks are involved here. */
final class CrosshairPreview {
    // Pre-baked from the approved HTML's landscape(canvas,n), seed 41. Resource lifetime is vanilla's.
    private static final CrosshairImage[] WORLDS = {
            world("sunset"), world("grass"), world("stone"), world("snow"), world("night")
    };
    private static final CrosshairSettings[] FORMS = new CrosshairSettings[8];
    static {
        for (int i = 0; i < FORMS.length; i++) {
            FORMS[i] = CrosshairSettings.defaults().withAll(Map.of(
                    "shape", i, "mode", 1, "outline", false, "dot", i == 1, "size", i == 2 ? 6 : i == 0 ? 12 : 9));
        }
    }

    private CrosshairPreview() {}

    private static CrosshairImage world(String name) {
        return new CrosshairImage(Identifier.of("cheatclient", "textures/gui/crosshair_preview_" + name + ".png"), 320, 210);
    }

    static void thumbnail(DrawContext c, Box button, int i, GuiMetrics g, int color) {
        CrosshairRenderer.draw(c, button.x() + button.w() * .5, button.y() + button.h() * .5 - g.dp(11),
                g.u, FORMS[i], new CrosshairFrame(color, false, false, 0, 1, -1, 0), null);
    }

    static void aim(DrawContext c, Box view, int zoom, CrosshairSettings s, CrosshairImage png, int sim, long pulse) {
        long now = System.nanoTime();
        double time = now / 1e6;
        double age = pulse == 0 ? -1 : (now - pulse) / 1e6;
        double speed = s.number("speed");
        double motion = .5 + .5 * Math.sin(time * .004 * speed);
        double charge = age < 0 ? 1 : Math.min(1, age * speed / 750);
        CrosshairFrame frame = new CrosshairFrame(Theme.ACCENT, sim == 1, sim == 2, motion, charge, age, time);
        c.enableScissor(view.x(), view.y(), view.right(), view.bottom());
        try {
            // 1× is one game GUI unit, not one (possibly scaled) design pixel.
            double x = view.x() + view.w() * .5, y = view.y() + view.h() * .5;
            if (zoom == 1) {
                var window = MinecraftClient.getInstance().getWindow();
                int scale = window.getScaleFactor();
                x = CrosshairEditorLayout.previewCenter(x, zoom, window.getFramebufferWidth(), scale);
                y = CrosshairEditorLayout.previewCenter(y, zoom, window.getFramebufferHeight(), scale);
            }
            CrosshairRenderer.draw(c, x, y, zoom, s, frame, png);
        } finally { c.disableScissor(); }
    }

    static void backdrop(DrawContext c, Box view, int index, CrosshairImage custom) {
        CrosshairImage image = index == 5 ? custom : WORLDS[index];
        if (image == null) return;
        // Center-crop in source space instead of allocating a huge destination for panoramic files.
        double ratio = Math.min(image.width() / (double) view.w(), image.height() / (double) view.h());
        int w = Math.max(1, (int) Math.round(view.w() * ratio));
        int h = Math.max(1, (int) Math.round(view.h() * ratio));
        c.drawTexture(RenderPipelines.GUI_TEXTURED, image.texture(), view.x(), view.y(),
                (image.width() - w) / 2f, (image.height() - h) / 2f, view.w(), view.h(),
                w, h, image.width(), image.height());
    }

    static void corners(DrawContext c, Box b, int radius, int surface) {
        for (int i = 0; i < radius; i++) {
            double dy = radius - i - .5;
            int inset = (int) Math.round(radius - Math.sqrt(radius * radius - dy * dy));
            if (inset <= 0) break;
            int top = b.y() + i, bottom = b.bottom() - i;
            c.fill(b.x(), top, b.x() + inset, top + 1, surface);
            c.fill(b.right() - inset, top, b.right(), top + 1, surface);
            c.fill(b.x(), bottom - 1, b.x() + inset, bottom, surface);
            c.fill(b.right() - inset, bottom - 1, b.right(), bottom, surface);
        }
    }
}
