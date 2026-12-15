package com.he.cheatclient.gui;

import com.he.cheatclient.gui.ItemPanel.Kind;
import net.minecraft.client.MinecraftClient;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;

import java.lang.ref.WeakReference;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.he.cheatclient.gui.ItemPanel.Kind.*;

/** Offline labels for 1.21.11, plus data-pack entries from the already loaded client world. */
final class ItemEnchantments {
    private record Entry(String code, String label, Set<Kind> kinds) {}
    private record Catalog(Map<String, Entry> entries, Map<Kind, List<String>> available) {}
    private static final Map<String, Entry> VANILLA = new LinkedHashMap<>();
    private static final Catalog MENU;
    private static WeakReference<Object> lastWorld = new WeakReference<>(null);
    private static WeakReference<Registry<Enchantment>> lastRegistry = new WeakReference<>(null);
    private static Catalog loaded;

    // 1.21.11 supported_items intersected with each category, not primary_items
    // (enchanting table only). ItemPanelCheck verifies this against the bundled data.
    static {
        add("protection", "PR", "Защита", ARMOR);
        add("unbreaking", "U", "Прочность", ARMOR, SWORD, BOW, MACE, SPEAR);
        add("thorns", "T", "Шипы", ARMOR);
        add("sharpness", "S", "Острота", SWORD, SPEAR);
        add("power", "PW", "Сила", BOW);
        add("density", "D", "Плотность", MACE);
        add("wind_burst", "W", "Заряд ветра", MACE);
        add("lunge", "L", "Рывок", SPEAR);
        add("aqua_affinity", "AA", "Подводник", ARMOR);
        add("bane_of_arthropods", "BA", "Бич членистоногих", SWORD, MACE, SPEAR);
        add("binding_curse", "BC", "Проклятие несъёмности", ARMOR);
        add("blast_protection", "BP", "Взрывоустойчивость", ARMOR);
        add("breach", "BR", "Пробитие", MACE);
        add("channeling", "CH", "Громовержец");
        add("depth_strider", "DS", "Подводная ходьба", ARMOR);
        add("efficiency", "EF", "Эффективность");
        add("feather_falling", "FF", "Невесомость", ARMOR);
        add("fire_aspect", "FA", "Заговор огня", SWORD, MACE, SPEAR);
        add("fire_protection", "FP", "Огнеупорность", ARMOR);
        add("flame", "FL", "Воспламенение", BOW);
        add("fortune", "FO", "Удача");
        add("frost_walker", "FW", "Ледоход", ARMOR);
        add("impaling", "IM", "Пронзатель");
        add("infinity", "IN", "Бесконечность", BOW);
        add("knockback", "KB", "Отдача", SWORD, SPEAR);
        add("looting", "LT", "Добыча", SWORD, SPEAR);
        add("loyalty", "LO", "Верность");
        add("luck_of_the_sea", "LS", "Везучий рыбак");
        add("lure", "LU", "Приманка");
        add("mending", "ME", "Починка", ARMOR, SWORD, BOW, MACE, SPEAR);
        add("multishot", "MS", "Тройной выстрел");
        add("piercing", "PI", "Пронзающая стрела");
        add("projectile_protection", "PP", "Защита от снарядов", ARMOR);
        add("punch", "PU", "Откидывание", BOW);
        add("quick_charge", "QC", "Быстрая перезарядка");
        add("respiration", "RE", "Подводное дыхание", ARMOR);
        add("riptide", "RI", "Тягун");
        add("silk_touch", "ST", "Шёлковое касание");
        add("smite", "SM", "Небесная кара", SWORD, MACE, SPEAR);
        add("soul_speed", "SS", "Скорость души", ARMOR);
        add("sweeping_edge", "SE", "Разящий клинок", SWORD);
        add("swift_sneak", "SW", "Проворство", ARMOR);
        add("vanishing_curse", "VC", "Проклятие утраты", ARMOR, SWORD, BOW, MACE, SPEAR);
        MENU = snapshot(VANILLA);
    }

    private ItemEnchantments() {}

    private static void add(String path, String code, String label, Kind... kinds) {
        VANILLA.put("minecraft:" + path, new Entry(code, label, Set.of(kinds)));
    }

