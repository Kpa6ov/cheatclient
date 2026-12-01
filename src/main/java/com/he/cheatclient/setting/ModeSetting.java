package com.he.cheatclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Arrays;

public class ModeSetting extends Setting<String> {
    private String[] modes;

    public ModeSetting(String name, String defaultValue, String... modes) {
        super(name, defaultValue);
        this.modes = modes;
    }

    public String[] modes() {
        return modes;
    }

    /** Replaces the list for dynamic settings such as the profile selector. */
    public void setModes(String... newModes) {
        if (newModes == null || newModes.length == 0) {
            return;
        }
        modes = newModes;
        if (Arrays.asList(modes).indexOf(value) < 0) {
            value = modes[0];
        }
    }

    public int index() {
        return Math.max(0, Arrays.asList(modes).indexOf(value));
    }

    public boolean is(String mode) {
        return value.equalsIgnoreCase(mode);
    }

    public void cycle() {
        if (modes.length == 0) {
            return;
        }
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
