package com.he.cheatclient.setting;

import com.google.gson.JsonElement;

import java.util.function.BooleanSupplier;

public abstract class Setting<T> {
    public final String name;
    protected T value;
    private BooleanSupplier visibleWhen = () -> true;

    protected Setting(String name, T defaultValue) {
        this.name = name;
        this.value = defaultValue;
    }

    /** GUI-only visibility; the value is still saved and loaded. */
    public Setting<T> visibleWhen(BooleanSupplier condition) {
        this.visibleWhen = condition == null ? () -> true : condition;
        return this;
    }

    public boolean visible() {
        return visibleWhen.getAsBoolean();
    }

    public T get() {
        return value;
    }

    public void set(T value) {
        this.value = value;
    }

    public abstract JsonElement toJson();

    public abstract void fromJson(JsonElement json);

    public abstract String displayValue();
}
