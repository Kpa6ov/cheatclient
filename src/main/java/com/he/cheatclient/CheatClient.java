package com.he.cheatclient;

import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.config.ConfigManager;
import com.he.cheatclient.config.ProfileService;
import com.he.cheatclient.event.EventBus;
import com.he.cheatclient.gui.HudRenderer;
import com.he.cheatclient.module.ModuleManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CheatClient implements ClientModInitializer {
    public static final String MOD_ID = "cheatclient";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final EventBus EVENTS = new EventBus();

    public static ModuleManager MODULES;
    public static ConfigManager CONFIG;
    /** Owns profile cards, apply/save/rename/delete and the Next/Previous hotkeys. */
    public static ProfileService PROFILES;

    @Override
    public void onInitializeClient() {
        ResourceManagerHelper.registerBuiltinResourcePack(
                Identifier.of(MOD_ID, "pvp"),
                FabricLoader.getInstance().getModContainer(MOD_ID).orElseThrow(),
                Text.literal("CheatClient PvP"),
                ResourcePackActivationType.DEFAULT_ENABLED);

        MODULES = new ModuleManager();
        MODULES.init();

        CONFIG = new ConfigManager();
        CONFIG.load();

        // Created after the config so the active profile is known.
        PROFILES = new ProfileService();

        ClientSendMessageEvents.ALLOW_CHAT.register(ChatCommands::handle);
        // Joining a world or a server never loads or
        // swaps a profile; settings stay universal and are changed by hand only.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            com.he.cheatclient.module.extras.AutoReconnect reconnect = com.he.cheatclient.module.extras.AutoReconnect.instance();
            if (reconnect != null && client.isOnThread()
                    && !com.he.cheatclient.multi.MultiSessionManager.isBackground()
                    && handler == client.getNetworkHandler()) reconnect.joined();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            var chat = MODULES.get(com.he.cheatclient.module.extras.ClientChat.class);
            com.he.cheatclient.relay.ClientChatPresence.setVisible(
                    chat != null && chat.isEnabled() && chat.showServer.get());
            com.he.cheatclient.relay.ClientChatPresence.tick();
            MODULES.onTick();
            if (chat != null) com.he.cheatclient.gui.ClientChatNotifications.tick(chat);
        });
        ClientTickEvents.START_CLIENT_TICK.register(client -> MODULES.onTickStart());
        WorldRenderEvents.AFTER_ENTITIES.register(MODULES::onRender);
        HudRenderCallback.EVENT.register((context, tickCounter) -> HudRenderer.render(context));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            var chat = MODULES.get(com.he.cheatclient.module.extras.ClientChat.class);
            if (chat != null && chat.isEnabled()) chat.onDisable();
            else com.he.cheatclient.gui.ClientChatNotifications.stop();
            CONFIG.save();
            // A downloaded build replaces the jar only after this process is gone.
            com.he.cheatclient.util.Updater.applyOnExit();
        });
        com.he.cheatclient.gui.AutoReconnectButton.register();

        com.he.cheatclient.module.misc.AutoUpdate update =
                MODULES.get(com.he.cheatclient.module.misc.AutoUpdate.class);
        if (update != null && update.isEnabled()) {
            update.onClientStarted();
        }

        LOGGER.info("{} loaded with {} modules", MOD_ID, MODULES.all().size());
    }
}
