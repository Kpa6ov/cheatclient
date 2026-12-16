package com.he.cheatclient.gui.crosshair;

import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2fStack;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.LinkedHashMap;
import java.util.Map;

/** One render path for the real HUD, editor preview and thumbnails. All coordinates in logical GUI px. */
public final class CrosshairRenderer {
    private static final int MAX_MASKS = 64;
    private static final int MAX_PIXELS = 3 * 1024 * 1024;
    private static final Map<Key, Texture> MASKS = new LinkedHashMap<>(64, .75f, true);
    private static int pixels;
    private static long nextId;

    private CrosshairRenderer() {}

    public static void draw(DrawContext ctx, double cx, double cy, double zoom, CrosshairSettings settings,
                            CrosshairFrame frame, CrosshairImage image) {
        if (!(zoom > 0) || !Double.isFinite(zoom)) return;
        CrosshairSettings s = body(settings, image);
        int color = CrosshairEffects.color(settings, frame);
        int density = Math.clamp((int) Math.round(zoom * MinecraftClient.getInstance().getWindow().getScaleFactor()), 2, 8);
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        try {
            m.translate((float) cx, (float) cy);
            m.scale((float) zoom);
            double alpha = s.number("alpha") / 100;
            if (alpha > 0) {
                if (s.flag("shadow")) {
                    // Compact separable 1:2:1 shadow approximation, also for alpha-shaped PNGs.
                    // Offset in screen space, independent of user rotation. No per-frame blur textures.
                    for (int i = -1; i <= 1; i++) {
                        for (int j = -1; j <= 1; j++) {
                            double weight = (2 - Math.abs(i)) * (2 - Math.abs(j)) / 16.0;
                            m.pushMatrix();
                            m.translate(1.5f * i, 1 + 1.5f * j);
                            shape(ctx, s, frame, image, density, 0, alpha * (1 - Math.pow(1 - 187 / 255.0, weight)), true);
                            m.popMatrix();
                        }
                    }
                }
                shape(ctx, s, frame, image, density, color, alpha, false);
            }
            // In the mockup the overlays do not inherit shape rotation, PNG offset or body opacity.
            if (settings.flag("charge")) {
                charge(ctx, density, CrosshairEffects.radius(settings), CrosshairEffects.clamp(frame.charge()), color);
            }
            double flash = CrosshairEffects.fade(settings, frame);
            if (flash > 0) texture(CrosshairMask.hit(), density).draw(ctx, alpha(color, flash));
        } finally {
            m.popMatrix();
        }
    }

    static CrosshairSettings body(CrosshairSettings settings, CrosshairImage image) {
        return settings.integer("shape") == 8 && image == null ? CrosshairSettings.defaults() : settings;
    }

    private static void shape(DrawContext ctx, CrosshairSettings s, CrosshairFrame frame, CrosshairImage image,
                              int density, int color, double alpha, boolean shadow) {
        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        try {
            m.rotate((float) Math.toRadians(s.number("angle")));
            if (s.integer("shape") == 8) {
                double scale = s.number("scale") / 100;
                double w = image.width() * scale;
                double h = s.flag("keep") ? image.height() * scale : w;
                m.translate((float) (s.number("x") - w / 2), (float) (s.number("y") - h / 2));
                m.scale((float) (w / image.width()), (float) (h / image.height()));
                ctx.drawTexture(RenderPipelines.GUI_TEXTURED, image.texture(), 0, 0, 0, 0,
                        image.width(), image.height(), image.width(), image.height(),
                        alpha(shadow || s.flag("tint") ? color : 0xffffffff, alpha));
            } else {
                if (s.flag("outline")) {
                    layer(ctx, s, frame, density, s.number("ow"), alpha(shadow ? 0 : s.color("oc"), alpha));
                }
                if (!shadow || !s.flag("outline")) layer(ctx, s, frame, density, 0, alpha(color, alpha));
            }
        } finally {
            m.popMatrix();
        }
    }

