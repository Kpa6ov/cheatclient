package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Armor, saturation and any items you want counted. The watched list is editable in
 * the ClickGUI: add wind charges, totems, snowballs — or drop a line to stop counting.
 */
public class HudStats extends com.he.cheatclient.module.Module {
    private static HudStats INSTANCE;

    private final BoolSetting armor = add(new BoolSetting("Armor", true));
    private final BoolSetting saturationBar = add(new BoolSetting("Saturation Bar", true));
    private final BoolSetting saturationIcon = add(new BoolSetting("Saturation Icon", true));
    private final BoolSetting resources = add(new BoolSetting("Resources", true));
    private final BoolSetting showZero = add(new BoolSetting("Show Zero", false));
    private final StringListSetting items = add(new StringListSetting("Items", List.of(
            "minecraft:ender_pearl", "minecraft:golden_apple", "minecraft:potion",
            "minecraft:wind_charge")));
    private final TextSetting addItem = add(new TextSetting("Add Item", ""));
    private final NumberSetting offsetX = add(new NumberSetting("Offset X", 0, -400, 400, 1));
    private final NumberSetting offsetY = add(new NumberSetting("Offset Y", -60, -400, 400, 1));

    public HudStats() {
        super("HudStats", "Броня, насыщение и любые предметы иконками", com.he.cheatclient.module.Category.RENDER);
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

    @Override
    public void onTick() {
        String pending = addItem.get();
        if (pending != null && !pending.isBlank()) {
            java.util.List<String> current = new java.util.ArrayList<>(items.get());
            if (!current.contains(pending)) {
                current.add(pending);
                items.set(current);
            }
            addItem.set("");
            if (com.he.cheatclient.CheatClient.CONFIG != null) {
                com.he.cheatclient.CheatClient.CONFIG.save();
            }
        }
    }

    public void renderHud(DrawContext context) {
        if (mc.player == null) {
            return;
        }
        int left = mc.getWindow().getScaledWidth() / 2 - 60 + offsetX();
        int top = mc.getWindow().getScaledHeight() / 2 + offsetY();
        int x = left;
        var tr = mc.textRenderer;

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
                    UiFont.SMALL_BOLD.draw(context, tr, String.valueOf(durability), x + 1, top + 9, 0xFFEAEAEA);
                }
                x += 18;
            }
            if (x > left) {
                x += 4;
            }
        }

        if (saturationIcon.get()) {
            float saturation = mc.player.getHungerManager().getSaturationLevel();
            if (saturation > 0.01f) {
                context.drawItem(new ItemStack(Items.COOKED_BEEF), x, top);
                UiFont.SMALL_BOLD.draw(context, tr, String.valueOf(Math.round(saturation)),
                        x + 17, top + 9, 0xFFFFC24A);
                x += 26;
            }
        }

        if (!resources.get()) {
            return;
        }
        for (String entry : items.get()) {
            String id = entry == null ? "" : entry.trim();
            if (id.isEmpty()) {
                continue;
            }
            ItemStack stack = findStack(id);
            int count = countOf(id);
            if (stack.isEmpty() && count <= 0 && !showZero.get()) {
                continue;
            }
            if (stack.isEmpty()) {
                stack = new ItemStack(iconFor(id));
            }
            context.drawItem(stack, x, top);
            UiFont.SMALL_BOLD.draw(context, tr, String.valueOf(count), x + 17, top + 9, Theme.ACCENT);
            x += 26;
        }
    }

    /** Uses the first matching stack so the icon reflects the real item. */
    private ItemStack findStack(String id) {
        for (int slot = 0; slot < mc.player.getInventory().size(); slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            if (matches(stack, id)) {
                return stack;
            }
        }
        ItemStack offhand = mc.player.getOffHandStack();
        return matches(offhand, id) ? offhand : ItemStack.EMPTY;
    }

    private int countOf(String id) {
        int total = 0;
        for (int slot = 0; slot < mc.player.getInventory().size(); slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            if (matches(stack, id)) {
                total += stack.getCount();
            }
        }
        if (matches(mc.player.getOffHandStack(), id)) {
            total += mc.player.getOffHandStack().getCount();
        }
        return total;
    }

    /** "minecraft:potion" swallows every potion variant, everything else matches exactly. */
    private boolean matches(ItemStack stack, String id) {
        if (stack.isEmpty()) {
            return false;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        if (normalized.equals("minecraft:potion")) {
            return stack.isOf(Items.POTION) || stack.isOf(Items.SPLASH_POTION)
                    || stack.isOf(Items.LINGERING_POTION);
        }
        if (normalized.equals("minecraft:all_swords")) {
            return stack.isIn(net.minecraft.registry.tag.ItemTags.SWORDS);
        }
        return Registries.ITEM.getId(stack.getItem()).toString().equals(normalized);
    }

    /** Placeholder icon when the item is not in the inventory. */
    private net.minecraft.item.Item iconFor(String id) {
        var item = Registries.ITEM.get(net.minecraft.util.Identifier.tryParse(id));
        return item == Items.AIR ? Items.BARRIER : item;
    }
}
