package com.he.cheatclient.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.module.render.PlayerESP;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.he.cheatclient.gui.ItemPanel.*;
import static com.he.cheatclient.gui.ItemPanel.Kind.*;

/** Production captions, UiFont metrics and spacing; no GL, user world or config files. */
public final class ItemPanelCheck {
    private static final Options ALL = new Options(true, true, true, Map.of());

    private ItemPanelCheck() {}

    public static void main(String[] args) throws IOException {
        registry();
        settings();
        captionsAndPreview();
        int cases = 0;
        float old = UiFont.scale();
        try {
            for (int percent = 70; percent <= 150; percent += 5) {
                float scale = percent / 100f;
                UiFont.setScale(scale / 1.5f);
                for (int switches = 0; switches < 8; switches++) {
                    var opts = new Options((switches & 1) != 0, (switches & 2) != 0,
                            (switches & 4) != 0, Map.of());
                    for (int slots = 0; slots < 64; slots++) {
                        checkLayout(slots, switches, opts, scale, false);
                        checkLayout(slots, switches, opts, scale, true);
                        cases += 2;
                    }
                }
            }
        } finally {
            UiFont.setScale(old);
        }
        System.out.println("ItemPanelCheck PASS: 43 vanilla IDs, 5 filters, HTML levels, settings; "
                + cases + " slot/visibility/scale/width combinations");
    }

    private static void registry() throws IOException {
        var all = ItemEnchantments.vanillaIds();
        assert all.size() == 43;
        var support = new HashMap<String, Set<String>>();
        for (String id : all) {
            assert id.startsWith("minecraft:") && !label(id).equals(id);
            var definition = data("enchantment", id);
            support.put(id, items(definition.get("supported_items").getAsString()));
        }
        var categories = Map.of(ARMOR, items("#minecraft:enchantable/armor"),
                SWORD, items("#minecraft:swords"), BOW, Set.of("minecraft:bow"),
                MACE, Set.of("minecraft:mace"), SPEAR, items("#minecraft:spears"));
        var counts = Map.of(ARMOR, 16, SWORD, 10, BOW, 7, MACE, 9, SPEAR, 10);
        for (Kind kind : Kind.values()) {
            List<String> visible = available(kind);
            assert visible.size() == counts.get(kind) && new HashSet<>(visible).size() == visible.size() : visible;
            assert visible.subList(0, defaults(kind).size()).equals(defaults(kind));
            assert visible.containsAll(defaults(kind)) && all.containsAll(visible);
            var codes = new HashSet<String>();
            for (String id : all) {
                boolean applicable = !Collections.disjoint(categories.get(kind), support.get(id));
                assert visible.contains(id) == applicable : kind + ": " + id;
                assert codes.add(code(kind, id)) : "Ambiguous code in " + kind + ": " + id;
            }
            for (int i = 0; i < 1024; i++) assert codes.add(ItemEnchantments.extraCode(i));
            System.out.println(kind + " (" + visible.size() + "): " + visible);
        }
        assert "P".equals(code(ARMOR, "minecraft:protection"));
        assert "P".equals(code(BOW, "minecraft:power"));
        assert !"P".equals(code(BOW, "minecraft:protection"));
        assert !"P".equals(code(ARMOR, "minecraft:power"));
    }

    // Resolve the actual 1.21.11 item tags without a client, world or GL context.
    private static Set<String> items(String id) throws IOException {
        if (!id.startsWith("#")) return Set.of(id);
        var values = new HashSet<String>();
        for (var entry : data("tags/item", id.substring(1)).getAsJsonArray("values")) {
            values.addAll(items(entry.getAsString()));
        }
        return values;
    }

