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
        public PlayerList() {
            super("PlayerListWidget", "Игроки рядом с дистанцией", 240, -60);
        }

        public int widgetWidth() {
            return 150;
        }

        public int widgetHeight() {
            return Math.max(HudStyle.HEIGHT, dynamicHeight);
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (preview) {
                row(context, x, y, "Player123", "8m");
                row(context, x, y + HudStyle.HEIGHT + 2, "Friend", "21m");
                return;
            }
            List<PlayerEntity> players = new ArrayList<>(mc.world.getPlayers());
            players.remove(mc.player);
            players.sort(Comparator.comparingDouble(p -> mc.player.distanceTo(p)));
            int rowY = y;
            int shown = 0;
            for (PlayerEntity player : players) {
                if (shown > 5) {
                    break;
                }
                double distance = mc.player.distanceTo(player);
                if (distance > 64.0) {
                    continue;
                }
                row(context, x, rowY, player.getName().getString(), Math.round(distance) + "m");
                rowY += HudStyle.HEIGHT + 2;
                shown++;
            }
            setRows(shown);
        }

        private void row(DrawContext context, int x, int y, String name, String distance) {
            HudStyle.begin(context, x, y, widgetWidth(), HudStyle.Icon.PLAYER, Theme.ACCENT);
            UiFont.HUD.drawBaseline(context, MinecraftClient.getInstance().textRenderer, name,
                    x + HudStyle.PADDING + HudStyle.ICON - 1,
                    UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), Theme.TEXT);
            HudStyle.end(context, x, y, widgetWidth(), distance, Theme.ACCENT);
        }
    }

    /** Compact inventory grid: three rows of nine. */
    public static final class Inventory extends HudWidget {
        public Inventory() {
            super("InventoryWidget", "Содержимое инвентаря сеткой", 240, -10);
        }

        public int widgetWidth() {
            return 166;
        }

        public int widgetHeight() {
            return 58;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            Theme.rounded(context, x - 3, y - 3, widgetWidth() + 6, widgetHeight() + 6, 6, 0x990B0C10);
            Theme.border(context, x - 3, y - 3, widgetWidth() + 6, widgetHeight() + 6, 6, 0x33FFFFFF);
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
