package com.he.cheatclient.gui;

import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Anti-aliased UI shapes. Java2D rasterizes each shape at physical pixel size;
 * the texture is then drawn 1:1, so corners, pills and dots stay smooth on every
 * GUI scale instead of turning into logical-pixel stairs.
 */
final class UiShape {
    private static final int CACHE_LIMIT = 192;
    private static final long DESTROY_DELAY_NS = 200_000_000L;
    private static final Map<String, Texture> CACHE = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Texture> eldest) {
            if (size() > CACHE_LIMIT) {
                PENDING.add(new Pending(eldest.getValue().id, System.nanoTime()));
                return true;
            }
            return false;
        }
    };
    private static final ArrayDeque<Pending> PENDING = new ArrayDeque<>();
    private static int nextId;

    private UiShape() {
    }

    static void rounded(DrawContext context, int x, int y, int width, int height, int radius, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int scale = guiScale();
        int r = Math.max(0, Math.min(radius, Math.min(width / 2, height / 2)));
        Texture texture = texture("r:" + scale + ':' + width + ':' + height + ':' + r,
                () -> roundedImage(width * scale, height * scale, r * scale));
        draw(context, texture, x, y, width, height, color);
    }

    static void border(DrawContext context, int x, int y, int width, int height, int radius, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int scale = guiScale();
        int r = Math.max(0, Math.min(radius, Math.min(width / 2, height / 2)));
        Texture texture = texture("b:" + scale + ':' + width + ':' + height + ':' + r,
                () -> borderImage(width * scale, height * scale, r * scale, scale));
        draw(context, texture, x, y, width, height, color);
    }

    static void hairline(DrawContext context, int x, int y, int width, int height, int radius,
                         int strokePixels, int color) {
        if (width <= 0 || height <= 0) return;
        int scale=guiScale();
        int r=Math.clamp(radius,0,Math.min(width,height)/2);
        int stroke=Math.clamp(strokePixels,1,scale);
        Texture texture=texture("h:"+scale+':'+width+':'+height+':'+r+':'+stroke,
                () -> borderImage(width*scale,height*scale,r*scale,stroke));
        draw(context,texture,x,y,width,height,color);
    }

    static void circle(DrawContext context, float centerX, float centerY, float radius, int color) {
        if (radius <= 0.0f) {
            return;
        }
        int diameter = Math.max(1, Math.round(radius * 2.0f));
        int scale = guiScale();
        Texture texture = texture("c:" + scale + ':' + diameter, () -> circleImage(diameter * scale));
        int x = Math.round(centerX - diameter / 2.0f);
        int y = Math.round(centerY - diameter / 2.0f);
        draw(context, texture, x, y, diameter, diameter, color);
    }

    static void gradient(DrawContext context, int x, int y, int width, int height, int radius,
                         int color, int startAlpha, int endAlpha, boolean horizontal) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int scale = guiScale();
        int r = Math.max(0, Math.min(radius, Math.min(width / 2, height / 2)));
        int from = Math.max(0, Math.min(255, startAlpha));
        int to = Math.max(0, Math.min(255, endAlpha));
        Texture texture = texture("g:" + scale + ':' + width + ':' + height + ':' + r + ':' + from + ':' + to + ':' + horizontal,
                () -> gradientImage(width * scale, height * scale, r * scale, from, to, horizontal));
        draw(context, texture, x, y, width, height, color);
    }

    static void check(DrawContext context, int x, int y, int size, int color) {
        if (size <= 0) {
            return;
        }
        int scale = guiScale();
        Texture texture = texture("k:" + scale + ':' + size, () -> checkImage(size * scale));
        draw(context, texture, x, y, size, size, color);
    }

    /** Slider knob and its halo in one raster, so the two circles cannot drift apart. */
    static void knob(DrawContext context, int centerX, int centerY, int size, int color) {
        int scale = guiScale();
        int diameter = Math.max(2, size);
        Texture texture = texture("n:" + scale + ':' + diameter, () -> knobImage(diameter * scale, scale));
        int x = Math.round(centerX - diameter / 2.0f);
        int y = Math.round(centerY - diameter / 2.0f);
        draw(context, texture, x, y, diameter, diameter, color);
    }

    private static void draw(DrawContext context, Texture texture, int x, int y, int width, int height, int color) {
        context.drawTexture(RenderPipelines.GUI_TEXTURED, texture.id, x, y, 0.0f, 0.0f,
                width, height, texture.width, texture.height, texture.width, texture.height, color);
    }

    private static Texture texture(String key, Supplier<BufferedImage> factory) {
        purge();
        Texture cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        BufferedImage image = factory.get();
        int width = image.getWidth();
        int height = image.getHeight();
        NativeImage nativeImage = new NativeImage(NativeImage.Format.RGBA, width, height, true);
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        for (int py = 0; py < height; py++) {
            int row = py * width;
            for (int px = 0; px < width; px++) {
                int alpha = (pixels[row + px] >>> 24) & 0xFF;
                if (alpha != 0) {
                    nativeImage.setColorArgb(px, py, (alpha << 24) | 0xFFFFFF);
                }
            }
        }
        Identifier id = Identifier.of("cheatclient", "ui_shape/" + (nextId++));
        NativeImageBackedTexture backed = new NativeImageBackedTexture(
                () -> "cheatclient ui shape", nativeImage);
        ((AbstractTextureAccessor) backed).cheatclient$setSampler(
                RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR));
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, backed);
        Texture built = new Texture(id, width, height);
        CACHE.put(key, built);
        return built;
    }

    private static BufferedImage blank(int width, int height) {
        return new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return graphics;
    }

    private static BufferedImage roundedImage(int width, int height, float radius) {
        BufferedImage image = blank(width, height);
        Graphics2D graphics = graphics(image);
        graphics.setColor(Color.WHITE);
        graphics.fill(new RoundRectangle2D.Float(0.0f, 0.0f, width, height, radius * 2.0f, radius * 2.0f));
        graphics.dispose();
        return image;
    }

    private static BufferedImage borderImage(int width, int height, float radius, int scale) {
        BufferedImage image = blank(width, height);
        Graphics2D graphics = graphics(image);
        float stroke = Math.max(1.0f, scale);
        float inset = stroke / 2.0f;
        graphics.setColor(Color.WHITE);
        graphics.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        graphics.draw(new RoundRectangle2D.Float(inset, inset, width - stroke, height - stroke,
                radius * 2.0f, radius * 2.0f));
        graphics.dispose();
        return image;
    }

    private static BufferedImage circleImage(int diameter) {
        BufferedImage image = blank(diameter, diameter);
        Graphics2D graphics = graphics(image);
        graphics.setColor(Color.WHITE);
        graphics.fill(new Ellipse2D.Float(0.0f, 0.0f, diameter, diameter));
        graphics.dispose();
        return image;
    }

    private static BufferedImage gradientImage(int width, int height, float radius,
                                               int startAlpha, int endAlpha, boolean horizontal) {
        BufferedImage image = blank(width, height);
        Graphics2D graphics = graphics(image);
        Color from = new Color(255, 255, 255, startAlpha);
        Color to = new Color(255, 255, 255, endAlpha);
        graphics.setPaint(horizontal
                ? new GradientPaint(0.0f, 0.0f, from, width, 0.0f, to)
                : new GradientPaint(0.0f, 0.0f, from, 0.0f, height, to));
        graphics.fill(new RoundRectangle2D.Float(0.0f, 0.0f, width, height, radius * 2.0f, radius * 2.0f));
        graphics.dispose();
        return image;
    }

    private static BufferedImage checkImage(int size) {
        BufferedImage image = blank(size, size);
        Graphics2D graphics = graphics(image);
        float stroke = Math.max(1.6f, size * 0.16f);
        Path2D.Float path = new Path2D.Float();
        path.moveTo(size * 0.22f, size * 0.53f);
        path.lineTo(size * 0.42f, size * 0.73f);
        path.lineTo(size * 0.79f, size * 0.29f);
        graphics.setColor(Color.WHITE);
        graphics.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        graphics.draw(path);
        graphics.dispose();
        return image;
    }

    private static BufferedImage knobImage(int size, int scale) {
        BufferedImage image = blank(size, size);
        Graphics2D graphics = graphics(image);
        float knob = size * (9.0f / 14.0f);
        float inset = (size - knob) / 2.0f;
        graphics.setColor(new Color(255, 255, 255, 30));
        graphics.fill(new Ellipse2D.Float(0.0f, 0.0f, size, size));
        graphics.setColor(Color.WHITE);
        graphics.fill(new Ellipse2D.Float(inset, inset, knob, knob));
        graphics.dispose();
        return image;
    }

    private static void purge() {
        long now = System.nanoTime();
        while (!PENDING.isEmpty() && now - PENDING.peekFirst().at > DESTROY_DELAY_NS) {
            Identifier id = PENDING.removeFirst().id;
            try {
                MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
            } catch (RuntimeException ignored) {
                // The texture may already be gone during shutdown.
            }
        }
    }

    private static int guiScale() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) {
            return 1;
        }
        return Math.max(1, client.getWindow().getScaleFactor());
    }

    private record Texture(Identifier id, int width, int height) {
    }

    private record Pending(Identifier id, long at) {
    }
}
