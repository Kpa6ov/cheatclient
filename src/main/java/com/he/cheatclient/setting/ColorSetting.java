package com.he.cheatclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class ColorSetting extends Setting<Integer> {
    public ColorSetting(String name, int argb) {
        super(name, argb);
    }

    public int red() {
        return (value >> 16) & 0xFF;
    }

    public int green() {
        return (value >> 8) & 0xFF;
    }

    public int blue() {
        return value & 0xFF;
    }

    public int alpha() {
        return (value >> 24) & 0xFF;
    }

    public void setChannel(int channel, int channelValue) {
        int clamped = Math.max(0, Math.min(255, channelValue));
        value = switch (channel) {
            case 0 -> (value & 0xFF00FFFF) | (clamped << 16);
            case 1 -> (value & 0xFFFF00FF) | (clamped << 8);
            case 2 -> (value & 0xFFFFFF00) | clamped;
            default -> (value & 0x00FFFFFF) | (clamped << 24);
        };
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(String.format("#%08X", value));
    }

    @Override
    public void fromJson(JsonElement json) {
        try {
            value = Integer.parseUnsignedInt(json.getAsString().substring(1), 16);
        } catch (RuntimeException ignored) {
            // keep default colour on malformed config
        }
    }

    @Override
    public String displayValue() {
        return String.format("#%08X", value);
    }
}
