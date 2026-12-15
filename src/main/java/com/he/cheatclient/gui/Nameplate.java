package com.he.cheatclient.gui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** One measured row for both the live name tag and the inspector. No sample data here. */
public final class Nameplate {
    private static final int PING_COLOR = 0xFF82E6A4;
    private static final int HEART_COLOR = 0xFFFF747F;
    private static final int DISTANCE_COLOR = 0xFFC3CBDA;
    private static final String HEART = "♥";
    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9a-fk-orx]|[\\p{Cf}]");
    private static final Pattern BREAKS = Pattern.compile("[\\p{Cc}\\p{Z}]+");

    private Nameplate() {}

    public record Data(String name, String prefix, Integer ping, Float health, Double distance, boolean friend) {
        public Data {
            name = clean(name);
            prefix = clean(prefix);
            int nick = nickIndex(name, prefix);
            if (nick >= 0) prefix = prefix.substring(0, nick).strip();
            if (ping != null && ping < 0) ping = null;
            if (health != null && (!Float.isFinite(health) || health < 0)) health = null;
            if (distance != null && (!Double.isFinite(distance) || distance < 0)) distance = null;
        }
    }

    private static String clean(String value) {
        if (value == null || value.isEmpty()) return "";
        String plain = FORMATTING.matcher(value).replaceAll("");
        return BREAKS.matcher(plain).replaceAll(" ").strip();
    }

    /** Require an actual nickname token, not a coincidental substring of a rank or alias. */
    private static int nickIndex(String name, String value) {
        if (name.isEmpty()) return -1;
        for (int i = 0, end = value.length() - name.length(); i <= end; i++) {
            if (value.regionMatches(true, i, name, 0, name.length())
                    && (i == 0 || !word(value.codePointBefore(i)))
                    && (i == end || !word(value.codePointAt(i + name.length())))) return i;
        }
        return -1;
    }

    private static boolean word(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || codePoint == '_';
    }

    public static String tabPrefix(String name, String display) {
        String plain = clean(display);
        int nick = nickIndex(clean(name), plain);
        return nick <= 0 ? "" : plain.substring(0, nick).strip();
    }

    enum Part {
        SIGNAL, PING, DIVIDER, PREFIX, NAME, HEART_ICON, HEALTH, DISTANCE;

        int color(boolean friend) {
            return switch (this) {
                case SIGNAL, PING -> PING_COLOR;
                case PREFIX -> Theme.ACCENT;
                case NAME -> friend ? Theme.ACCENT : Theme.TEXT;
                case HEART_ICON -> HEART_COLOR;
                case HEALTH -> Theme.TEXT;
                case DISTANCE -> DISTANCE_COLOR;
                case DIVIDER -> 0x21FFFFFF;
            };
        }
    }

    record Run(Part part, int x, int width, String text) {}

    public record Layout(int width, int height, float scale, int background, boolean friend, List<Run> runs) {
        private static final Layout EMPTY = new Layout(0, 0, 1, 0, false, List.of());
    }

    public static Layout layout(TextRenderer tr, Data data, int opacity, float scale, int maxWidth) {
        if (data == null || data.name.isEmpty() || maxWidth <= 0) return Layout.EMPTY;
        scale = Float.isFinite(scale) ? Math.clamp(scale, 0.25f, 1.5f) : 1f;
        float old = UiFont.scale();
        try {
            UiFont.setScale(scale / 1.5f);
            return measure(tr, data, opacity, scale, maxWidth);
        } finally {
            UiFont.setScale(old);
        }
    }

    private static Layout measure(TextRenderer tr, Data data, int opacity, float s, int maxWidth) {
        int pad = Math.round(5 * s);
        int gap = Math.round(4 * s);
        int space = Math.round(2.4f * s);
        int signal = Math.round(9 * s);
        int divider = gap * 2 + 1;
        int available = maxWidth - pad * 2;
        String name = trim(tr, data.name, Math.min(available, Math.round(144 * s)));
        if (name.isEmpty()) return Layout.EMPTY;
        int nameWidth = UiFont.OVERHEAD.width(tr, name);
        int budget = available - nameWidth;

        // Reserve the identity first. Drop whole optional fields at tight edges, never units
        // or a digit in a health/distance value. Only a text label can take an ellipsis.
        String hp = data.health == null ? "" : decimal(data.health, false);
        int heartWidth = hp.isEmpty() ? 0 : UiFont.OVERHEAD.width(tr, HEART);
        int hpWidth = UiFont.OVERHEAD.width(tr, hp);
        boolean health = hpWidth > 0 && heartWidth + space + hpWidth + divider <= budget;
        if (health) budget -= heartWidth + space + hpWidth + divider;
        String meters = data.distance == null ? "" : decimal(data.distance, true) + " м";
        int metersWidth = UiFont.OVERHEAD.width(tr, meters);
        int distanceGap = health ? gap : divider;
        boolean distance = metersWidth > 0 && metersWidth + distanceGap <= budget;
        if (distance) budget -= metersWidth + distanceGap;
        String ping = data.ping == null ? "" : data.ping + " мс";
        int pingWidth = UiFont.OVERHEAD.width(tr, ping);
        boolean latency = pingWidth > 0 && signal + space + pingWidth + divider <= budget;
        if (latency) budget -= signal + space + pingWidth + divider;
        String prefix = trim(tr, data.prefix, Math.min(Math.round(64 * s), budget - gap));
        int prefixWidth = UiFont.OVERHEAD.width(tr, prefix);

        List<Run> row = new ArrayList<>(9);
        int x = pad;
        if (latency) {
            row.add(new Run(Part.SIGNAL, x, signal, ""));
            x += signal + space;
            row.add(new Run(Part.PING, x, pingWidth, ping));
            x += pingWidth;
            row.add(new Run(Part.DIVIDER, x + gap, 1, ""));
            x += divider;
        }
        if (prefixWidth > 0) {
            row.add(new Run(Part.PREFIX, x, prefixWidth, prefix));
            x += prefixWidth + gap;
        }
        row.add(new Run(Part.NAME, x, nameWidth, name));
        x += nameWidth;
        if (health || distance) {
            row.add(new Run(Part.DIVIDER, x + gap, 1, ""));
            x += divider;
        }
        if (health) {
            row.add(new Run(Part.HEART_ICON, x, heartWidth, HEART));
            x += heartWidth + space;
            row.add(new Run(Part.HEALTH, x, hpWidth, hp));
            x += hpWidth;
        }
        if (distance) {
            if (health) x += gap;
            row.add(new Run(Part.DISTANCE, x, metersWidth, meters));
            x += metersWidth;
        }
        int alpha = Math.round(Math.clamp(opacity, 0, 100) * 255f / 100);
        return new Layout(x + pad, Math.round(17 * s), s, Theme.alpha(0x080A11, alpha),
                data.friend, List.copyOf(row));
    }

    // Work in tenths: the render loop needs neither a Formatter nor the machine's locale.
    private static String decimal(double number, boolean alwaysFraction) {
        long tenths = Math.round(number * 10);
        if (!alwaysFraction && tenths == 0 && number > 0) return "<0,1";
        if (!alwaysFraction && tenths % 10 == 0) return Long.toString(tenths / 10);
        return tenths / 10 + "," + tenths % 10;
    }

    /** The generic font trim works in UTF-16 units. Never split a surrogate in a server label. */
    private static String trim(TextRenderer tr, String value, int width) {
        if (width <= 0 || value.isEmpty()) return "";
        if (UiFont.OVERHEAD.width(tr, value) <= width) return value;
        int lo = 0;
        int hi = value.codePointCount(0, value.length());
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            String candidate = value.substring(0, value.offsetByCodePoints(0, mid)) + "…";
            if (UiFont.OVERHEAD.width(tr, candidate) <= width) lo = mid;
            else hi = mid - 1;
        }
        return lo == 0 ? "" : value.substring(0, value.offsetByCodePoints(0, lo)).stripTrailing() + "…";
    }

    public static void draw(DrawContext ctx, TextRenderer tr, Layout layout, int centerX, int bottom) {
        if (layout == null || layout.height == 0) return;
        int left = centerX - layout.width / 2;
        int top = bottom - layout.height;
        float s = layout.scale;
        int radius = Math.round(4 * s);
        Theme.rounded(ctx, left, top, layout.width, layout.height, radius, layout.background);
        // Theme's outline is one GUI pixel; halve the alpha for the reference's fine .5px edge.
        Theme.border(ctx, left, top, layout.width, layout.height, radius, 0x10FFFFFF);
        float old = UiFont.scale();
        try {
            UiFont.setScale(s / 1.5f);
            int baseline = UiFont.OVERHEAD.baselineInBox(top, layout.height);
            for (Run run : layout.runs) {
                int x = left + run.x;
                int color = run.part.color(layout.friend);
                switch (run.part) {
                    case SIGNAL -> {
                        int base = top + Math.round((layout.height + run.width) * 0.5f);
                        int step = Math.max(2, Math.round(3 * s));
                        int barWidth = Math.max(1, Math.min(step - 1, Math.round(2 * s)));
                        for (int i = 0; i < 3 && i * step < run.width; i++) {
                            int l = x + i * step;
                            int r = Math.min(l + barWidth, x + run.width);
                            ctx.fill(l, base - Math.max(1, Math.round((i + 1) * 3 * s)), r, base, color);
                        }
                    }
                    case DIVIDER -> {
                        int h = Math.round(8 * s);
                        int y = top + (layout.height - h) / 2;
                        ctx.fill(x, y, x + 1, y + h, color);
                    }
                    default -> UiFont.OVERHEAD.drawBaseline(ctx, tr, run.text, x, baseline, color);
                }
            }
        } finally {
            UiFont.setScale(old);
        }
    }
}
