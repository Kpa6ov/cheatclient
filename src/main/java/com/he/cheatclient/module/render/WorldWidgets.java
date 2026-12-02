package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** World-side readouts in the shared pill style. */
public final class WorldWidgets {
    private WorldWidgets() {
    }

    /** Players around you, closest first. */
    public static final class PlayerList extends HudWidget {
        /** Gap between the icon and the nick, and between the nick and the distance. */
        private static final int ICON_GAP = 4;
        private static final int VALUE_GAP = 4;
        private static final int ROW_STEP = HudStyle.HEIGHT + 2;
        private static final int PILL_FILL = 0x8A0B0C10;
        private static final int PILL_BORDER = 0x22FFFFFF;

        /** Width of the last drawn frame; every row of that frame shares it. */
        private int lastWidth = HudStyle.PADDING * 2 + HudStyle.ICON + ICON_GAP;
        private int rows;

        public PlayerList() {
            super("PlayerListWidget", "Игроки рядом с дистанцией", 240, -60);
        }

        public int widgetWidth() {
            return lastWidth;
        }

        public int widgetHeight() {
            return rows <= 0 ? 0 : rows * ROW_STEP - 2;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                drawRows(context, x, y, List.of(
                        new String[]{"Player123", "8m"},
                        new String[]{"Friend", "21m"}));
                return;
            }
            List<PlayerEntity> players = new ArrayList<>(mc.world.getPlayers());
            players.remove(mc.player);
            players.sort(Comparator.comparingDouble(p -> mc.player.distanceTo(p)));
            List<String[]> entries = new ArrayList<>();
            for (PlayerEntity player : players) {
                if (entries.size() >= 6) {
                    break;
                }
                double distance = mc.player.distanceTo(player);
                if (distance > 64.0) {
                    continue;
                }
                entries.add(new String[]{player.getName().getString(), Math.round(distance) + "m"});
            }
            drawRows(context, x, y, entries);
        }

        /**
         * Two passes over the rows: the first measures the nick/distance pairs, the second
         * draws every pill at the widest pair so the right edge of the list stays even.
         */
        private void drawRows(DrawContext context, int x, int y, List<String[]> entries) {
            var renderer = MinecraftClient.getInstance().textRenderer;
            int width = 0;
            for (String[] entry : entries) {
                int nameWidth = UiFont.HUD.width(renderer, entry[0]);
                int valueWidth = UiFont.HUD.width(renderer, entry[1]);
                width = Math.max(width, rowWidth(nameWidth, valueWidth));
            }
            lastWidth = width;
            int rowY = y;
            for (int index = 0; index < entries.size(); index++) {
                row(context, x, rowY, lastWidth, entries.get(index)[0], entries.get(index)[1]);
                rowY += ROW_STEP;
            }
            rows = entries.size();
        }

        /**
         * PADDING + icon + gap + nick + gap + value + PADDING. Only the parts that are
         * actually drawn are counted, so no fixed 150/168-style box is used.
         */
        private static int rowWidth(int nameWidth, int valueWidth) {
            return HudStyle.PADDING + HudStyle.ICON + ICON_GAP + nameWidth
                    + VALUE_GAP + valueWidth + HudStyle.PADDING;
        }

        private void row(DrawContext context, int x, int y, int width, String name, String distance) {
            // HudStyle.begin() shifts its icon three pixels left and returns a text x that
            // overlaps it, so the pill and the icon are placed from the same constants the
            // width uses; the nick starts exactly ICON_GAP after the 8 px icon frame.
            Theme.rounded(context, x, y, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, PILL_FILL);
            Theme.border(context, x, y, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, PILL_BORDER);
            HudStyle.drawIcon(context, x + HudStyle.PADDING, y, HudStyle.Icon.PLAYER, Theme.ACCENT);
            var renderer = MinecraftClient.getInstance().textRenderer;
            int baseline = UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT);
            UiFont.HUD.drawBaseline(context, renderer, name,
                    x + HudStyle.PADDING + HudStyle.ICON + ICON_GAP, baseline, Theme.TEXT);
            UiFont.HUD.drawRightBaseline(context, renderer, distance,
                    x + width - HudStyle.PADDING, baseline, Theme.ACCENT);
        }
    }

    /** Compact inventory grid: three rows of nine. */
    public static final class Inventory extends HudWidget {
        private static final int COLUMNS = 9;
        private static final int ROWS = 3;
        /** Slot pitch; the item sprite is 16 px and the last slot has no trailing gap. */
        private static final int SLOT = 18;
        private static final int ITEM = 16;
        private static final int GRID_OFFSET = 9;

        public Inventory() {
            super("InventoryWidget", "Содержимое инвентаря сеткой", 240, -10);
        }

        public int widgetWidth() {
            return (COLUMNS - 1) * SLOT + ITEM;
        }

        public int widgetHeight() {
            return (ROWS - 1) * SLOT + ITEM;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            Theme.rounded(context, x - 3, y - 3, widgetWidth() + 6, widgetHeight() + 6, 6, 0x990B0C10);
            Theme.border(context, x - 3, y - 3, widgetWidth() + 6, widgetHeight() + 6, 6, 0x33FFFFFF);
            for (int row = 0; row < ROWS; row++) {
                for (int col = 0; col < COLUMNS; col++) {
                    int slot = GRID_OFFSET + row * COLUMNS + col;
                    ItemStack stack = preview ? previewStack(row * COLUMNS + col) : mc.player.getInventory().getStack(slot);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    context.drawItem(stack, x + col * SLOT, y + row * SLOT);
                }
            }
        }

        private ItemStack previewStack(int index) {
            return switch (index % 5) {
                case 0 -> new ItemStack(net.minecraft.item.Items.DIAMOND_SWORD);
                case 1 -> new ItemStack(net.minecraft.item.Items.GOLDEN_APPLE, 8);
                case 2 -> new ItemStack(net.minecraft.item.Items.ENDER_PEARL, 16);
                case 3 -> new ItemStack(net.minecraft.item.Items.COOKED_BEEF, 12);
                default -> new ItemStack(net.minecraft.item.Items.OBSIDIAN, 32);
            };
        }
    }

    /** How full the open container is. */
    public static final class Container extends HudWidget {
        public Container() {
            super("ContainerWidget", "Сколько слотов занято в открытом сундуке или бочке", 240, 60);
        }

        public int widgetWidth() {
            return 150;
        }

        public int widgetHeight() {
            return HudStyle.HEIGHT;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            String text;
            if (preview) {
                text = "18 / 27";
            } else if (mc.currentScreen instanceof HandledScreen<?> screen) {
                int total = 0;
                int used = 0;
                for (var slot : screen.getScreenHandler().slots) {
                    // Player inventory slots are not part of the container we opened.
                    if (slot.inventory == mc.player.getInventory()) {
                        continue;
                    }
                    total++;
                    if (!slot.getStack().isEmpty()) {
                        used++;
                    }
                }
                text = used + " / " + total;
            } else {
                text = "—";
            }
            HudStyle.begin(context, x, y, widgetWidth(), HudStyle.Icon.CHEST, Theme.ACCENT);
            UiFont.HUD.draw(context, MinecraftClient.getInstance().textRenderer, "СУНДУК",
                    x + HudStyle.PADDING + HudStyle.ICON + 2, y + 4, Theme.TEXT);
            HudStyle.end(context, x, y, widgetWidth(), text, Theme.ACCENT);
        }
    }
}
