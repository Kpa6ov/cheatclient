package com.he.cheatclient;

import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.config.ConfigManager;
import com.he.cheatclient.config.ProfileService;
import com.he.cheatclient.event.EventBus;
import com.he.cheatclient.gui.HudRenderer;
import com.he.cheatclient.gui.crosshair.CrosshairRenderer;
import com.he.cheatclient.gui.crosshair.CrosshairStore;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.misc.AutoUpdate;
import com.he.cheatclient.util.Updater;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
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
    private boolean updateResultRequested;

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
        com.he.cheatclient.statistics.Statistics.init();
        com.he.cheatclient.gui.statistics.StatisticsCenterRuntime.install();
        com.he.cheatclient.gallery.GalleryCapture.install();

        CrosshairStore.get().start();
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    @Override public Identifier getFabricId() {
                        return Identifier.of(MOD_ID, "crosshair_textures");
                    }

                    @Override public void reload(ResourceManager manager) {
                        CrosshairRenderer.clear();
                        CrosshairStore.get().reload();
                    }
                });

        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    @Override public Identifier getFabricId() { return Identifier.of(MOD_ID, "gallery_textures"); }
                    @Override public void reload(ResourceManager manager) { com.he.cheatclient.gallery.GalleryRuntime.reload(); }
                });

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
            // Chat isn't visible at the title screen. Wait until Minecraft can actually
            // show the result, regardless of AutoUpdate's current enabled setting.
            if (!updateResultRequested && client.getOverlay() == null && client.textRenderer != null) {
                updateResultRequested = true;
                Updater.readResult(result -> client.execute(() -> {
                    result.ifPresent(ChatCommands::reportUpdate);
                    AutoUpdate update = MODULES.get(AutoUpdate.class);
                    if (update != null) update.onClientStarted(result.isPresent());
                }));
            }
            var chat = MODULES.get(com.he.cheatclient.module.extras.ClientChat.class);
            com.he.cheatclient.relay.ClientChatPresence.setVisible(
                    chat != null && chat.isEnabled() && chat.showServer.get());
            com.he.cheatclient.relay.ClientChatPresence.tick();
            com.he.cheatclient.statistics.Statistics.tick(client);
            MODULES.onTick();
            com.he.cheatclient.gui.statistics.StatisticsCenterRuntime.tick();
            CrosshairRenderer.trim();
            if (chat != null) com.he.cheatclient.gui.ClientChatNotifications.tick(chat);
        });
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            com.he.cheatclient.module.combat.MaceKiller.observeFallBoundary();
            MODULES.onTickStart();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(MODULES::onRender);
        HudRenderCallback.EVENT.register((context, tickCounter) -> HudRenderer.render(context));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            try {
                var chat = MODULES.get(com.he.cheatclient.module.extras.ClientChat.class);
                if (chat != null && chat.isEnabled()) chat.onDisable();
                else com.he.cheatclient.gui.ClientChatNotifications.stop();
                CONFIG.save();
            } finally {
                try {
                    try {
                        try {
                            com.he.cheatclient.module.render.Notifications.clearScreenshot();
                            com.he.cheatclient.gallery.GalleryRuntime.close();
                        } finally {
                            com.he.cheatclient.statistics.Statistics.close();
                        }
                    } finally {
                        CrosshairStore.get().close();
                        CrosshairRenderer.clear();
                    }
                } finally {
                    Updater.applyOnExit();
                }
            }
        });
        com.he.cheatclient.gui.AutoReconnectButton.register();

        LOGGER.info("{} loaded with {} modules", MOD_ID, MODULES.all().size());
    }
}
