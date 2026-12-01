package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;

/**
 * Removes blindness, darkness and nausea from the player's own screen. Pure client
 * side: the server still applies them, this only stops them from being rendered.
 */
public class NoBlind extends Module {
    private static NoBlind INSTANCE;

    public NoBlind() {
        super("NoBlind", "Ignores blindness, darkness and nausea", Category.RENDER);
        INSTANCE = this;
    }

    public static boolean active() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }
}
