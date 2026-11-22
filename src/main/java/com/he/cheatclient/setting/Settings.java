package com.he.cheatclient.setting;

import java.util.ArrayList;
import java.util.List;

public final class Settings {
    private final List<Setting<?>> entries = new ArrayList<>();

    public <S extends Setting<?>> S add(S setting) {
        entries.add(setting);
        return setting;
    }

    public List<Setting<?>> all() {
        return entries;
    }

    public Setting<?> get(String name) {
        for (Setting<?> setting : entries) {
            if (setting.name.equals(name)) {
                return setting;
            }
        }
        return null;
    }
}
