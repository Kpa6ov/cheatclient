package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Armor, saturation and any items you want counted, on one shared HUD pill. The
 * watched list is editable in the ClickGUI: add wind charges, totems, snowballs —
 * or drop a line to stop counting.
 */
public class HudStats extends com.he.cheatclient.module.Module {
    private static HudStats INSTANCE;

    /** Vanilla item sprites are 16x16, so a HudStyle.HEIGHT row cannot hold them. */
    private static final int ICON = 16;
    /** HudStyle.HEIGHT plus 8 px for the taller 16x16 sprites. */
    private static final int PANEL_HEIGHT = HudStyle.HEIGHT + 8;
    /** Gap between two content units: armor, saturation, then every watched item. */
    private static final int GAP = 2;
    private static final int SATURATION_COLOR = 0xFFFFC24A;
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final BoolSetting armor = add(new BoolSetting("Armor", true));
    private final BoolSetting saturationBar = add(new BoolSetting("Saturation Bar", true));
    private final BoolSetting saturationIcon = add(new BoolSetting("Saturation Icon", true));
    private final BoolSetting resources = add(new BoolSetting("Resources", true));
    private final BoolSetting showZero = add(new BoolSetting("Show Zero", false));
    private final StringListSetting items = add(new StringListSetting("Items", List.of(
            "minecraft:ender_pearl", "minecraft:golden_apple", "minecraft:potion",
            "minecraft:wind_charge")));
    private final TextSetting addItem = add(new TextSetting("Add Item", ""));
    private final NumberSetting offsetX = add(new NumberSetting("Offset X", -230, -8192, 8192, 1));
    private final NumberSetting offsetY = add(new NumberSetting("Offset Y", -80, -8192, 8192, 1));

    /** Real bounds of the last drawn pill, used by the HUD editor. */
    private int lastWidth = HudStyle.PADDING * 2 + ICON;
    private int lastHeight = PANEL_HEIGHT;

    public HudStats() {
        super("HudStats", "Броня, насыщение и любые предметы иконками", com.he.cheatclient.module.Category.RENDER);
        INSTANCE = this;
    }

    public static boolean saturationBarActive() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.saturationBar.get();
    }

    public final com.he.cheatclient.gui.HudAppearance appearance =
            new com.he.cheatclient.gui.HudAppearance(this);

    public int offsetX() {
        return offsetX.get().intValue();
    }

    public int offsetY() {
        return offsetY.get().intValue();
    }

    public void setOffset(int x, int y) {
        offsetX.set((double) Math.max(-8192, Math.min(8192, x)));
        offsetY.set((double) Math.max(-8192, Math.min(8192, y)));
    }

    /** Width of the last drawn pill, measured from the content that was actually drawn. */
    public int panelWidth() {
        return Math.max(1, lastWidth);
    }

    /** Height of the last drawn pill; one tall HUD row for the 16x16 sprites. */
    public int panelHeight() {
        return Math.max(1, lastHeight);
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
        var tr = mc.textRenderer;


        // Measure the real content first: the pill is exactly as wide as what it holds.
        List<Content> content = new ArrayList<>();
        if (armor.get()) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack stack = mc.player.getEquippedStack(slot);
                if (!stack.isEmpty()) {
                    content.add(new Content(stack, "", 0, true, 0));
                }
            }
        }
        if (saturationIcon.get()) {
            float saturation = mc.player.getHungerManager().getSaturationLevel();
            if (saturation > 0.01f) {
                String amount = String.valueOf(Math.round(saturation));
                content.add(new Content(new ItemStack(Items.COOKED_BEEF), amount,
                        SATURATION_COLOR, false, UiFont.HUD_BOLD.width(tr, amount)));
            }
        }
        if (resources.get()) {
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
                String amount = String.valueOf(count);
                content.add(new Content(stack, amount, Theme.ACCENT, false,
                        UiFont.HUD_BOLD.width(tr, amount)));
            }
        }
        if (content.isEmpty()) {
            return;
        }
        drawContent(context, content);
    }

    public void renderPreview(DrawContext context) {
        var tr = mc.textRenderer;
        List<Content> sample = new ArrayList<>();
        for (var item : List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE,
                Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS))
            sample.add(new Content(new ItemStack(item), "", 0, true, 0));
        sample.add(new Content(new ItemStack(Items.COOKED_BEEF), "5", SATURATION_COLOR, false,
                UiFont.HUD_BOLD.width(tr, "5")));
        sample.add(new Content(new ItemStack(Items.ENDER_PEARL), "16", Theme.ACCENT, false,
                UiFont.HUD_BOLD.width(tr, "16")));
        sample.add(new Content(new ItemStack(Items.GOLDEN_APPLE), "8", Theme.ACCENT, false,
                UiFont.HUD_BOLD.width(tr, "8")));
        drawContent(context, sample);
    }

    private void drawContent(DrawContext context, List<Content> content) {
        var tr = mc.textRenderer;
        int contentWidth = 0;
        for (Content unit : content) {
            if (contentWidth > 0) {
                contentWidth += GAP;
            }
            contentWidth += ICON;
            if (!unit.stackOverlay()) {
                contentWidth += HudStyle.ICON_GAP + unit.numberWidth();
            }
        }
        int width = HudStyle.PADDING * 2 + contentWidth;
        lastWidth = Math.round(width * appearance.scale());
        lastHeight = Math.round(PANEL_HEIGHT * appearance.scale());

        int left = appearance.screenX(mc.getWindow().getScaledWidth(), lastWidth, offsetX());
        int top = appearance.screenY(mc.getWindow().getScaledHeight(), lastHeight, offsetY());
        appearance.pushScale(context, left, top);
        appearance.draw(context, left, top, width, PANEL_HEIGHT);
        int iconY = top + (PANEL_HEIGHT - ICON) / 2;
        int baseline = UiFont.HUD_BOLD.baselineInBox(top, PANEL_HEIGHT);
        int x = left + HudStyle.PADDING;
        for (Content unit : content) {
            context.drawItem(unit.stack(), x, iconY);
            if (unit.stackOverlay()) {
                context.drawStackOverlay(tr, unit.stack(), x, iconY);
                x += ICON;
            } else {
                // Same icon-to-number gap as the icon pills: one HudStyle.ICON_GAP.
                UiFont.HUD_BOLD.drawBaseline(context, tr, unit.number(),
                        HudStyle.textX(x, ICON), baseline, unit.numberColor());
                x += ICON + HudStyle.ICON_GAP + unit.numberWidth();
            }
            x += GAP;
        }
        context.getMatrices().popMatrix();
    }

    /** One icon plus the number drawn next to it (or the vanilla stack overlay instead). */
    private record Content(ItemStack stack, String number, int numberColor,
                           boolean stackOverlay, int numberWidth) {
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
        var item = Registries.ITEM.get(Identifier.tryParse(id));
        return item == Items.AIR ? Items.BARRIER : item;
    }
}
