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

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Vector-quality UI text. Strings are rasterized by Java2D at physical pixel
 * size and uploaded as tinted textures, so Minecraft's 9px glyph atlas (and
 * its nearest-neighbour scaling) is not involved at all.
 */
public enum UiFont {
    SMALL("medium", 10.0f),
    SMALL_BOLD("semibold", 10.0f),
    BODY("medium", 10.0f),
    TAB("medium", 11.0f),
    TAB_BOLD("semibold", 11.0f),
    NAV("semibold", 11.5f),
    NAME("medium", 11.5f),
    NAME_BOLD("semibold", 11.5f),
    TITLE("medium", 14.0f),
    TITLE_BOLD("semibold", 14.0f),
    CLOSE("medium", 16.0f),
    HUD("medium", 8.5f),
    HUD_BOLD("semibold", 8.5f),
    /** Overhead player labels: 9px at scale 1, with room for a 150% HUD setting. */
    OVERHEAD("semibold", 13.5f),
    /** Media player track title (mockup "titleSize"). */
    HUD_TITLE("semibold", 9.5f),
    /** HUD icon glyphs at the mockup "iconSize"; one em advance per glyph. */
    ICONS("icons", 13.0f),
    FA("fa", 8.5f),
    CROSS_TITLE("semibold", 23f),
    CROSS_LOGO("icons", 27f),
    CROSS_ICON("icons", 18f),
    CENTER_12("medium", 12f),
    CENTER_13("medium", 13f),
    CENTER_13_BOLD("semibold", 13f),
    CENTER_16("semibold", 16f),
    CENTER_18("semibold", 18f),
    CENTER_20("semibold", 20f),
    CENTER_28("semibold", 28f),
    CENTER_34("semibold", 34f);

