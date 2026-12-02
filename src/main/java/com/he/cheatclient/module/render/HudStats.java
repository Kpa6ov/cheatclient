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
 * Extra HUD readouts drawn as icons: armor pieces with durability on the left, and a
 * row of watched items (pearls, apples, potions) with their counts.
 */
public class HudStats extends Module {
    private static HudStats INSTANCE;
    private final BoolSetting saturationBar = add(new BoolSetting("Saturation Bar", true));
    private final BoolSetting armor = add(new BoolSetting("Armor", true));
    private final BoolSetting resources = add(new BoolSetting("Resources", true));
    private final TextSetting watch = add(new TextSetting("Watch",
            "minecraft:ender_pearl,minecraft:golden_apple,minecraft:potion"));
    private final NumberSetting offsetX = add(new NumberSetting("Offset X", 0, -400, 400, 1));
    private final NumberSetting offsetY = add(new NumberSetting("Offset Y", -60, -400, 400, 1));

    public HudStats() {
        super("HudStats", "Броня и предметы иконками на экране", Category.RENDER);
        INSTANCE = this;
    }

    public static boolean saturationBarActive() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.saturationBar.get();
    }

    public int offsetX() {
        return offsetX.get().intValue();
    }

    public int offsetY() {
        return offsetY.get().intValue();
    }

    public void setOffset(int x, int y) {
        offsetX.set((double) Math.max(-400, Math.min(400, x)));
        offsetY.set((double) Math.max(-400, Math.min(400, y)));
    }

    public void renderHud(DrawContext context) {
        if (mc.player == null) {
            return;
        }
        int left = mc.getWindow().getScaledWidth() / 2 - 60 + offsetX();
        int top = mc.getWindow().getScaledHeight() / 2 + offsetY();
        int x = left;

        if (armor.get()) {
            for (net.minecraft.entity.EquipmentSlot slot : new net.minecraft.entity.EquipmentSlot[]{
                    net.minecraft.entity.EquipmentSlot.HEAD, net.minecraft.entity.EquipmentSlot.CHEST,
                    net.minecraft.entity.EquipmentSlot.LEGS, net.minecraft.entity.EquipmentSlot.FEET}) {
                ItemStack stack = mc.player.getEquippedStack(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                context.drawItem(stack, x, top);
                if (stack.isDamageable() && stack.getMaxDamage() > 0) {
                    int durability = stack.getMaxDamage() - stack.getDamage();
                    UiFont.SMALL_BOLD.draw(context, mc.textRenderer, String.valueOf(durability),
                            x + 1, top + 9, 0xFFEAEAEA);
                }
                x += 18;
            }
            if (x > left) {
                x += 4;
            }
        }
        if (true) {
            float saturation = mc.player.getHungerManager().getSaturationLevel();
            if (saturation > 0.01f) {
                context.drawItem(new ItemStack(Items.COOKED_BEEF), x, top);
                int gold = 0xFFFFC24A;
                UiFont.SMALL_BOLD.draw(context, mc.textRenderer,
                        String.valueOf(Math.round(saturation)), x + 17, top + 9, gold);
                x += 26;
            }
        }
        if (resources.get()) {
            for (String id : watch.get().split(",")) {
                String trimmed = id.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                ItemStack stack = findStack(trimmed);
                if (stack.isEmpty()) {
                    continue;
                }
                context.drawItem(stack, x, top);
                int count = countOf(trimmed);
                UiFont.SMALL_BOLD.draw(context, mc.textRenderer, String.valueOf(count),
                        x + 17, top + 9, Theme.ACCENT);
                x += 26;
            }
        }
    }

    private ItemStack findStack(String id) {
        for (int slot = 0; slot < mc.player.getInventory().size(); slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (id.equals("minecraft:potion") ? stack.isOf(Items.POTION)
                    : Registries.ITEM.getId(stack.getItem()).toString().equals(id)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private int countOf(String id) {
        int total = 0;
        for (int slot = 0; slot < mc.player.getInventory().size(); slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (id.equals("minecraft:potion") ? stack.isOf(Items.POTION)
                    : Registries.ITEM.getId(stack.getItem()).toString().equals(id)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
