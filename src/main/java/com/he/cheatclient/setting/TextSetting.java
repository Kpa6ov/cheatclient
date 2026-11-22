package com.he.cheatclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class TextSetting extends Setting<String> {
    public TextSetting(String name, String defaultValue) {
        super(name, defaultValue);
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        value = json.getAsString();
    }

    @Override
    public String displayValue() {
        return value;
    }
}
