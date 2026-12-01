package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.TextSetting;

/** Adds a fixed prefix and suffix to every outgoing chat message. */
public class ChatPrefix extends Module {
    /** Vanilla rejects chat packets longer than this. */
    private static final int MAX_LENGTH = 256;

    private static ChatPrefix INSTANCE;

    private final TextSetting prefix = add(new TextSetting("Prefix", ""));
    private final TextSetting suffix = add(new TextSetting("Suffix", ""));

    public ChatPrefix() {
        super("ChatPrefix", "Adds a prefix and suffix to outgoing chat", Category.MISC);
        INSTANCE = this;
    }

    /**
     * Called from the network handler right before the packet is built.
     * Commands are left alone so server commands keep working.
     */
    public static String apply(String message) {
        ChatPrefix module = INSTANCE;
        if (module == null || !module.isEnabled() || message == null
                || message.isEmpty() || message.startsWith("/")) {
            return message;
        }

        String prefix = module.prefix.get();
        String suffix = module.suffix.get();
        if (prefix.isEmpty() && suffix.isEmpty()) {
            return message;
        }

        String result = prefix + message + suffix;
        return result.length() <= MAX_LENGTH ? result : result.substring(0, MAX_LENGTH);
    }
}
