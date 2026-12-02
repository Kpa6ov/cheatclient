package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.AutoReconnect;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * A countdown button next to "back to server list" on the disconnect screen.
 * It shows the seconds left before the next attempt and switches AutoReconnect
 * off when pressed — the moment you decide you do not want to go back in.
 */
public final class AutoReconnectButton {
    private static final int W = 150;
    private static final int H = 20;

    private AutoReconnectButton() {
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof DisconnectedScreen) || CheatClient.MODULES == null) {
                return;
            }
            AutoReconnect module = CheatClient.MODULES.get(AutoReconnect.class);
            if (module == null) {
                return;
            }

            // Anchored under the vanilla "back to server list" button: this screen lays
            // its widgets out per version, so its own coordinates are used.
            int x = width / 2 - W / 2;
            int y = height - 52;
            for (net.minecraft.client.gui.Element element : screen.children()) {
                if (element instanceof ButtonWidget existing) {
                    x = existing.getX() + (existing.getWidth() - W) / 2;
                    y = existing.getY() + existing.getHeight() + 6;
                    break;
                }
            }
            x = Math.max(4, Math.min(x, width - W - 4));
            y = Math.max(4, Math.min(y, height - H - 4));
            ButtonWidget[] holder = new ButtonWidget[1];
            ButtonWidget button = ButtonWidget.builder(label(module), widget -> {
                if (module.isEnabled()) {
                    module.setEnabled(false);
                } else {
                    module.setEnabled(true);
                }
                widget.setMessage(label(module));
                if (CheatClient.CONFIG != null) {
                    CheatClient.CONFIG.save();
                }
            }).dimensions(x, y, W, H).build();
            holder[0] = button;
            ((com.he.cheatclient.mixin.ScreenAccessor) screen).cheatclient$addDrawableChild(button);

            ButtonWidget reconnect = ButtonWidget.builder(Text.literal("Переподключиться"), widget ->
                    module.reconnectNow()).dimensions(x, y + H + 6, W, H).build();
            ((com.he.cheatclient.mixin.ScreenAccessor) screen).cheatclient$addDrawableChild(reconnect);

            ScreenEvents.afterTick(screen).register(ignored -> {
                if (holder[0] != null) {
                    holder[0].setMessage(label(module));
                }
            });
        });
    }

    private static Text label(AutoReconnect module) {
        if (!module.isEnabled()) {
            return Text.literal("AutoReconnect: выкл");
        }
        int seconds = module.countdownSeconds();
        if (seconds < 0) {
            return Text.literal("AutoReconnect: вкл");
        }
        return Text.literal("AutoReconnect: " + seconds + "s");
    }
}
