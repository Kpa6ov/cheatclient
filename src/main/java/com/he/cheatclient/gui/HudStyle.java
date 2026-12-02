package com.he.cheatclient.gui;

import net.minecraft.client.gui.DrawContext;

/**
 * Shared look for HUD readouts: a rounded translucent pill with a small pixel icon and
 * a value aligned to the right edge. Icons are 9x9 masks so they stay crisp at any GUI
 * scale instead of being scaled textures.
 */
public final class HudStyle {
    public static final int HEIGHT = 16;
    public static final int PADDING = 6;
    public static final int ICON = 9;

    private static final String[] ICON_SPEED = {
            "..#####..",
            ".#######.",
            "###...###",
            "##.....##",
            "##..##.##",
            "##..##.##",
            "##.....##",
            ".##...##.",
            "..#####.."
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
        Theme.rounded(context, x, y, width, HEIGHT, HEIGHT / 2, 0x990B0C10);
        Theme.border(context, x, y, width, HEIGHT, HEIGHT / 2, 0x33FFFFFF);
        drawIcon(context, x + PADDING - 2, y + (HEIGHT - ICON) / 2, icon, accent);
        return x + PADDING + ICON + 2;
    }

    public static void end(DrawContext context, int x, int y, int width, String value, int color) {
        UiFont.SMALL_BOLD.drawRight(context, net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                value, x + width - PADDING, y + 4, color);
    }

    public static void drawIcon(DrawContext context, int x, int y, Icon icon, int color) {
        String[] mask = switch (icon) {
            case SPEED -> ICON_SPEED;
            case SIGNAL -> ICON_SIGNAL;
            case SERVER -> ICON_SERVER;
            case COMPASS -> ICON_COMPASS;
            case POTION -> ICON_POTION;
            case CHEST -> ICON_CHEST;
            case LIST -> ICON_LIST;
            case BAG -> ICON_BAG;
            case SHIELD -> ICON_SHIELD;
            case BELL -> ICON_BELL;
            case MEDIA -> ICON_MEDIA;
            case MONITOR -> ICON_MONITOR;
            case CLOCK -> ICON_CLOCK;
            case PLAYER -> ICON_PLAYER;
            case KEY -> ICON_KEY;
        };
        for (int row = 0; row < mask.length; row++) {
            String line = mask[row];
            for (int col = 0; col < line.length(); col++) {
                if (line.charAt(col) == '#') {
                    context.fill(x + col, y + row, x + col + 1, y + row + 1, color);
                }
            }
        }
    }
}
