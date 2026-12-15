package com.he.cheatclient.config;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.extras.ClientChat;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.glfw.GLFW;

/** Exercises production JSON with an explicitly disabled chat and no game, network or audio. */
public final class ClientChatSettingsCheck {
    private static ClientChat fresh() {
        var manager = new ModuleManager();
        CheatClient.MODULES = manager;
        var chat = new ClientChat();
        manager.all().add(chat);
        return chat;
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Path sandbox = Files.createTempDirectory("client-chat-settings-check-");
        Path config = sandbox.resolve("cheatclient.json");
        try {
            Files.writeString(config, """
                    {"hudDefaultsOff":true,"modules":{"ClientChat":{"enabled":false,
                        "settings":{"Host":"localhost","Port":"8443","Room":"legacy-public",
                         "Key":"synthetic-only","Nick":"Пример","Open Key":296}
                    }}}
                    """);
            var first = fresh();
            var store = new ConfigManager(sandbox);
            store.load();
            require(!first.isEnabled() && !first.currentRelaySettings(), "Legacy migration must not connect");
            require(!first.showServer.get(), "Address sharing is opt-in");
            require(first.messageStyle.get().isEmpty() && !first.messageStyle.visible(), "Default style");
            require(first.soundMode.get().equals("Minecraft") && first.soundFile.get().isEmpty(), "Default sound");
            require(first.nick.get().equals("Пример") && first.room.get().equals("legacy-public"), "Legacy settings");
            first.messageStyle.set("&a&l");
            first.soundMode.set("Custom");
            first.soundVolume.set(38d);
            first.soundFile.set("synthetic.ogg");
            first.openKey.set(GLFW.GLFW_KEY_F9);
            store.save();
            var reloaded = fresh();
            new ConfigManager(sandbox).load();
            require(!reloaded.isEnabled(), "Restart must respect disabled state");
            require(reloaded.messageStyle.get().equals("&a&l"), "Canonical style round trip");
            require(reloaded.soundMode.get().equals("Custom") && reloaded.soundVolume.get() == 38d
                    && reloaded.soundFile.get().equals("synthetic.ogg"), "Audio choices round trip");
            require(reloaded.openKey.get() == GLFW.GLFW_KEY_F9 && !reloaded.showServer.get(),
                    "Key and address privacy round trip");
            reloaded.setShareServer(true);
            require(reloaded.showServer.get() && !reloaded.isEnabled(), "Chat opt-in must not enable the module");
            new ConfigManager(sandbox).save();
            var optedIn = fresh();
            new ConfigManager(sandbox).load();
            require(optedIn.showServer.get() && !optedIn.isEnabled(), "Chat opt-in survives a restart");
            optedIn.showServer.toggle(); // Existing ClickGUI action on the same setting.
            new ConfigManager(sandbox).save();
            var optedOut = fresh();
            new ConfigManager(sandbox).load();
            require(!optedOut.showServer.get() && !optedOut.isEnabled(), "ClickGUI opt-out survives a restart");
            var endpointGuard = new ClientChat() {
                @Override public String selfNick() { return "Tester"; }
                @Override public String selfUuid() { return "fixture"; }
                @Override public void onEnable() { /* No network or audio in this check. */ }
                @Override public void onDisable() { /* No network or audio in this check. */ }
            };
            var savedEndpoint = ClientChat.class.getDeclaredField("boundSettings");
            savedEndpoint.setAccessible(true);
            endpointGuard.host.set("original.example");
            endpointGuard.port.set("8443");
            endpointGuard.key.set("synthetic-key");
            savedEndpoint.set(endpointGuard, java.util.List.of("original.example", "8443", "test",
                    "synthetic-key", "Tester", "fixture"));
            endpointGuard.setEnabled(true);
            endpointGuard.host.set("changed.example");
            endpointGuard.onTick();
            require(!endpointGuard.isEnabled(), "Changing endpoint must not reuse the existing relay key");
            System.out.println("ClientChatSettingsCheck PASS: legacy defaults, private opt-in, restart persistence and endpoint guard");
        } finally {
            CheatClient.MODULES = null;
            Files.deleteIfExists(config);
            Files.deleteIfExists(sandbox);
        }
    }
}
