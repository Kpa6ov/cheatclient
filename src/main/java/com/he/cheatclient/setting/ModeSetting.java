package com.he.cheatclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Arrays;

public class ModeSetting extends Setting<String> {
    private final String[] modes;

    public ModeSetting(String name, String defaultValue, String... modes) {
        super(name, defaultValue);
        this.modes = modes;
    }

    public String[] modes() {
        return modes;
    }

    public int index() {
        return Math.max(0, Arrays.asList(modes).indexOf(value));
    }

    public boolean is(String mode) {
        return value.equalsIgnoreCase(mode);
    }

    public void cycle() {
        value = modes[(index() + 1) % modes.length];
    }

    @Override
    public void set(String newValue) {
        if (Arrays.asList(modes).contains(newValue)) {
            value = newValue;
        }
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        String loaded = json.getAsString();
        if (Arrays.asList(modes).contains(loaded)) {
            value = loaded;
        }
    }

    @Override
    public String displayValue() {
        return value;
    }
}