    private static final int CACHE_LIMIT = 192;
    private static final long DESTROY_DELAY_NS = 200_000_000L;
    private static final Map<String, Glyph> CACHE = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Glyph> eldest) {
            if (size() > CACHE_LIMIT) {
                PENDING.add(new Pending(eldest.getValue().id, System.nanoTime()));
                return true;
            }
            return false;
        }
    };
    private static final ArrayDeque<Pending> PENDING = new ArrayDeque<>();
    private static final Font MEDIUM = load("inter_medium.ttf");
    private static final Font SEMIBOLD = load("inter_semibold.ttf");
    private static final Font ICON_FONT = load("material_icons_outlined.otf");
    private static final Font FA_FONT = load("fa_solid.ttf");

    private Font cachedFont;
    private FontMetrics cachedMetrics;
    private int cachedMetricsGui = -1;
    private float cachedMetricsScale = -1f;
    private float cachedCapTop = -1f;
    private static float uiScale = 1f;
    private static int nextId;

    private final String weight;
    private final float logicalSize;

    UiFont(String weight, float logicalSize) {
        this.weight = weight;
        this.logicalSize = logicalSize;
    }

    /** Compacts the type when the 980x600 panel has to shrink. */
    public static void setScale(float value) {
        uiScale = Math.max(0.05f, Math.min(1f, value));
    }

    public static float scale() {
        return uiScale;
    }

    /** Height of a capital letter in logical GUI pixels. */
    public float capHeight() {
        metrics();
        return cachedCapTop / guiScale();
    }

    /** Distance from baseline to the top of the font box. */
    public float ascent() {
        return metrics().getAscent() / (float) guiScale();
    }

    /** Distance from baseline to the bottom of the font box. */
    public float descent() {
        return metrics().getDescent() / (float) guiScale();
    }

    /** Full line box including leading. */
    public float lineHeight() {
        FontMetrics fm = metrics();
        return (fm.getAscent() + fm.getDescent() + fm.getLeading()) / (float) guiScale();
    }

    /**
     * Baseline that centers the capital box vertically in a box of {@code height}.
     * Use it for every single-line label inside a row or button.
     */
    public int baselineInBox(int top, int height) {
        return top + Math.round((height + capHeight()) / 2f);
    }

    public int width(net.minecraft.client.font.TextRenderer renderer, String value) {
        return Math.round(metrics().stringWidth(value) / (float) guiScale());
    }

    public int trackedWidth(net.minecraft.client.font.TextRenderer renderer, String value, int tracking) {
        int codePoints = value.codePointCount(0, value.length());
        return width(renderer, value) + Math.max(0, codePoints - 1) * tracking;
    }

    public String trim(net.minecraft.client.font.TextRenderer renderer, String value, int maxWidth) {
        if (width(renderer, value) <= maxWidth) {
            return value;
        }
        String ellipsis = "…";
        int budget = maxWidth - width(renderer, ellipsis);
        if (budget <= 0) {
            return "";
        }
        String result = value;
        while (!result.isEmpty() && width(renderer, result) > budget) {
            result = result.substring(0, result.length() - 1);
        }
        return result + ellipsis;
    }

    public String tail(net.minecraft.client.font.TextRenderer renderer, String value, int maxWidth) {
        int start = 0;
        while (start < value.length() - 1 && width(renderer, value.substring(start)) > maxWidth) {
            start += Character.charCount(value.codePointAt(start));
        }
        return value.substring(start);
    }

    public void draw(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                     String value, int x, int y, int color) {
        draw(context, value, x, y, color, 0);
    }

    public void drawShadow(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                           String value, int x, int y, int color) {
        draw(context, value, x + 1, y + 1, 0x66000000, 0);
        draw(context, value, x, y, color, 0);
    }

    public void drawRight(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                          String value, int right, int y, int color) {
        draw(context, value, right - width(renderer, value), y, color, 0);
    }

    public void drawCentered(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                             String value, int centerX, int y, int color) {
        draw(context, value, centerX - width(renderer, value) / 2, y, color, 0);
    }

    public void drawTracked(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                            String value, int x, int y, int color, int tracking) {
        draw(context, value, x, y, color, tracking);
    }

    public void drawBaseline(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                             String value, int x, float baselineY, int color) {
        drawAtBaseline(context, value, x, baselineY, color, 0);
    }

    public void drawRightBaseline(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                                  String value, int right, float baselineY, int color) {
        drawAtBaseline(context, value, right - width(renderer, value), baselineY, color, 0);
    }

    public void drawCenteredBaseline(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                                     String value, int centerX, float baselineY, int color) {
        drawAtBaseline(context, value, centerX - width(renderer, value) / 2, baselineY, color, 0);
    }

    /** Centers the capital box on (centerX, centerY). For logo letters and avatar initials. */
    public void drawCenteredY(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                              String value, int centerX, int centerY, int color) {
        drawCenteredBaseline(context, renderer, value, centerX, centerY + ("icons".equals(weight) ? ascent() - descent() : capHeight()) / 2f, color);
    }

    public void drawBaselineTracked(DrawContext context, net.minecraft.client.font.TextRenderer renderer,
                                    String value, int x, float baselineY,
                                    int color, int tracking) {
        drawAtBaseline(context, value, x, baselineY, color, tracking);
    }

    private void drawAtBaseline(DrawContext context, String value, int x,
                                float baselineY, int color, int tracking) {
        if (value == null || value.isEmpty()) {
            return;
        }
        purge();
        Glyph glyph = glyph(value, tracking);
        int denom = glyph.pixelsPerUnit;
        int destX = x - Math.round(glyph.padding / (float) denom);
        int destY = Math.round(baselineY) - Math.round(glyph.baseline / (float) denom);
        int destW = Math.max(1, Math.round(glyph.width / (float) denom));
        int destH = Math.max(1, Math.round(glyph.height / (float) denom));
        context.drawTexture(RenderPipelines.GUI_TEXTURED, glyph.id, destX, destY, 0.0f, 0.0f,
                destW, destH, glyph.width, glyph.height, glyph.width, glyph.height, color);
    }

    private void draw(DrawContext context, String value, int x, int y, int color, int tracking) {
        if (value == null || value.isEmpty()) {
            return;
        }
        purge();
        Glyph glyph = glyph(value, tracking);
        int denom = glyph.pixelsPerUnit;
        int destX = x - Math.round(glyph.padding / (float) denom);
        int destY = y - Math.round(glyph.inkTop / (float) denom);
        int destW = Math.max(1, Math.round(glyph.width / (float) denom));
        int destH = Math.max(1, Math.round(glyph.height / (float) denom));
        context.drawTexture(RenderPipelines.GUI_TEXTURED, glyph.id, destX, destY, 0.0f, 0.0f,
                destW, destH, glyph.width, glyph.height, glyph.width, glyph.height, color);
    }

    private Glyph glyph(String value, int tracking) {
        int gui = guiScale();
        String key = name() + '\u0000' + tracking + '\u0000' + gui + '\u0000'
                + Math.round(uiScale * 1000f) + '\u0000' + value;
        Glyph cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Glyph built = rasterize(value, tracking, gui);
        CACHE.put(key, built);
        return built;
    }

    private Glyph rasterize(String value, int tracking, int scale) {
        int pixelsPerUnit = scale;
        float pixelSize = logicalSize * uiScale * pixelsPerUnit;
        Font font = base().deriveFont(Font.PLAIN, pixelSize);

        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D probeGraphics = probe.createGraphics();
        probeGraphics.setFont(font);
        probeGraphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        FontMetrics metrics = probeGraphics.getFontMetrics();
        double capTop = -font.createGlyphVector(probeGraphics.getFontRenderContext(), "H")
                .getVisualBounds().getY();
        probeGraphics.dispose();

        int trackPixels = Math.round(tracking * pixelsPerUnit);
        int codePoints = value.codePointCount(0, value.length());
        int advance = metrics.stringWidth(value) + Math.max(0, codePoints - 1) * trackPixels;
        int padding = Math.max(1, Math.round(pixelSize * 0.06f));
        int inkTop = padding + Math.round(metrics.getAscent() - (float) capTop);
        int width = Math.max(1, advance + padding * 2);
        int height = Math.max(1, metrics.getAscent() + metrics.getDescent() + padding * 2);

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        graphics.setFont(font);
        graphics.setColor(Color.WHITE);
        int baseline = padding + metrics.getAscent();
        if (trackPixels == 0) {
            graphics.drawString(value, padding, baseline);
        } else {
            int cursor = padding;
            for (int index = 0; index < value.length(); ) {
                int codePoint = value.codePointAt(index);
                String glyph = new String(Character.toChars(codePoint));
                graphics.drawString(glyph, cursor, baseline);
                cursor += metrics.stringWidth(glyph) + trackPixels;
                index += Character.charCount(codePoint);
            }
        }
        graphics.dispose();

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

        Identifier id = Identifier.of("cheatclient", "ui_text/" + (nextId++));
        NativeImageBackedTexture texture = new NativeImageBackedTexture(
                () -> "cheatclient ui text", nativeImage);
        ((AbstractTextureAccessor) texture).cheatclient$setSampler(
                RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR));
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
        return new Glyph(id, width, height, padding, inkTop, baseline, pixelsPerUnit);
    }

    private Font base() {
        if ("icons".equals(weight)) {
            return ICON_FONT;
        }
        if ("fa".equals(weight)) {
            return FA_FONT;
        }
        return "semibold".equals(weight) ? SEMIBOLD : MEDIUM;
    }

    private FontMetrics metrics() {
        int gui = guiScale();
        if (cachedMetrics == null || gui != cachedMetricsGui || uiScale != cachedMetricsScale) {
            cachedMetricsGui = gui;
            cachedMetricsScale = uiScale;
            cachedFont = base().deriveFont(Font.PLAIN, logicalSize * uiScale * gui);
            BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = probe.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
            graphics.setFont(cachedFont);
            cachedMetrics = graphics.getFontMetrics();
            cachedCapTop = (float) -cachedFont.createGlyphVector(
                    graphics.getFontRenderContext(), "H").getVisualBounds().getY();
            graphics.dispose();
        }
        return cachedMetrics;
    }

    private static int guiScale() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) {
            return 1;
        }
        return Math.max(1, Math.min(4, client.getWindow().getScaleFactor()));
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

    private static Font load(String file) {
        try (InputStream input = UiFont.class.getResourceAsStream("/assets/cheatclient/font/" + file)) {
            if (input != null) {
                return Font.createFont(Font.TRUETYPE_FONT, input);
            }
        } catch (Exception ignored) {
            // Fall through to a system font.
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    }

    private record Glyph(Identifier id, int width, int height, int padding,
                         int inkTop, int baseline, int pixelsPerUnit) {
    }

    private record Pending(Identifier id, long at) {
    }
}
