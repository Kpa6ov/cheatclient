package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;

/**
 * Small block of extra HUD readouts: armor, saturation, and counts of the items the
 * player cares about before a fight (pearls, potions, apples).
 */
public class HudStats extends Module {
    private final BoolSetting armor = add(new BoolSetting("Armor", true));
    private final BoolSetting food = add(new BoolSetting("Saturation", true));
    private final BoolSetting resources = add(new BoolSetting("Resources", true));
    private final TextSetting watch = add(new TextSetting("Watch",
            "minecraft:ender_pearl,minecraft:golden_apple,minecraft:potion"));
    private final NumberSetting offsetX = add(new NumberSetting("Offset X", 0, -400, 400, 1));
    private final NumberSetting offsetY = add(new NumberSetting("Offset Y", -60, -400, 400, 1));

    public HudStats() {
        super("HudStats", "Броня, сытость и счётчики предметов на экране", Category.RENDER);
    }

    public void renderHud(DrawContext context) {
        if (mc.player == null) {
            return;
        }
        int left = mc.getWindow().getScaledWidth() / 2 - 60 + offsetX.get().intValue();
        int top = mc.getWindow().getScaledHeight() / 2 + offsetY.get().intValue();
        int line = 0;

        if (armor.get()) {
            int points = mc.player.getArmor();
            drawBar(context, left, top + line * 12, "ARMOR", points / 20f, String.valueOf(points));
            line++;
        }
        if (food.get()) {
            float saturation = mc.player.getHungerManager().getSaturationLevel();
            drawBar(context, left, top + line * 12, "SAT", saturation / 20f,
                    String.valueOf(Math.round(saturation)));
            line++;
        }
        if (resources.get()) {
            for (String id : watch.get().split(",")) {
                String trimmed = id.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                int count = countOf(trimmed);
                if (count <= 0) {
                    continue;
                }
                String label = shortName(trimmed);
                UiFont.SMALL.draw(context, mc.textRenderer, label, left, top + line * 12, 0xFF9A9DA6);
                UiFont.SMALL_BOLD.drawRight(context, mc.textRenderer, String.valueOf(count),
                        left + 110, top + line * 12, Theme.ACCENT);
                line++;
            }
        }
    }

    private void drawBar(DrawContext context, int x, int y, String label, float ratio, String value) {
        UiFont.SMALL.draw(context, mc.textRenderer, label, x, y, 0xFF9A9DA6);
        int barX = x + 34;
        int barY = y + 4;
        int width = 56;
        context.fill(barX, barY, barX + width, barY + 3, 0x30FFFFFF);
        int filled = Math.round(width * Math.max(0.0f, Math.min(1.0f, ratio)));
        if (filled > 0) {
            context.fill(barX, barY, barX + filled, barY + 3, Theme.ACCENT);
        }
        UiFont.SMALL_BOLD.drawRight(context, mc.textRenderer, value, x + 110, y, 0xFFFFFFFF);
    }

    private int countOf(String id) {
        int total = 0;
        for (int slot = 0; slot < mc.player.getInventory().size(); slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            if (stack.isEmpty()) {
                continue;
            }
            String stackId = Registries.ITEM.getId(stack.getItem()).toString();
            if (id.equals("minecraft:potion") ? stack.isOf(Items.POTION) : stackId.equals(id)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static String shortName(String id) {
        String name = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return name.replace('_', ' ').toUpperCase(java.util.Locale.ROOT);
    }
}
