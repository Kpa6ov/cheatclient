package com.he.cheatclient.setting;

import com.google.gson.JsonElement;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** The original key is also the migration boundary: a legacy string becomes a list on save. */
public final class SpearItemsSetting extends StringListSetting {
    public SpearItemsSetting() {
        super("Item", List.of("minecraft:golden_carrot"));
    }

    private static String canonical(String text) {
        if (text == null || text.isBlank()) return null;
        Identifier id = Identifier.tryParse(text.trim().toLowerCase(Locale.ROOT));
        return id == null || id.getPath().isEmpty() || id.equals(Identifier.ofVanilla("air")) ? null : id.toString();
    }

    @Override public void set(List<String> values) {
        var unique = new LinkedHashSet<String>();
        if (values != null) for (String value : values) {
            String id = canonical(value);
            if (id != null) unique.add(id);
        }
        super.set(List.copyOf(unique));
    }

    @Override public void fromJson(JsonElement json) {
        var loaded = new ArrayList<String>();
        if (json != null && json.isJsonArray()) {
            for (var entry : json.getAsJsonArray()) addString(loaded, entry);
        } else {
            addString(loaded, json);
        }
        set(loaded);
    }

    private static void addString(List<String> loaded, JsonElement entry) {
        if (entry != null && entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString())
            loaded.add(entry.getAsString());
    }

    public void toggle(String id) {
        String key = canonical(id);
        if (key == null) return;
        var copy = new ArrayList<>(get());
        if (!copy.remove(key)) copy.add(key);
        set(copy);
    }
}
