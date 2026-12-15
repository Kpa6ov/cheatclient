package com.he.cheatclient.gui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Equipment row shared by the world HUD and the ClickGUI inspector. */
public final class ItemPanel {
    private static final int ICON = 16, GAP = 2, LINE = 9;
    private static final int OFFHAND = 0, CHEST = 2, MAIN = 5;

    public enum Kind {
        ARMOR("protection", "unbreaking", "thorns"),
        SWORD("sharpness", "unbreaking"),
        BOW("power", "unbreaking"),
        MACE("density", "wind_burst", "unbreaking"),
        SPEAR("lunge", "sharpness", "unbreaking");

        private final List<String> defaults;

        Kind(String... paths) {
            defaults = Arrays.stream(paths).map(path -> "minecraft:" + path).toList();
        }
    }

    public record Options(boolean armor, boolean offhand, boolean enchantments,
                          Map<Kind, List<String>> filters) {
        public Options {
            var snapshot = new EnumMap<Kind, List<String>>(Kind.class);
            filters.forEach((kind, ids) -> snapshot.put(kind, List.copyOf(new LinkedHashSet<>(ids))));
            filters = Map.copyOf(snapshot);
        }

        public List<String> selected(Kind kind) {
            // An explicitly empty selection is not a request for defaults.
            return filters.getOrDefault(kind, defaults(kind));
        }

        boolean visible(int slot) {
            return slot == MAIN || (slot == OFFHAND ? offhand : armor);
        }
    }

    public record Column(int slot, ItemStack stack, List<String> lines, float width) {}

    /** Keep subpixel precision until drawing: six rounded widths can shift the center. */
    public record Layout(List<Column> columns, float extent, int height, float scale) {
        public int width() {
            return Math.round(extent);
        }

        public float center(int i) {
            float x = -extent / 2f;
            for (int j = 0; j < i; j++) x += span(columns, j) + GAP * scale;
            return x + span(columns, i) / 2f;
        }
    }

    private ItemPanel() {}

    public static List<String> defaults(Kind kind) {
        return kind.defaults;
    }

    public static List<String> available(Kind kind) {
        return ItemEnchantments.available(kind);
    }

    public static String code(Kind kind, String id) {
        return ItemEnchantments.code(kind, id);
    }

    public static String label(String id) {
        return ItemEnchantments.label(id);
    }

    /** Off hand, helmet, chest, leggings, boots, main hand; no synthetic levels here. */
    public static Layout layout(TextRenderer tr, List<ItemStack> six, Options options, float scale) {
        return measure(tr, six, options, scale, false, false);
    }

    public static Layout layoutSample(TextRenderer tr, List<ItemStack> six, Options options,
                                      float scale, boolean high) {
        return measure(tr, six, options, scale, true, high);
    }

    private static Layout measure(TextRenderer tr, List<ItemStack> six, Options options,
                                  float scale, boolean sample, boolean high) {
        if (six.size() != MAIN + 1) throw new IllegalArgumentException("Expected six equipment slots");
        float previous = UiFont.scale();
        try {
            UiFont.setScale(scale / 1.5f);
            var columns = new ArrayList<Column>(six.size());
            for (int i = 0; i < six.size(); i++) {
                ItemStack stack = six.get(i);
                if (!options.visible(i) || stack.isEmpty()) continue;
                List<String> lines = List.of();
                if (options.enchantments()) {
                    Kind kind = category(i, stack);
                    if (kind != null && !options.selected(kind).isEmpty()) {
                        var levels = sample ? sampleLevels(kind, i, high, options) : levels(stack);
                        lines = captions(kind, options, levels);
                    }
                }
                columns.add(column(tr, i, stack, lines, scale));
            }
            return arrange(columns, scale);
        } finally {
            UiFont.setScale(previous);
        }
    }

    static Column column(TextRenderer tr, int slot, ItemStack stack, List<String> lines, float scale) {
        float icon = ICON * scale;
        float width = icon;
        for (String line : lines) width = Math.max(width, UiFont.OVERHEAD.width(tr, line));
        // At GUI scale 1 or 2, the U10 advance rounds to 17 instead of 16.
        // Share at most one pixel of the gap for rounding, not for long captions.
        if (width - icon <= Math.min(1f, GAP * scale)) width = icon;
        return new Column(slot, stack, lines, width);
    }

    static Layout arrange(List<Column> columns, float scale) {
        if (columns.isEmpty()) return new Layout(List.of(), 0, 0, scale);
        float extent = (columns.size() - 1) * GAP * scale;
        int rows = 0;
        for (int i = 0; i < columns.size(); i++) {
            extent += span(columns, i);
            rows = Math.max(rows, columns.get(i).lines().size());
        }
        int height = ICON + (rows == 0 ? 0 : GAP + rows * LINE);
        return new Layout(List.copyOf(columns), extent, Math.round(height * scale), scale);
    }

    // Mirror only columns that need extra room. This keeps both the text bounds
    // and the icon centers symmetric when just one outer item has a long caption.
    private static float span(List<Column> columns, int i) {
        return Math.max(columns.get(i).width(), columns.get(columns.size() - 1 - i).width());
    }

