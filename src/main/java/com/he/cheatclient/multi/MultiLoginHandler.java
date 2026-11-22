package com.he.cheatclient.multi;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientLoginNetworkHandler;
import net.minecraft.client.network.CookieStorage;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientChunkLoadProgress;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.DisconnectionInfo;
import net.minecraft.text.Text;

import java.time.Duration;
import java.util.function.Consumer;

/** Login handler that reports failures to Multiacc instead of opening a disconnect screen. */
public final class MultiLoginHandler extends ClientLoginNetworkHandler {
    private final MultiSessionManager manager;
    private final GameSession session;

    public MultiLoginHandler(
            MultiSessionManager manager,
            GameSession session,
            ClientConnection connection,
            MinecraftClient client,
            ServerInfo serverInfo,
            Screen parentScreen,
            boolean newWorld,
            Duration worldLoadTime,
            Consumer<Text> statusConsumer,
            ClientChunkLoadProgress chunkLoadProgress,
            CookieStorage cookieStorage) {
        super(connection, client, serverInfo, parentScreen, newWorld, worldLoadTime, statusConsumer, chunkLoadProgress, cookieStorage);
        this.manager = manager;
        this.session = session;
    }

    @Override
    public void onDisconnected(DisconnectionInfo info) {
        manager.loginFailed(session, info.reason().getString());
    }
}
