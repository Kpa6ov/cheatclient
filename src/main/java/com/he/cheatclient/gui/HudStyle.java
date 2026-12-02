package com.he.cheatclient.gui;

import net.minecraft.client.gui.DrawContext;

/**
 * Shared look for HUD readouts: a rounded translucent pill with an icon glyph on the
 * left and the text right after it. Everything about the pill geometry lives here:
 * a widget that draws its own pill must use {@link #RADIUS} for the corners, place the
 * icon at {@code x + PADDING} and take the text x from {@link #textX}, so every pill on
 * screen has the same icon-to-text gap as the HTML constructor mockup.
 */
public final class HudStyle {
    /** Pill height in GUI pixels (mockup setting "pillHeight"). */
    public static final int HEIGHT = 17;
    /** Inner padding on the left and right of the pill (mockup "pillPadding"). */
    public static final int PADDING = 3;
    /** Icon font size (mockup "iconSize"); a Material glyph advances exactly this much. */
    public static final int ICON = 13;
    /**
     * Corner radius in GUI pixels (mockup "pillRadius"). Deliberately NOT {@code HEIGHT / 2}:
     * the mockup pill is a rounded rectangle, not a capsule.
     */
    public static final int RADIUS = 4;
    /** Gap between the icon glyph advance and the text (mockup "iconGap"). */
    public static final int ICON_GAP = 2;

    private static final String[] ICON_SPEED = {
            "........",
            "..####..",
            ".#....#.",
            "#...##.#",
            "#..##..#",
            "########",
            "........",
            "........"
    };
    private static final String[] ICON_SIGNAL = {
            ".........",
            ".......##",
            ".......##",
            "....##.##",
            "....##.##",
            ".##.##.##",
            ".##.##.##",
            ".##.##.##",
            ".##.##.##"
    };
    private static final String[] ICON_SERVER = {
            ".........",
            "#########",
            "#.......#",
            "#..###..#",
            "#########",
            "#.......#",
            "#..###..#",
            "#########",
            "........."
    };
    private static final String[] ICON_COMPASS = {
            "....#....",
            "...###...",
            "..#####..",
            ".##.#.##.",
            "##..#..##",
            ".##.#.##.",
            "..#####..",
            "...###...",
            "....#...."
    };
    private static final String[] ICON_POTION = {
            "...###...",
            "....#....",
            "....#....",
            "...###...",
            "..#####..",
            ".#######.",
            "#########",
            "#########",
            ".#######."
    };
    private static final String[] ICON_CHEST = {
            ".........",
            "#########",
            "#.......#",
            "#...##..#",
            "#...##..#",
            "#########",
            "#.......#",
            "#.......#",
            "#########"
    };
    private static final String[] ICON_LIST = {
            ".........",
            "##.#####.",
            ".........",
            "##.#####.",
            ".........",
            "##.#####.",
            ".........",
            "##.#####.",
            "........."
    };
    private static final String[] ICON_BAG = {
            "..#####..",
            ".#.....#.",
            "#########",
            "#.......#",
            "#.##.##.#",
            "#.......#",
            "#.##.##.#",
            "#.......#",
            "#########"
    };
    private static final String[] ICON_SHIELD = {
            ".#######.",
            "#########",
            "###...###",
            "###...###",
            ".#######.",
            ".#######.",
            "..#####..",
            "...###...",
            "....#...."
    };
    private static final String[] ICON_BELL = {
            "...###...",
            "..#####..",
            "..#####..",
            ".#######.",
            ".#######.",
            "#########",
            ".........",
            "...###..."
    };
    private static final String[] ICON_MEDIA = {
            ".........",
            "...##....",
            "...##....",
            "...##....",
            "...##....",
            ".####....",
            "#####....",
            ".###.....",
            "........."
    };

    private static final String[] ICON_MONITOR = {
            "#########",
            "#.......#",
            "#.#.#.#.#",
            "#.......#",
            "#.#.#.#.#",
            "#.......#",
            "#########",
            "....#....",
            "..#####.."
    };
    private static final String[] ICON_CLOCK = {
            "..#####..",
            ".#.....#.",
            "#...#...#",
            "#...#...#",
            "#...###.#",
            "#.......#",
            ".#.....#.",
            "..#####..",
            "........."
    };
    private static final String[] ICON_PLAYER = {
            "...###...",
            "..#####..",
            "..#####..",
            "...###...",
            "..#####..",
            ".#######.",
            ".#######.",
            ".##...##.",
            "........."
    };
    private static final String[] ICON_KEY = {
            "..#####..",
            ".#.....#.",
            ".#.....#.",
            ".#.....#.",
            ".#.....#.",
            ".#.....#.",
            "..#####..",
            ".........",
            "........."
    };
    public enum Icon {
        SPEED, SIGNAL, SERVER, COMPASS, POTION, CHEST, LIST, BAG, SHIELD, BELL, MEDIA,
        MONITOR, CLOCK, PLAYER, KEY
    }

