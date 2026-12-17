package com.he.cheatclient.gui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;

/**
 * One palette for the whole client. A preset fixes the base colors; the accent
 * can be overridden by the user without breaking contrast.
 */
public final class Theme {
    public enum Preset {
        MINT("Graphite + Mint", 0x0E0F12, 0x15171C, 0x191C22, 0x23252C, 0xE8E8EC, 0x8A8C94, 0x6BD98A, 10),
        VIOLET("Midnight + Violet", 0x0B0D14, 0x141827, 0x181D2C, 0x232A3D, 0xECECF4, 0x8B90A6, 0xA78BFA, 10),
        OCEAN("Ocean", 0x08131B, 0x10212C, 0x152B38, 0x254556, 0xE2F6FC, 0x97B2C2, 0x58CAE8, 9),
        AMBER("Amber", 0x16120F, 0x201B17, 0x2C241B, 0x46382C, 0xFFF2DF, 0xB9AA98, 0xFFB559, 8),
        MONO("Mono Terminal", 0x0A0A0A, 0x121212, 0x151515, 0x262626, 0xF2F2F2, 0x8C8C8C, 0xFF4D4D, 2);

        public final String label;
        public final int background;
        public final int surface;
        public final int header;
        public final int border;
        public final int text;
        public final int dim;
        public final int accent;
        public final int radius;

        Preset(String label, int background, int surface, int header, int border,
               int text, int dim, int accent, int radius) {
            this.label = label;
            this.background = background;
            this.surface = surface;
            this.header = header;
            this.border = border;
            this.text = text;
            this.dim = dim;
            this.accent = accent;
            this.radius = radius;
        }
    }

    public static Preset preset = Preset.MINT;
    /** ARGB override; 0 means "use the preset accent". */
    public static int accentOverride = 0;
    /** Panel opacity, 0.70 - 1.0. */
    public static float opacity = 0.92f;
    /** Whole-interface zoom for the ClickGUI, 0.80 - 1.30. */
    public static float uiScale = 1.0f;
    public static boolean sounds = true;

    public static int BACKGROUND = 0xF00E0F12;
    public static int SURFACE = 0xF015171C;
    public static int SURFACE_ALT = 0xF01A1D23;
    public static int HEADER = 0xF0191C22;
    public static int BORDER = 0xFF23252C;
    public static int MODULE_HOVER = 0x16FFFFFF;
    public static int MODULE_ON = 0xFF6BD98A;
    public static int TEXT = 0xFFE8E8EC;
    public static int TEXT_DIM = 0xFF8A8C94;
    public static int ACCENT = 0xFF6BD98A;
    public static int SLIDER_BG = 0xFF2A2D34;
    public static int WARNING = 0xFFE0C05A;
    public static int DANGER = 0xFFE05A5A;
    public static int RADIUS = 6;

    static {
        apply();
    }

    private Theme() {
    }

    public static void setPreset(Preset value) {
        preset = value == null ? Preset.MINT : value;
        accentOverride = 0;
        apply();
    }

    public static void setAccent(int argb) {
        accentOverride = (argb & 0x00FFFFFF) | 0xFF000000;
        apply();
    }

    public static void resetAccent() {
        accentOverride = 0;
        apply();
    }

    public static void setOpacity(float value) {
        opacity = Math.max(0.70f, Math.min(1.0f, value));
        apply();
    }

    public static void setUiScale(float value) {
        uiScale = Math.max(0.80f, Math.min(1.30f, value));
    }

    public static void apply() {
        BACKGROUND = withAlpha(preset.background);
        SURFACE = withAlpha(preset.surface);
        HEADER = withAlpha(preset.header);
        SURFACE_ALT = withAlpha(mix(preset.surface, 0xFFFFFF, 0.05f));
        BORDER = 0xFF000000 | preset.border;
        TEXT = 0xFF000000 | preset.text;
        TEXT_DIM = 0xFF000000 | preset.dim;
        MODULE_HOVER = preset.radius <= 2 ? 0x1AFFFFFF : 0x16FFFFFF;
        SLIDER_BG = withAlpha(mix(preset.surface, 0xFFFFFF, 0.12f));
        ACCENT = 0xFF000000 | (accentOverride == 0 ? preset.accent : accentOverride);
        MODULE_ON = ACCENT;
        WARNING = preset.radius <= 2 ? 0xFFD4D4D4 : 0xFFE0C05A;
        DANGER = preset.radius <= 2 ? 0xFFFF4D4D : 0xFFE05A5A;
        RADIUS = preset.radius;
    }

    public static int categoryColor(int color) {
        return preset == Preset.MONO ? 0xFF8C8C8C : color;
    }

