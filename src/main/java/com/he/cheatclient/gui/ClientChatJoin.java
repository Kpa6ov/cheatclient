package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.AutoReconnect;
import com.he.cheatclient.module.extras.ClientChat;
import com.he.cheatclient.relay.ClientChatAddress;
import com.he.cheatclient.relay.ClientChatTarget;
import com.he.cheatclient.relay.RelayClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.NoticeScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Only an explicit confirmation may trigger DNS, disconnect or a new connection. */
final class ClientChatJoin {
    private final MinecraftClient client;
    private final ClientChatTarget target;
    private final Screen parent;
    private final ClientPlayNetworkHandler origin;
    private final ConfirmScreen dialog;
    private boolean pending;

    ClientChatJoin(MinecraftClient client, ClientChatTarget target) {
        this.client = client;
        this.target = target;
        parent = client.currentScreen;
        origin = client.getNetworkHandler();
        dialog = new ConfirmScreen(this::answer, Text.literal("Присоединиться к серверу?"),
                Text.literal(target.address() + "\nВы покинете текущий мир. Подключайтесь только к знакомым серверам."),
                Text.literal("Присоединиться"), Text.literal("Отмена"));
    }

    static boolean available(MinecraftClient client, ClientChatTarget target) {
        if (target == null || !client.isMultiplayerEnabled() || CheatClient.MODULES == null) return false;
        ClientChat chat = CheatClient.MODULES.get(ClientChat.class);
        if (chat == null || !chat.currentRelaySettings()) return false;
        RelayClient relay = RelayClient.INSTANCE;
        ServerInfo current = client.getCurrentServerEntry();
        if (!relay.connected() || relay.sessionVersion() != target.session()) return false;
        long now = System.currentTimeMillis();
        RelayClient.View view = relay.view();
        for (RelayClient.Presence live : view.peers()) {
            if (live.uuid().equals(target.peer())) {
                return target.current(view.roomId(), view.version(), relay.selfId(),
                        current == null ? "" : current.address, live.uuid(), live.server(), live.mode(), live.seen(), now);
            }
        }
        return false;
    }

    void open() {
        if (!available(client, target)) {
            refuse();
            return;
        }
        client.setScreen(dialog);
        dialog.disableButtons(5);
    }

    private boolean valid() {
        return client.getNetworkHandler() == origin
                && (origin == null ? client.world == null : origin.getConnection().isOpen())
                && available(client, target);
    }

    private void answer(boolean accepted) {
        if (client.currentScreen != dialog) return;
        if (!accepted) {
            client.setScreen(parent);
            return;
        }
        if (pending) return;
        if (!valid() || !ServerAddress.isValid(target.address())) {
            refuse();
            return;
        }
        pending = true;
        ServerAddress address = ServerAddress.parse(target.address());
        // Vanilla's allowlist and SRV lookup can block. Stay on the origin until both checks pass.
        // Use the game's I/O workers: the common pool may load vanilla block-list providers
        // through a different class loader when ClientChat is the first connection after startup.
        CompletableFuture.supplyAsync(() -> ClientChatAddress.resolve(address), Util.getIoWorkerExecutor())
                .completeOnTimeout(null, 8, TimeUnit.SECONDS)
                .whenComplete((remote, error) -> client.execute(() -> finish(address, remote, error)));
    }

    private void finish(ServerAddress address, InetSocketAddress remote, Throwable error) {
        // Escape, a new screen, leaving the server, or Panic invalidates the outstanding operation.
        if (client.currentScreen != dialog || !pending) return;
        pending = false;
        if (error != null || remote == null || !ClientChatTarget.publicIp(remote.getAddress())
                || !valid() || origin != null && remote.equals(origin.getConnection().getAddress())) {
            refuse();
            return;
        }
        ServerInfo destination = new ServerInfo(target.address(), target.address(), ServerInfo.ServerType.OTHER);
        if (client.world != null) {
            AutoReconnect.suppressNext();
            client.disconnect(ClientWorld.QUITTING_MULTIPLAYER_TEXT);
        }
        ConnectScreen.connect(new MultiplayerScreen(new TitleScreen()), client, address, destination, false, null);
    }

    private void refuse() {
        client.setScreen(new NoticeScreen(() -> client.setScreen(parent),
                Text.literal("Переход отменён"),
                Text.literal("Адрес недоступен, совпадает с текущим или статус игрока изменился.")));
    }
}
