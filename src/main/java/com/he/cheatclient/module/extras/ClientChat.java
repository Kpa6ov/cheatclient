package com.he.cheatclient.module.extras;

import com.he.cheatclient.gui.ClientChatNotifications;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.relay.ClientChatPresence;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.relay.RelayClient;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.TextSetting;
import org.lwjgl.glfw.GLFW;

/** Client-only chat and room settings; never forwards text to the Minecraft chat. */
public class ClientChat extends Module {
    public final TextSetting host = add(new TextSetting("Host", "31.76.8.160"));
    public final TextSetting port = add(new TextSetting("Port", "8443"));
    public final TextSetting room = add(new TextSetting("Room", "cheatclient"));
    public final TextSetting key = add(new TextSetting("Key",
            "9238ffaf31479b5b8e583ae63009617d"));
    public final TextSetting nick = add(new TextSetting("Nick", ""));
    public final KeybindSetting openKey = add(new KeybindSetting("Open Key", GLFW.GLFW_KEY_F7));

    public final TextSetting messageStyle = add(new TextSetting("Message Style", ""));
    public final BoolSetting showServer = add(new BoolSetting("Share Server", false));
    public final ModeSetting soundMode = add(new ModeSetting("Message Sound", "Minecraft", "Minecraft", "Custom", "Off"));
    public final NumberSetting soundVolume = add(new NumberSetting("Message Volume", 65, 0, 100, 1));
    public final TextSetting soundFile = add(new TextSetting("Sound File", ""));
    private long notificationGeneration;
    // This immutable comparison snapshot contains the key and must never be logged.
    private java.util.List<String> boundSettings;

    public ClientChat() {
        super("ClientChat", "Chat with other client users and see which server they are on",
                Category.MISC);
        messageStyle.visibleWhen(() -> false);
    }

    @Override
    public void onEnable() {
        bindConfiguredRelay();
    }

    private java.util.List<String> configuredRelay() {
        return java.util.List.of(host.get(), port.get(), room.get(), key.get(), selfNick(), selfUuid());
    }

    /** The chat header and ClickGUI share one persisted opt-in. Never reconnect just to announce it. */
    public void setShareServer(boolean value) {
        showServer.set(value);
        if (!currentRelaySettings()) return;
        ClientChatPresence.setVisible(value);
        ClientChatPresence.tick();
        RelayClient.INSTANCE.tick();
    }

    public boolean currentRelaySettings() {
        return isEnabled() && boundSettings != null && boundSettings.equals(configuredRelay());
    }

    private void bindConfiguredRelay() {
        var config = configuredRelay();
        boundSettings = config;
        final long generation = ++notificationGeneration;
        ClientChatPresence.setVisible(showServer.get());
        RelayClient.INSTANCE.setIncomingListener(line -> mc.execute(() -> {
            if (generation == notificationGeneration && currentRelaySettings()) {
                ClientChatNotifications.incoming(this, line);
            }
        }));
        RelayClient.INSTANCE.connect(config.get(0), config.get(1), config.get(2), config.get(3),
                config.get(4), config.get(5));
    }

    @Override
    public void onDisable() {
        ++notificationGeneration;
        boundSettings = null;
        ClientChatPresence.setVisible(false);
        RelayClient.INSTANCE.setIncomingListener(null);
        RelayClient.INSTANCE.disconnect();
        ClientChatNotifications.stop();
    }

    @Override
    public void onTick() {
        if (!currentRelaySettings()) {
            if (boundSettings != null && (!boundSettings.get(0).equals(host.get())
                    || !boundSettings.get(1).equals(port.get()))) {
                // A new destination must not automatically receive the old relay key.
                // Change settings first, then explicitly enable ClientChat again.
                setEnabled(false);
                return;
            }
            ClientChatNotifications.stop();
            bindConfiguredRelay();
        }
        RelayClient.INSTANCE.tick();
    }

    public String selfNick() {
        if (!nick.get().isBlank()) {
            return nick.get().trim();
        }
        return mc.getSession() == null ? "player" : mc.getSession().getUsername();
    }

    public String selfUuid() {
        if (mc.getSession() == null || mc.getSession().getUuidOrNull() == null) {
            return "";
        }
        return mc.getSession().getUuidOrNull().toString();
    }
}