    public static void draw(DrawContext ctx, TextRenderer tr, Layout layout, int centerX, int bottom) {
        if (layout.columns().isEmpty()) return;
        float scale = layout.scale();
        float previous = UiFont.scale();
        try {
            UiFont.setScale(scale / 1.5f);
            var font = UiFont.OVERHEAD;
            float iconTop = bottom - ICON * scale;
            var matrices = ctx.getMatrices();
            for (int i = 0; i < layout.columns().size(); i++) {
                Column column = layout.columns().get(i);
                float center = centerX + layout.center(i);
                matrices.pushMatrix();
                try {
                    // Vanilla item models alone have an intrinsic 16 px size.
                    matrices.translate(center - ICON * scale / 2f, iconTop);
                    matrices.scale(scale, scale);
                    ctx.drawItemWithoutEntity(column.stack(), 0, 0);
                } finally {
                    matrices.popMatrix();
                }
                int rows = column.lines().size();
                for (int row = 0; row < rows; row++) {
                    String line = column.lines().get(row);
                    float mid = iconTop - (GAP + LINE * (rows - row - .5f)) * scale;
                    float baseline = mid + font.capHeight() / 2f;
                    int x = Math.round(center - font.width(tr, line) / 2f);
                    // Keep the soft shadow inside the line gap, even at 150%.
                    font.drawBaseline(ctx, tr, line, x - 1, baseline, 0x55000000);
                    font.drawBaseline(ctx, tr, line, x + 1, baseline, 0x55000000);
                    font.drawBaseline(ctx, tr, line, x, baseline + 1, 0xAA000000);
                    font.drawBaseline(ctx, tr, line, x, baseline, 0xFFFFFFFF);
                }
            }
        } finally {
            UiFont.setScale(previous);
        }
    }

    private static Kind category(int slot, ItemStack stack) {
        if (slot > OFFHAND && slot < MAIN) return Kind.ARMOR;
        if (stack.isOf(Items.BOW)) return Kind.BOW;
        if (stack.isOf(Items.MACE)) return Kind.MACE;
        if (stack.isIn(ItemTags.SPEARS)) return Kind.SPEAR;
        if (stack.isIn(ItemTags.SWORDS)) return Kind.SWORD;
        if (stack.isIn(ItemTags.ARMOR_ENCHANTABLE)) return Kind.ARMOR;
        // No item tags at the title screen. Match only vanilla IDs, not display
        // names or arbitrary data-pack paths with the same suffix.
        var id = Registries.ITEM.getId(stack.getItem());
        if (id.getNamespace().equals("minecraft")) {
            if (id.getPath().endsWith("_spear")) return Kind.SPEAR;
            if (id.getPath().endsWith("_sword")) return Kind.SWORD;
        }
        return null;
    }

    private static Map<String, Integer> levels(ItemStack stack) {
        if (!stack.hasEnchantments()) return Map.of();
        var levels = new HashMap<String, Integer>();
        for (var entry : stack.getEnchantments().getEnchantmentEntries()) {
            levels.put(entry.getKey().getIdAsString(), entry.getIntValue());
        }
        return levels;
    }

    static List<String> captions(Kind kind, Options options, Map<String, Integer> levels) {
        if (!options.enchantments() || levels.isEmpty()) return List.of();
        var lines = new ArrayList<String>();
        for (String id : options.selected(kind)) {
            int level = levels.getOrDefault(id, 0);
            if (level > 0 && ItemEnchantments.known(id)) lines.add(code(kind, id) + level);
        }
        return List.copyOf(lines);
    }

    /** Local preview data only. No player equipment, world or registry mutation. */
    public static List<ItemStack> sample(Kind main) {
        return List.of(new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.NETHERITE_HELMET),
                new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Items.NETHERITE_LEGGINGS),
                new ItemStack(Items.NETHERITE_BOOTS), new ItemStack(switch (main) {
                    case ARMOR, SWORD -> Items.NETHERITE_SWORD;
                    case BOW -> Items.BOW;
                    case MACE -> Items.MACE;
                    case SPEAR -> Items.NETHERITE_SPEAR;
                }));
    }

    static Map<String, Integer> sampleLevels(Kind kind, int slot, boolean high, Options options) {
        var levels = new HashMap<String, Integer>();
        levels.put("minecraft:unbreaking", high ? (kind == Kind.ARMOR ? 10 : 5) : 3);
        switch (kind) {
            case ARMOR -> {
                levels.put("minecraft:protection", high ? (slot == 3 ? 9 : 10) : 4);
                if (slot == CHEST) levels.put("minecraft:thorns", high ? 8 : 3);
            }
            case BOW -> levels.put("minecraft:power", high ? 8 : 5);
            case MACE -> {
                levels.put("minecraft:density", high ? 7 : 5);
                levels.put("minecraft:wind_burst", 3);
            }
            case SPEAR, SWORD -> {
                if (kind == Kind.SPEAR) levels.put("minecraft:lunge", 3);
                levels.put("minecraft:sharpness", high ? 7 : 5);
            }
        }
        // Old profiles may keep hidden IDs; don't let them consume a preview row.
        var visible = available(kind);
        levels.keySet().retainAll(visible);
        // Demonstrate the most recently added options in the inspector. Only the
        // synthetic fixture has a four-row budget; actual stacks are not capped.
        if (slot == MAIN || slot == CHEST) {
            var selected = options.selected(kind);
            int room = 4;
            for (String id : selected) if (levels.containsKey(id)) room--;
            for (int i = selected.size() - 1; i >= 0 && room > 0; i--) {
                String id = selected.get(i);
                if (!levels.containsKey(id) && visible.contains(id)) {
                    levels.put(id, 1);
                    room--;
                }
            }
        }
        return levels;
    }
}
