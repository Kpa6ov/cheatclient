package com.he.cheatclient.module.combat;

import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import com.he.cheatclient.setting.SpearItemsSetting;

import java.util.List;

public final class SpearItemsCheck {
    private static void expect(SpearItemsSetting s, String... ids) {
        if (!s.get().equals(List.of(ids))) throw new AssertionError(s.get());
        var copy = new SpearItemsSetting();
        copy.fromJson(s.toJson());
        if (!copy.get().equals(s.get()) || !s.toJson().isJsonArray()) throw new AssertionError("round trip");
    }

    public static void main(String[] args) {
        var s = new SpearItemsSetting();
        expect(s, "minecraft:golden_carrot");
        s.fromJson(JsonParser.parseString("\" golden_apple \""));
        expect(s, "minecraft:golden_apple");
        s.fromJson(JsonParser.parseString("[\"diamond\",\"minecraft:diamond\",\"bad id\",null,{},9,\"mod:missing\"]"));
        expect(s, "minecraft:diamond", "mod:missing");
        s.toggle("diamond");
        expect(s, "mod:missing");
        s.toggle("mod:missing");
        expect(s);
        s.toggle("  GOLDEN_APPLE");
        expect(s, "minecraft:golden_apple");
        for (String invalid : List.of("[]", "{}", "true", "3", "\"\"", "\" \"", "\"bad*id\"", "\"air\"")) {
            s.fromJson(JsonParser.parseString(invalid));
            expect(s);
        }
        s.fromJson(JsonNull.INSTANCE);
        expect(s);
        s.fromJson(null);
        expect(s);
        System.out.println("SpearItemsCheck PASS: defaults, legacy, arrays, invalids, empty, canonical IDs, round trips");
    }
}
