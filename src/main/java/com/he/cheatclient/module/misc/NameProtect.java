package com.he.cheatclient.module.misc;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.TextSetting;

public class NameProtect extends Module {
    public static NameProtect INSTANCE;

    private final TextSetting replacement = add(new TextSetting("Name", "Player"));

    public NameProtect() {
        super("NameProtect", "Replaces your name in rendered entity labels", Category.MISC);
        INSTANCE = this;
    }

    public String protect(String original) {
        if (!isEnabled() || mc.player == null) {
            return original;
        }
        String real = mc.player.getGameProfile().name();
        if (real.isEmpty() || !original.contains(real)) {
            return original;
        }
        return original.replace(real, replacement.get());
    }
}
