package com.he.cheatclient.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.List;

public class StringListSetting extends Setting<List<String>> {
    private boolean editable = true;

    public StringListSetting(String name, List<String> defaultValues) {
        super(name, List.copyOf(defaultValues));
    }

    /** False for lists that have their own validated editor, such as Multiacc names. */
    public StringListSetting editable(boolean value) {
        editable = value;
        return this;
    }

    public boolean editable() {
        return editable;
    }

    @Override
    public void set(List<String> newValue) {
        value = List.copyOf(newValue);
    }

    @Override
    public JsonElement toJson() {
        JsonArray array = new JsonArray();
        value.forEach(array::add);
        return array;
    }

    @Override
    public void fromJson(JsonElement json) {
        List<String> loaded = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray()) {
            loaded.add(element.getAsString());
        }
        value = List.copyOf(loaded);
    }

    @Override
    public String displayValue() {
        return value.size() + " entries";
    }
}