    private HudStyle() {
    }

    /**
     * Actual advance of the icon glyph, measured with the font it is drawn from. Material
     * Icons glyphs all advance exactly one em (= {@link #ICON} at the current GUI scale),
     * and the potion flask comes from Font Awesome, so it has to be measured instead of
     * assumed. The pill width uses the same value, which is what keeps the glyph inside
     * the rounded frame.
     */
    public static int iconAdvance(Icon icon) {
        String glyph = glyph(icon);
        if (glyph.isEmpty()) {
            return ICON;
        }
        return fontFor(icon).width(net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                glyph);
    }

    /** Text x right after an icon glyph: advance + {@link #ICON_GAP}. */
    public static int textX(int iconX, int advance) {
        return iconX + advance + ICON_GAP;
    }

    /** The one and only icon-to-text layout used by every HUD row. */
    public static int textX(DrawContext context, int iconX, Icon icon) {
        return textX(iconX, iconAdvance(icon));
    }

    /** Width of a single-line pill: padding, icon glyph, gap, text, padding. */
    public static int pillWidth(Icon icon, int textWidth) {
        return PADDING * 2 + iconAdvance(icon) + ICON_GAP + textWidth;
    }

    /** Draws the pill background plus a left icon frame and returns the text start x. */
    public static int begin(DrawContext context, int x, int y, int width, Icon icon, int accent) {
        Theme.rounded(context, x, y, width, HEIGHT, RADIUS, 0x8A0B0C10);
        Theme.border(context, x, y, width, HEIGHT, RADIUS, 0x22FFFFFF);
        // The icon sits exactly on the padding line: no negative offset, or the wider
        // glyphs would poke out of the rounded frame.
        int iconX = x + PADDING;
        drawIcon(context, iconX, y, icon, accent);
        // Text starts where the glyph actually ends: the icon fonts have different
        // advances, and a fixed slot left a visible hole.
        return textX(context, iconX, icon);
    }

    public static void end(DrawContext context, int x, int y, int width, String value, int color) {
        UiFont.HUD.drawRightBaseline(context, net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                value, x + width - PADDING, UiFont.HUD.baselineInBox(y, HEIGHT), color);
    }

    public static void drawIcon(DrawContext context, int x, int y, Icon icon, int color) {
        String glyph = glyph(icon);
        if (glyph.isEmpty()) {
            return;
        }
        // The flask only exists as a filled glyph, so it comes from Font Awesome while
        // everything else is Material Icons Outlined.
        UiFont font = fontFor(icon);
        // Centre the icon's em box in the pill, exactly like the flexbox mockup does:
        // the icon fonts have ascent ≈ 1 em and no descent, so half of (ascent - descent)
        // below the pill centre lands the baseline. Material Icons has no latin "H", so
        // capHeight() is zero and cannot be used here.
        int baseline = y + Math.round(HEIGHT / 2f + (font.ascent() - font.descent()) / 2f);
        font.drawBaseline(context, net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                glyph, x, baseline, color);
    }

    private static UiFont fontFor(Icon icon) {
        return icon == Icon.POTION ? UiFont.FA : UiFont.ICONS;
    }

    /**
     * Material Icons Outlined codepoints. Verified by rendering the font and looking
     * at the glyphs, so these are not guesses.
     */
    private static String glyph(Icon icon) {
        return switch (icon) {
            case MONITOR -> "\uE30C";
            case SIGNAL -> "\uE202";
            case CLOCK -> "\uE8B5";
            case SPEED -> "\uE9E4";
            case COMPASS -> "\uE87A";
            case PLAYER -> "\uE7FD";
            case KEY -> "\uE312";
            case SHIELD -> "\uE32A";
            case BELL -> "\uE7F4";
            case CHEST -> "\uE1A1";
            case LIST -> "\uE8EF";
            case BAG -> "\uE1B1";
            case MEDIA -> "\uE405";
            case SERVER -> "\uE1DB";
            case POTION -> "\uF0C3";
        };
    }
}