    private static void layer(DrawContext ctx, CrosshairSettings s, CrosshairFrame frame,
                              int density, double border, int color) {
        CrosshairMask mask = CrosshairMask.of(s, border);
        Texture t = texture(mask, density);
        if (mask.shape() != CrosshairMask.ARM && mask.shape() != CrosshairMask.CORNER) {
            t.draw(ctx, color);
            return;
        }
        float gap = (float) CrosshairEffects.gap(s, frame);
        Matrix3x2fStack m = ctx.getMatrices();
        for (int q = 0; q < (s.integer("shape") == 5 ? 3 : 4); q++) {
            m.pushMatrix();
            m.rotate((float) (q * Math.PI / 2));
            m.translate(gap, mask.shape() == CrosshairMask.CORNER ? gap : 0);
            t.draw(ctx, color);
            m.popMatrix();
        }
        if (s.flag("dot")) texture(CrosshairMask.dot(s.number("ds"), border), density).draw(ctx, color);
    }

    /** Crop a single ring mask in four local quadrants. No new texture for a changing cooldown. */
    private static void charge(DrawContext ctx, int density, double radius, double progress, int color) {
        if (progress <= 0) return;
        Texture ring = texture(CrosshairMask.ring(radius), density);
        if (progress >= 1) {
            ring.draw(ctx, color);
            return;
        }
        Matrix3x2fStack m = ctx.getMatrices();
        int half = ring.side / 2;
        double r = radius * ring.density;
        m.pushMatrix();
        m.scale(1f / ring.density);
        for (int q = 0; q < 4 * progress; q++) {
            double fraction = Math.min(1, progress * 4 - q);
            double angle = fraction * Math.PI / 2;
            int w = fraction <= .5 ? (int) Math.round(r * Math.sin(angle)) : half;
            int h = fraction > .5 ? (int) Math.round(half - r * Math.cos(angle)) : half;
            if (w > 0 && h > 0) {
                ctx.drawTexture(RenderPipelines.GUI_TEXTURED, ring.id, 0, -half, half, 0,
                        w, h, ring.side, ring.side, color);
            }
            m.rotate((float) (Math.PI / 2));
        }
        m.popMatrix();
    }

    private static int alpha(int color, double opacity) {
        return color & 0x00ffffff | (int) Math.round(opacity * 255) << 24;
    }

    private record Key(CrosshairMask mask, int density) {}
    private record Texture(Identifier id, int side, int density) {
        void draw(DrawContext ctx, int color) {
            Matrix3x2fStack m = ctx.getMatrices();
            m.pushMatrix();
            m.scale(1f / density);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, -side / 2, -side / 2, 0, 0,
                    side, side, side, side, color);
            m.popMatrix();
        }
    }

    private static Texture texture(CrosshairMask mask, int density) {
        density = Math.min(density, 256 / mask.extent()); // At most 512×512 for any one static mask.
        Key key = new Key(mask, density);
        Texture cached = MASKS.get(key);
        if (cached != null) return cached;
        BufferedImage raster = mask.raster(density);
        int side = raster.getWidth();
        int[] data = ((DataBufferInt) raster.getRaster().getDataBuffer()).getData();
        NativeImage nativeImage = new NativeImage(NativeImage.Format.RGBA, side, side, false);
        Identifier id = Identifier.of("cheatclient", "crosshair/mask_" + nextId++);
        NativeImageBackedTexture backed = null;
        try {
            for (int y = 0; y < side; y++) {
                for (int x = 0; x < side; x++) {
                    // Transparent texels also carry white RGB so linear sampling never creates dark fringes.
                    nativeImage.setColorArgb(x, y, data[y * side + x] | 0xffffff);
                }
            }
            backed = new NativeImageBackedTexture(() -> "cheatclient crosshair", nativeImage);
            ((AbstractTextureAccessor) backed).cheatclient$setSampler(
                    RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR));
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, backed);
        } catch (RuntimeException | Error failure) {
            if (backed != null) backed.close();
            else nativeImage.close();
            throw failure;
        }
        Texture built = new Texture(id, side, density);
        MASKS.put(key, built);
        pixels += side * side;
        return built;
    }

    // Only retire textures after the previous frame's queued DrawContext operations were consumed.
    public static void trim() {
        var iterator = MASKS.values().iterator();
        while ((MASKS.size() > MAX_MASKS || pixels > MAX_PIXELS) && iterator.hasNext()) {
            Texture old = iterator.next();
            iterator.remove();
            pixels -= old.side * old.side;
            MinecraftClient.getInstance().getTextureManager().destroyTexture(old.id);
        }
    }

    /** Called on resource reload and shutdown, separately from borrowed PNG textures. */
    public static void clear() {
        for (Texture texture : MASKS.values()) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(texture.id);
        }
        MASKS.clear();
        pixels = 0;
    }
}
