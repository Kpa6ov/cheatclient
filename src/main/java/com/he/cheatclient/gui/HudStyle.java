package com.he.cheatclient.gui;

import net.minecraft.client.gui.DrawContext;

/**
 * Shared look for HUD readouts: a rounded translucent pill with a small pixel icon and
 * a value aligned to the right edge. Icons are 9x9 masks so they stay crisp at any GUI
 * scale instead of being scaled textures.
 */
public final class HudStyle {
    public static final int HEIGHT = 12;
    public static final int PADDING = 4;
    public static final int ICON = 8;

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

    /** Draws the pill background plus a left icon frame and returns the text start x. */
    public static int begin(DrawContext context, int x, int y, int width, Icon icon, int accent) {
        Theme.rounded(context, x, y, width, HEIGHT, HEIGHT / 2, 0x8A0B0C10);
        Theme.border(context, x, y, width, HEIGHT, HEIGHT / 2, 0x22FFFFFF);
        int iconX = x + PADDING - 3;
        drawIcon(context, iconX, y, icon, accent);
        // Text starts where the glyph actually ends, not after a fixed slot: the icon
        // fonts have different advances, and a fixed slot left a visible hole.
        String glyph = glyph(icon);
        if (glyph.isEmpty()) {
            return iconX + ICON;
        }
        UiFont iconFont = icon == Icon.POTION ? UiFont.FA : UiFont.ICONS;
        int advance = Math.round(iconFont.width(
                net.minecraft.client.MinecraftClient.getInstance().textRenderer, glyph));
        return iconX + Math.max(ICON, advance) + 2;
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
        UiFont font = icon == Icon.POTION ? UiFont.FA : UiFont.ICONS;
        // Material Icons has no latin "H", so capHeight() is zero and baselineInBox
        // would put the glyph above the pill. Centre by the ink box instead.
        int baseline = y + Math.round(HEIGHT / 2f + (icon == Icon.POTION ? 3.2f : 4.7f));
        font.drawBaseline(context, net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                glyph, x - 1, baseline, color);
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