    private static JsonObject data(String folder, String id) throws IOException {
        String path = "/data/minecraft/" + folder + "/" + id.substring("minecraft:".length()) + ".json";
        try (var stream = ItemPanelCheck.class.getResourceAsStream(path)) {
            if (stream == null) throw new AssertionError("Missing 1.21.11 resource: " + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static void settings() {
        var esp = new PlayerESP();
        assert !esp.isEnabled() && !esp.showsItemPanel(null);
        assert esp.settings.get("ItemPanel") == esp.panel && esp.panel.get();
        assert esp.itemHudScale.get() == 100d;
        for (Kind kind : Kind.values()) {
            assert !esp.itemFilter(kind).visible() && !esp.itemFilter(kind).editable();
            assert esp.itemOptions().selected(kind).equals(defaults(kind));
        }
        esp.itemFilter(BOW).set(List.of());
        esp.itemFilter(SWORD).set(List.of("mod:gone", "minecraft:mending", "minecraft:mending"));
        var reload = new PlayerESP();
        for (Kind kind : Kind.values()) reload.itemFilter(kind).fromJson(esp.itemFilter(kind).toJson());
        assert reload.itemOptions().selected(BOW).isEmpty();
        assert reload.itemOptions().selected(SWORD).equals(List.of("mod:gone", "minecraft:mending"));
        assert reload.itemOptions().selected(ARMOR).equals(defaults(ARMOR));
        assert captions(BOW, reload.itemOptions(), Map.of("minecraft:power", 7)).isEmpty();
        assert captions(SWORD, reload.itemOptions(), Map.of("minecraft:mending", 1,
                "mod:gone", 5, "minecraft:sharpness", 99)).equals(List.of("ME1"));
        assert !esp.isEnabled() && !reload.isEnabled();
    }

    private static void captionsAndPreview() {
        Map<String, Integer> all = Map.of("minecraft:sharpness", 7, "minecraft:wind_burst", 3,
                "minecraft:lunge", 128, "minecraft:power", 8, "minecraft:protection", 10,
                "minecraft:unbreaking", 10, "minecraft:thorns", 8, "minecraft:density", 7,
                "minecraft:mending", 2, "mod:power", 255);
        assert captions(ARMOR, ALL, all).equals(List.of("P10", "U10", "T8"));
        assert captions(SWORD, ALL, all).equals(List.of("S7", "U10"));
        assert captions(BOW, ALL, all).equals(List.of("P8", "U10"));
        assert captions(SPEAR, ALL, all).equals(List.of("L128", "S7", "U10"));
        assert captions(MACE, ALL, all).equals(List.of("D7", "W3", "U10"));
        assert captions(ARMOR, ALL, Map.of("minecraft:thorns", 0)).isEmpty();
        assert captions(BOW, ALL, Map.of("minecraft:protection", 4, "mod:power", 8)).isEmpty();
        assert captions(SWORD, ALL, Map.of()).isEmpty();
        assert preview(ARMOR, 1, true).equals(List.of("P10", "U10"));
        assert preview(ARMOR, 2, true).equals(List.of("P10", "U10", "T8"));
        assert preview(ARMOR, 3, true).equals(List.of("P9", "U10"));
        assert preview(ARMOR, 4, false).equals(List.of("P4", "U3"));
        assert preview(SWORD, 5, true).equals(List.of("S7", "U5"));
        assert preview(BOW, 5, false).equals(List.of("P5", "U3"));
        assert preview(MACE, 5, true).equals(List.of("D7", "W3", "U5"));
        assert preview(SPEAR, 5, false).equals(List.of("L3", "S5", "U3"));

        var selection = new ArrayList<>(defaults(SPEAR));
        selection.addAll(List.of("minecraft:density", "minecraft:mending"));
        var custom = new Options(true, true, true, Map.of(SPEAR, selection));
        selection.clear();
        // The example can show four rows; real items must show every selected match.
        assert captions(SPEAR, custom, sampleLevels(SPEAR, 5, true, custom))
                .equals(List.of("L3", "S7", "U5", "ME1"));
        assert captions(SPEAR, custom, all).equals(List.of("L128", "S7", "U10", "D7", "ME2"));
        var legacy = new Options(true, true, true, Map.of(SPEAR, List.of("minecraft:lunge",
                "minecraft:sharpness", "minecraft:unbreaking", "minecraft:mending", "minecraft:density", "mod:gone")));
        var sample = sampleLevels(SPEAR, 5, true, legacy);
        assert captions(SPEAR, legacy, sample).equals(List.of("L3", "S7", "U5", "ME1"));
        assert legacy.selected(SPEAR).size() == 6 && !sample.containsKey("minecraft:density");

    }

    private static List<String> preview(Kind kind, int slot, boolean high) {
        return captions(kind, ALL, sampleLevels(kind, slot, high, ALL));
    }

    private static void checkLayout(int slots, int switches, Options options, float scale, boolean wide) {
        var columns = new ArrayList<Column>();
        for (int i = 0; i < 6; i++) {
            if ((slots & (1 << i)) == 0 || !options.visible(i)) continue;
            List<String> lines = List.of();
            if (options.enchantments() && i != 0) {
                lines = preview(i == 5 ? SPEAR : ARMOR, i, true);
                if (wide && i == 5) lines = List.of("L128", "ME255", "U10");
            }
            // Rendering real ItemStacks requires Fabric; geometry needs no Minecraft bootstrap.
            columns.add(column(null, i, null, lines, scale));
        }
        int expectedSlots = slots & (32 | ((switches & 1) == 0 ? 0 : 30) | ((switches & 2) == 0 ? 0 : 1));
        var layout = arrange(columns, scale);
        int n = Integer.bitCount(expectedSlots);
        assert layout.columns().size() == n;
        if (n == 0) {
            assert layout.width() == 0 && layout.height() == 0;
            return;
        }
        if (!options.enchantments() || (!wide && scale == 1f)) {
            assert layout.width() == Math.round((18 * n - 2) * scale) : layout;
        }
        int rows = 0;
        float right = -Float.MAX_VALUE;
        int previousSlot = -1;
        for (int i = 0; i < n; i++) {
            var col = layout.columns().get(i);
            assert col.slot() > previousSlot && (expectedSlots & 1 << col.slot()) != 0;
            previousSlot = col.slot();
            float x = layout.center(i);
            assert Math.abs(x + layout.center(n - i - 1)) < .001f : layout;
            float left = x - 8 * scale;
            float end = x + 8 * scale;
            rows = Math.max(rows, col.lines().size());
            for (String line : col.lines()) {
                int w = UiFont.OVERHEAD.width(null, line);
                int start = Math.round(x - w / 2f);
                left = Math.min(left, start);
                end = Math.max(end, start + w);
            }
            assert left >= right - .001f : "Overlap at " + scale + ": " + layout;
            right = end;
        }
        assert layout.height() == Math.round((16 + (rows == 0 ? 0 : 2 + 9 * rows)) * scale);
    }
}
