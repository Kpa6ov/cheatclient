package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.render.PlayerESP;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.MinecraftClient;

/** A ClickGUI-only row, never registered as a persisted module setting. */
final class OverheadSettingsLink extends TextSetting {
    OverheadSettingsLink() {
        super("Оформление HUD", "Открыть ›");
    }

    static boolean open(MinecraftClient client) {
        if (client == null || CheatClient.MODULES == null) return false;
        PlayerESP esp = CheatClient.MODULES.get(PlayerESP.class);
        Nametags names = CheatClient.MODULES.get(Nametags.class);
        if (esp == null || names == null) return false;
        client.setScreen(new OverheadSettingsScreen(client.currentScreen, esp, names));
        return true;
    }
}