    public static int alpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    public static int mix(int first, int second, float amount) {
        float t = Math.max(0, Math.min(1, amount));
        int a1 = (first >>> 24) & 0xFF;
        int r1 = (first >>> 16) & 0xFF;
        int g1 = (first >>> 8) & 0xFF;
        int b1 = first & 0xFF;
        int a2 = (second >>> 24) & 0xFF;
        int r2 = (second >>> 16) & 0xFF;
        int g2 = (second >>> 8) & 0xFF;
        int b2 = second & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int withAlpha(int rgb) {
        int a = Math.round(Math.max(0, Math.min(1, opacity)) * 255);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    public static void border(DrawContext context, int x, int y, int width, int height, int color) {
        border(context, x, y, width, height, 0, color);
    }

    public static void border(DrawContext context, int x, int y, int width, int height,
                              int radius, int color) {
        UiShape.border(context, x, y, width, height, radius, color);
    }

    public static void hairline(DrawContext context,int x,int y,int width,int height,int radius,
                                int physicalWidth,int color) {
        UiShape.hairline(context,x,y,width,height,radius,physicalWidth,color);
    }

    /** Rounded fill with Java2D antialiasing; radius is in GUI pixels. */
    public static void rounded(DrawContext context, int x, int y, int width, int height, int radius, int color) {
        UiShape.rounded(context, x, y, width, height, radius, color);
    }

    public static void circle(DrawContext context, float centerX, float centerY, float radius, int color) {
        UiShape.circle(context, centerX, centerY, radius, color);
    }

    public static void pill(DrawContext context, int x, int y, int width, int height, int color) {
        UiShape.rounded(context, x, y, width, height, Math.min(width, height) / 2, color);
    }

    /** One-GUI-pixel outline plus fill, both with smooth caps. */
    public static void pillOutlined(DrawContext context, int x, int y, int width, int height,
                                    int fill, int border) {
        pill(context, x, y, width, height, border);
        if (width > 2 && height > 2) {
            pill(context, x + 1, y + 1, width - 2, height - 2, fill);
        }
    }

    /** Horizontal (or vertical) accent fade with rounded corners. */
    public static void gradient(DrawContext context, int x, int y, int width, int height,
                                int radius, int color, int startAlpha, int endAlpha,
                                boolean horizontal) {
        UiShape.gradient(context, x, y, width, height, radius, color, startAlpha, endAlpha, horizontal);
    }

    public static void check(DrawContext context, int x, int y, int size, int color) {
        UiShape.check(context, x, y, size, color);
    }

    /** Centered slider knob with its halo. */
    public static void knob(DrawContext context, int centerX, int centerY, int size, int color) {
        UiShape.knob(context, centerX, centerY, size, color);
    }

    public static void shadow(DrawContext context, int x, int y, int width, int height, int radius) {
        rounded(context, x - 2, y + 3, width + 4, height + 4, radius + 2, 0x26000000);
        rounded(context, x - 1, y + 1, width + 2, height + 2, radius + 1, 0x3A000000);
    }

    public static void panel(DrawContext context, int x, int y, int width, int height, int radius, int fill) {
        shadow(context, x, y, width, height, radius);
        rounded(context, x, y, width, height, radius, BORDER);
        rounded(context, x + 1, y + 1, width - 2, height - 2, Math.max(0, radius - 1), fill);
    }

    public static void uiSound() {
        if (!sounds) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.getSoundManager() != null) {
            client.getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.UI_BUTTON_CLICK, 0.55f));
        }
    }

    /** Hue, saturation, brightness in 0..1. */
    public static float[] rgbToHsb(int argb) {
        float r = ((argb >>> 16) & 0xFF) / 255f;
        float g = ((argb >>> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float hue;
        if (delta == 0) {
            hue = 0;
        } else if (max == r) {
            hue = ((g - b) / delta + (g < b ? 6 : 0)) / 6f;
        } else if (max == g) {
            hue = ((b - r) / delta + 2) / 6f;
        } else {
            hue = ((r - g) / delta + 4) / 6f;
        }
        float saturation = max == 0 ? 0 : delta / max;
        return new float[]{hue, saturation, max};
    }

    public static int hsbToRgb(float hue, float saturation, float brightness) {
        float h = hue - (float) Math.floor(hue);
        float s = Math.max(0, Math.min(1, saturation));
        float b = Math.max(0, Math.min(1, brightness));
        int i = (int) Math.floor(h * 6);
        float f = h * 6 - i;
        float p = b * (1 - s);
        float q = b * (1 - f * s);
        float t = b * (1 - (1 - f) * s);
        float r;
        float g;
        float bl;
        switch (i % 6) {
            case 0 -> { r = b; g = t; bl = p; }
            case 1 -> { r = q; g = b; bl = p; }
            case 2 -> { r = p; g = b; bl = t; }
            case 3 -> { r = p; g = q; bl = b; }
            case 4 -> { r = t; g = p; bl = b; }
            default -> { r = b; g = p; bl = q; }
        }
        int ri = Math.round(r * 255);
        int gi = Math.round(g * 255);
        int bi = Math.round(bl * 255);
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }
}
