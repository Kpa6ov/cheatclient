package com.he.cheatclient.module.render;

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
import java.util.Locale;

/** World-side readouts: nearby players, inventory contents and container usage. */
public final class WorldWidgets {
    private WorldWidgets() {
    }

    /** Players around you, closest first. */
    public static final class PlayerList extends HudWidget {
        public PlayerList() {
            super("PlayerListWidget", "Игроки рядом с дистанцией", 40, -60);
        }

        public int widgetWidth() {
            return 140;
        }

        public int widgetHeight() {
            return 14;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            var tr = MinecraftClient.getInstance().textRenderer;
            if (preview) {
                UiFont.SMALL.draw(context, tr, "Player123", x, y, Theme.TEXT);
                UiFont.SMALL_BOLD.drawRight(context, tr, "8m", x + widgetWidth(), y, Theme.ACCENT);
                UiFont.SMALL.draw(context, tr, "Friend", x, y + 12, Theme.TEXT);
                UiFont.SMALL_BOLD.drawRight(context, tr, "21m", x + widgetWidth(), y + 12, Theme.ACCENT);
                return;
            }
            List<PlayerEntity> players = new ArrayList<>(mc.world.getPlayers());
            players.remove(mc.player);
            players.sort(Comparator.comparingDouble(p -> mc.player.distanceTo(p)));
            int row = 0;
            for (PlayerEntity player : players) {
                if (row > 5) {
                    break;
                }
                double distance = mc.player.distanceTo(player);
                if (distance > 64.0) {
                    continue;
                }
                UiFont.SMALL.draw(context, tr, player.getName().getString(), x, y + row * 12, Theme.TEXT);
                UiFont.SMALL_BOLD.drawRight(context, tr, Math.round(distance) + "m",
                        x + widgetWidth(), y + row * 12, Theme.ACCENT);
                row++;
            }
        }
    }

    /** Compact inventory grid: three rows of nine. */
    public static final class Inventory extends HudWidget {
        public Inventory() {
            super("InventoryWidget", "Содержимое инвентаря сеткой", 40, -20);
        }

        public int widgetWidth() {
            return 162;
        }

        public int widgetHeight() {
            return 54;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            Theme.panel(context, x - 2, y - 2, widgetWidth() + 4, widgetHeight() + 4, 4, 0xC00E0F12);
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    int slot = 9 + row * 9 + col;
                    ItemStack stack = preview ? previewStack(row * 9 + col) : mc.player.getInventory().getStack(slot);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    context.drawItem(stack, x + col * 18, y + row * 18);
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

    /** Used slots in the container that is currently open. */
    public static final class ChestCounter extends HudWidget {
        public ChestCounter() {
            super("ChestCounterWidget", "Заполненность открытого контейнера", 40, 40);
        }

        public int widgetWidth() {
            return 120;
        }

        public int widgetHeight() {
            return 14;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            var tr = MinecraftClient.getInstance().textRenderer;
            String text;
            if (preview) {
                text = "18 / 27";
            } else if (mc.currentScreen instanceof HandledScreen<?> screen) {
                int total = 0;
                int used = 0;
                for (var slot : screen.getScreenHandler().slots) {
                    total++;
                    if (!slot.getStack().isEmpty()) {
                        used++;
                    }
                }
                text = used + " / " + total;
            } else {
                text = "—";
            }
            UiFont.SMALL.draw(context, tr, "CHEST", x, y, Theme.TEXT_DIM);
            UiFont.SMALL_BOLD.drawRight(context, tr, text, x + widgetWidth(), y, Theme.ACCENT);
        }
    }

    static String format(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
