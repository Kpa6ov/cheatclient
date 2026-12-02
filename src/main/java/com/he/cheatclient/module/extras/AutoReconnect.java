package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.CookieStorage;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

import java.util.Collections;

/** Rejoins the last server after a kick or connection loss. */
public class AutoReconnect extends Module {
    private static boolean suppressed;

    private final NumberSetting delay = add(new NumberSetting("Delay", 3, 1, 30, 1));
    private final NumberSetting attempts = add(new NumberSetting("Attempts", 3, 0, 10, 1));

    private final TimerUtil timer = new TimerUtil();

    private ServerInfo lastServer;
    private boolean waiting;
    private int tries;
    private long waitStartMs;

    public AutoReconnect() {
        super("AutoReconnect", "Reconnects to the last server", Category.MISC);
    }

    /** Connects right now, without waiting for the countdown. */
    public void reconnectNow() {
        if (lastServer == null) {
            return;
        }
        waiting = false;
        tries = 0;
        ConnectScreen.connect(null, mc, ServerAddress.parse(lastServer.address), lastServer, false,
                new CookieStorage(Collections.emptyMap(), Collections.emptyMap(), false));
    }

    /** Seconds until the next attempt, or -1 when nothing is pending. */
    public int countdownSeconds() {
        if (!isEnabled() || !waiting) {
            return -1;
        }
        long remaining = delay.get().longValue() * 1000L - (System.currentTimeMillis() - waitStartMs);
        return (int) Math.max(0L, Math.ceil(remaining / 1000.0));
    }

    @Override
    public void onDisable() {
        waiting = false;
    }

    /** AutoLog must not be undone by AutoReconnect on the next tick. */
    public static void suppressNext() {
        suppressed = true;
    }

    @Override
    public void onEnable() {
        waiting = false;
        tries = 0;
        suppressed = false;
    }

    @Override
    public void onTick() {
        ServerInfo current = mc.getCurrentServerEntry();
        if (current != null && !current.isLocal() && !current.isRealm()) {
            lastServer = current;
        }

        if (mc.player != null) {
            waiting = false;
            tries = 0;
            suppressed = false;
            return;
        }
        if (suppressed) {
            if (!(mc.currentScreen instanceof DisconnectedScreen)) {
                suppressed = false;
            }
            return;
        }
        if (!(mc.currentScreen instanceof DisconnectedScreen)) {
            waiting = false;
            return;
        }

        int limit = attempts.get().intValue();
        if (limit > 0 && tries >= limit) {
            return;
        }
        if (lastServer == null) {
            return;
        }
        if (!waiting) {
            waiting = true;
            timer.reset();
            waitStartMs = System.currentTimeMillis();
            return;
        }
        if (!timer.hasElapsed(delay.get().longValue() * 1000L)) {
            return;
        }

        waiting = false;
        tries++;
        // Parent null keeps failed attempts from stacking: each retry would otherwise
        // open a DisconnectedScreen whose "back" button leads to the previous one.
        ConnectScreen.connect(null, mc,
                ServerAddress.parse(lastServer.address), lastServer, false,
                new CookieStorage(Collections.emptyMap(), Collections.emptyMap(), false));
    }
}
