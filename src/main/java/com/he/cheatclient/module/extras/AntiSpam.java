package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;

import java.util.HashMap;
import java.util.Map;

/**
 * Counts repeated chat lines instead of hiding them: the first line stays as is, then
 * the same line is rewritten to "text (1)", "text (2)" ... so the history keeps one
 * entry instead of a wall of copies.
 */
public class AntiSpam extends Module {
    private static AntiSpam INSTANCE;

    private final NumberSetting window = add(new NumberSetting("Window", 5, 1, 60, 1));
    private final Map<String, Counter> counters = new HashMap<>();

    public AntiSpam() {
        super("AntiSpam", "Считает повторы в чате вместо скрытия", Category.MISC);
        INSTANCE = this;
    }

    /**
     * @return 0 for the first line (show as is), or the repeat index (1, 2, ...) that
     *         the caller should append to the previous line, or -1 when disabled
     */
    public static int repeatIndex(String text) {
        AntiSpam module = INSTANCE;
        if (module == null || !module.isEnabled() || text == null || text.isBlank()) {
            return -1;
        }
        long now = System.currentTimeMillis();
        long windowMs = module.window.get().longValue() * 1000L;
        module.prune(now, windowMs);

        Counter counter = module.counters.get(text);
        if (counter == null || now - counter.last > windowMs) {
            module.counters.put(text, new Counter(1, now));
            return 0;
        }
        counter.count++;
        counter.last = now;
        return counter.count - 1;
    }

    /** Strips a trailing " (n)" added by a previous rewrite. */
    public static String baseText(String text) {
        int index = text.lastIndexOf(" (");
        if (index > 0 && text.endsWith(")")) {
            String tail = text.substring(index + 2, text.length() - 1);
            if (!tail.isEmpty() && tail.chars().allMatch(Character::isDigit)) {
                return text.substring(0, index);
            }
        }
        return text;
    }

    private void prune(long now, long windowMs) {
        if (counters.size() < 64) {
            return;
        }
        counters.entrySet().removeIf(entry -> now - entry.getValue().last > windowMs);
    }

    @Override
    public void onEnable() {
        counters.clear();
    }

    @Override
    public void onDisable() {
        counters.clear();
    }

    private static final class Counter {
        private int count;
        private long last;

        private Counter(int count, long last) {
            this.count = count;
            this.last = last;
        }
    }
}
