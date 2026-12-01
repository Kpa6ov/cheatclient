package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;

import java.util.HashMap;
import java.util.Map;

/** Hides identical chat lines that keep repeating inside a short window. */
public class AntiSpam extends Module {
    private static AntiSpam INSTANCE;

    private final NumberSetting window = add(new NumberSetting("Window", 5, 1, 60, 1));
    private final Map<String, Long> seen = new HashMap<>();

    public AntiSpam() {
        super("AntiSpam", "Hides repeating identical chat lines", Category.MISC);
        INSTANCE = this;
    }

    /** @return true when the same text was already shown inside the configured window */
    public static boolean shouldHide(String text) {
        AntiSpam module = INSTANCE;
        if (module == null || !module.isEnabled() || text == null || text.isBlank()) {
            return false;
        }

        long now = System.currentTimeMillis();
        long windowMs = module.window.get().longValue() * 1000L;
        module.prune(now, windowMs);

        Long previous = module.seen.put(text, now);
        return previous != null && now - previous <= windowMs;
    }

    private void prune(long now, long windowMs) {
        if (seen.size() < 64) {
            return;
        }
        seen.entrySet().removeIf(entry -> now - entry.getValue() > windowMs);
    }

    @Override
    public void onEnable() {
        seen.clear();
    }

    @Override
    public void onDisable() {
        seen.clear();
    }
}
