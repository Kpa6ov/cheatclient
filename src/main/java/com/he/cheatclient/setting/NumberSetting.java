package com.he.cheatclient.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class NumberSetting extends Setting<Double> {
    public final double min;
    public final double max;
    public final double step;

    public NumberSetting(String name, double defaultValue, double min, double max, double step) {
        super(name, defaultValue);
        this.min = min;
        this.max = max;
        this.step = step;
    }

    @Override
    public void set(Double newValue) {
        double clamped = Math.max(min, Math.min(max, newValue));
        if (step >= 1) {
            clamped = Math.round(clamped);
        } else if (step > 0) {
            clamped = Math.round(clamped / step) * step;
        }
        value = clamped;
    }

    public float ratio() {
        return (float) ((value - min) / (max - min));
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        set(json.getAsDouble());
    }

    @Override
    public String displayValue() {
        return String.format("%.2f", value);
    }
}