    static Set<String> vanillaIds() {
        return MENU.entries().keySet();
    }

    static List<String> available(Kind kind) {
        return current().available().get(kind);
    }

    private static Catalog snapshot(Map<String, Entry> entries) {
        var choices = new EnumMap<Kind, List<String>>(Kind.class);
        for (Kind kind : Kind.values()) {
            var ids = new LinkedHashSet<>(ItemPanel.defaults(kind));
            ids.addAll(VANILLA.keySet());
            ids.addAll(entries.keySet());
            ids.removeIf(id -> !entries.containsKey(id) || !entries.get(id).kinds().contains(kind));
            choices.put(kind, List.copyOf(ids));
        }
        return new Catalog(Map.copyOf(entries), Map.copyOf(choices));
    }

    static String code(ItemPanel.Kind kind, String id) {
        if ((kind == ItemPanel.Kind.BOW && id.equals("minecraft:power"))
                || (kind == ItemPanel.Kind.ARMOR && id.equals("minecraft:protection"))) return "P";
        Entry entry = lookup(id);
        return entry == null ? "?" : entry.code();
    }

    static String label(String id) {
        Entry entry = lookup(id);
        return entry == null ? id : entry.label();
    }

    static boolean known(String id) {
        return lookup(id) != null;
    }

    private static Entry lookup(String id) {
        Entry entry = VANILLA.get(id);
        return entry != null ? entry : current().entries().get(id);
    }

    private static Catalog current() {
        var mc = MinecraftClient.getInstance();
        var world = mc == null ? null : mc.world;
        var registry = world == null ? null : world.getRegistryManager().getOptional(RegistryKeys.ENCHANTMENT).orElse(null);
        return catalog(world, registry);
    }

    // Only string metadata and enum sets survive the scan, never the world or its entries.
    private static Catalog catalog(Object world, Registry<Enchantment> registry) {
        if (world == null || registry == null) {
            loaded = null;
            return MENU;
        }
        if (loaded != null && world == lastWorld.get() && registry == lastRegistry.get()) return loaded;

        var entries = new LinkedHashMap<String, Entry>();
        int extra = 0;
        for (Identifier id : registry.getIds().stream().sorted().toList()) {
            var enchantment = registry.get(id);
            if (enchantment == null) continue;
            var key = id.toString();
            var vanilla = VANILLA.get(key);
            // Assign XA..XZ, XAA... over all additional IDs *before* filtering.
            String code = vanilla == null ? extraCode(extra++) : vanilla.code();
            String name = vanilla == null ? enchantment.description().getString() : vanilla.label();
            entries.put(key, new Entry(code, name.isBlank() ? key : name, compatible(enchantment)));
        }
        loaded = snapshot(entries);
        lastWorld = new WeakReference<>(world);
        lastRegistry = new WeakReference<>(registry);
        return loaded;
    }

    private static Set<Kind> compatible(Enchantment enchantment) {
        var kinds = EnumSet.noneOf(Kind.class);
        // Iterate the resolved supported_items (direct entries or tags), so even a
        // single material or armor slot is enough. Never infer from an ID or label.
        for (var item : enchantment.getApplicableItems()) {
            if (item.value() == Items.BOW) kinds.add(BOW);
            if (item.value() == Items.MACE) kinds.add(MACE);
            if (item.isIn(ItemTags.SWORDS)) kinds.add(SWORD);
            if (item.isIn(ItemTags.SPEARS)) kinds.add(SPEAR);
            if (item.isIn(ItemTags.ARMOR_ENCHANTABLE) || item.isIn(ItemTags.HEAD_ARMOR)
                    || item.isIn(ItemTags.CHEST_ARMOR) || item.isIn(ItemTags.LEG_ARMOR)
                    || item.isIn(ItemTags.FOOT_ARMOR)) kinds.add(ARMOR);
        }
        return Set.copyOf(kinds);
    }

    static String extraCode(int index) {
        var suffix = new StringBuilder();
        do {
            suffix.append((char) ('A' + index % 26));
            index = index / 26 - 1;
        } while (index >= 0);
        return "X" + suffix.reverse();
    }
}
