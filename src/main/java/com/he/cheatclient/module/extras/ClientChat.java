package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.relay.RelayClient;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.TextSetting;
import org.lwjgl.glfw.GLFW;

/**
 * Friends-only chat over the existing relay. The relay fans out binary frames
 * inside a room, so the chat is one more room; the emote mods never see it.
 */
public class ClientChat extends Module {
    public final TextSetting host = add(new TextSetting("Host", "31.76.8.160"));
    public final TextSetting port = add(new TextSetting("Port", "8443"));
    public final TextSetting room = add(new TextSetting("Room", "cheatclient"));
    public final TextSetting key = add(new TextSetting("Key",
            "9238ffaf31479b5b8e583ae63009617d"));
    public final TextSetting nick = add(new TextSetting("Nick", ""));
    public final KeybindSetting openKey = add(new KeybindSetting("Open Key", GLFW.GLFW_KEY_F7));

    public ClientChat() {
        super("ClientChat", "Chat with other client users and see which server they are on",
                Category.MISC);
    }

    @Override
    public void onEnable() {
        RelayClient.INSTANCE.connect(host.get(), port.get(), room.get(), key.get(),
                selfNick(), selfUuid());
    }

    @Override
    public void onDisable() {
        RelayClient.INSTANCE.disconnect();
    }

    @Override
    public void onTick() {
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
