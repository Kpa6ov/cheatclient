package com.he.cheatclient.multi;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.mixin.ClientCommonNetworkHandlerAccessor;
import com.he.cheatclient.mixin.ClientPlayNetworkHandlerAccessor;
import com.he.cheatclient.mixin.MinecraftClientAccessor;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.util.StallLogger;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyboardInput;
import net.minecraft.client.network.Address;
import net.minecraft.client.network.AllowedAddressResolver;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.world.ClientChunkLoadProgress;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.NetworkingBackend;
import net.minecraft.network.packet.c2s.common.ClientOptionsC2SPacket;
import net.minecraft.network.packet.c2s.login.LoginHelloC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;
import net.minecraft.network.state.LoginStates;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Keeps every account's own connection/world/player alive while only one of them
 * is installed into MinecraftClient. Background packets are applied with their
 * session's fields temporarily swapped in, so vanilla handlers touch the right
 * player without any packet rewrites of their own.
 */
public final class MultiSessionManager {
    public static volatile MultiSessionManager INSTANCE;

    private static volatile boolean background;
    private static volatile GameSession backgroundSession;

    /** Same-server accounts receive the same broadcast; identical lines inside this window are one message. */
    private static final long CHAT_DEDUP_MS = 1500;
    /** A connection that never finishes joining is dropped; the server is not answering. */
    private static final long CONNECT_TIMEOUT_MS = 45_000;
    /** Delays between reconnect attempts for an account that was kicked or crashed. */
    private static final long[] RECONNECT_DELAY_MS = {5_000, 15_000, 45_000};
    private final ArrayDeque<RecentLine> recentChat = new ArrayDeque<>();
    private final Map<String, Reconnect> reconnects = new HashMap<>();

    private final MinecraftClient client = MinecraftClient.getInstance();
    public final List<GameSession> sessions = new CopyOnWriteArrayList<>();
    private final Map<ClientConnection, GameSession> byConnection = new ConcurrentHashMap<>();
    private volatile GameSession active;
    private volatile GameSession pendingSwitch;

    public static boolean isBackground() {
        return background;
    }

    public GameSession active() {
        return active;
    }

    public Multiacc module() {
        return CheatClient.MODULES == null ? null : CheatClient.MODULES.get(Multiacc.class);
    }

    public int backgroundViewDistance() {
        Multiacc module = module();
        return module == null ? 3 : (int) Math.round(module.backgroundViewDistance.get());
    }

    public GameSession find(String name) {
        for (GameSession session : sessions) {
            if (session.name.equalsIgnoreCase(name)) {
                return session;
            }
        }
        return null;
    }

    /** Registers the already-connected vanilla account as the active session. */
    public GameSession adoptCurrent() {
        if (active != null) {
            return active;
        }
        if (client.player == null || client.world == null || client.getServer() != null) {
            return null;
        }
        ClientPlayNetworkHandler handler = client.getNetworkHandler();
        if (handler == null) {
            return null;
        }
        ClientConnection connection = handler.getConnection();
        GameSession session = new GameSession(client.getSession().getUsername(), client.getSession().getUuidOrNull());
        ServerInfo entry = client.getCurrentServerEntry();
        session.address = entry != null ? entry.address : "";
        session.connection = connection;
        session.handler = handler;
        session.world = client.world;
        session.player = client.player;
        session.interactionManager = client.interactionManager;
        sessions.add(session);
        byConnection.put(connection, session);
        active = session;

        Multiacc module = module();
        if (module != null && !module.accounts.get().contains(session.name) && module.accounts.get().size() < 5) {
            List<String> names = new ArrayList<>(module.accounts.get());
            names.add(session.name);
            module.accounts.set(names);
            CheatClient.CONFIG.save();
        }
        return session;
    }

    /** Starts an offline login; the session stays in the background until activated. */
    public String connect(String name, String addressText) {
        if (find(name) != null) {
            return name + " is already connected";
        }
        if (addressText == null || addressText.isBlank()) {
            return "Set the server first: -acc server <host:port>";
        }
        if (!ServerAddress.isValid(addressText)) {
            return "Bad server address: " + addressText;
        }
        long resolveStart = System.nanoTime();
        Optional<Address> resolved = AllowedAddressResolver.DEFAULT.resolve(ServerAddress.parse(addressText));
        StallLogger.report("resolve " + addressText, resolveStart, 200);
        if (resolved.isEmpty()) {
            return "Cannot resolve " + addressText;
        }
        Address address = resolved.get();
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        ServerInfo serverInfo = new ServerInfo("Multiacc", addressText, ServerInfo.ServerType.OTHER);
        GameSession session = new GameSession(name, uuid);
        session.address = addressText.trim();
        sessions.add(session);

        try {
            // shortcut: connect blocks the render thread for the TCP handshake, fine for local servers.
            ClientConnection connection = new ClientConnection(NetworkSide.CLIENTBOUND);
            long connectStart = System.nanoTime();
            ClientConnection.connect(
                    address.getInetSocketAddress(),
                    NetworkingBackend.remote(client.options.shouldUseNativeTransport()),
                    connection).syncUninterruptibly();
            StallLogger.report("connect " + name, connectStart, 200);

            session.connection = connection;
            byConnection.put(connection, session);
            connection.connect(
                    address.getHostName(),
                    address.getPort(),
                    LoginStates.C2S,
                    LoginStates.S2C,
                    new MultiLoginHandler(this, session, connection, client, serverInfo, null, false, null,
                            status -> {}, new ClientChunkLoadProgress(), null),
                    false);
            connection.send(new LoginHelloC2SPacket(name, uuid));
            return "Connecting " + name + "...";
        } catch (Exception exception) {
            sessions.remove(session);
            if (session.connection != null) {
                byConnection.remove(session.connection);
            }
            session.clear();
            return "Connect failed for " + name + ": " + exception.getMessage();
        }
    }

    /** Connects an account and switches to it as soon as its world is ready. */
    public String connectAndSwitch(String name, String addressText) {
        GameSession existing = find(name);
        if (existing != null) {
            if (!existing.playable()) {
                pendingSwitch = existing;
                return "Switching to " + name + " when it connects";
            }
            pendingSwitch = null;
            return switchTo(name);
        }
        String result = connect(name, addressText);
        if (!result.startsWith("Connecting")) {
            return result;
        }
        pendingSwitch = find(name);
        return "Connecting " + name + ", switching when ready";
    }

    public GameSession sessionFor(ClientCommonNetworkHandler handler) {
        return byConnection.get(((ClientCommonNetworkHandlerAccessor) handler).cheatclient$getConnection());
    }

    public GameSession sessionForConnection(ClientConnection connection) {
        return byConnection.get(connection);
    }

    /** Swaps a background session's fields in for the duration of one packet or tick. */
    public void applyBackground(GameSession session, ClientCommonNetworkHandler handler, Runnable action) {
        if (session == active) {
            action.run();
            return;
        }
        if (handler instanceof ClientPlayNetworkHandler playHandler) {
            session.handler = playHandler;
        }

        ClientWorld oldWorld = client.world;
        ClientPlayerEntity oldPlayer = client.player;
        ClientPlayerInteractionManager oldManager = client.interactionManager;
        GameSession oldBackgroundSession = backgroundSession;
        background = true;
        backgroundSession = session;
        client.world = session.world;
        client.player = session.player;
        client.interactionManager = session.interactionManager;
        try {
            action.run();
        } finally {
            backgroundSession = oldBackgroundSession;
            // A disconnect during the packet may have dropped this session already.
            if (sessions.contains(session)) {
                session.world = client.world;
                session.player = client.player;
                session.interactionManager = client.interactionManager;
                if (session.player != null) {
                    session.player.input = session.idleInput;
                }
            }
            client.world = oldWorld;
            client.player = oldPlayer;
            client.interactionManager = oldManager;
            background = false;
        }
    }

    public void applyBackground(GameSession session, Runnable action) {
        applyBackground(session, session.handler, action);
    }

    /** Ticks background connections, advances their chunk loading and keeps them from idling out. */
    public void tick() {
        Multiacc module = module();
        if (module == null) {
            return;
        }
        GameSession pending = pendingSwitch;
        if (pending != null) {
            if (!sessions.contains(pending)) {
                pendingSwitch = null;
                message(pending.name + ": not connected");
            } else if (pending.playable()) {
                pendingSwitch = null;
                activate(pending);
                message("Now playing as " + pending.name);
            }
        }
        GameSession current = active;
        if (current != null && current.player != null && client.player == current.player
                && client.getCameraEntity() != current.player) {
            // A missing camera entity silently disables movement packets for the active player.
            client.setCameraEntity(current.player);
        }
        long now = System.currentTimeMillis();
        for (GameSession session : sessions) {
            if (session.playable()) {
                reconnects.remove(session.name);
            }
        }
        for (Map.Entry<String, Reconnect> entry : new ArrayList<>(reconnects.entrySet())) {
            String name = entry.getKey();
            Reconnect retry = entry.getValue();
            if (now < retry.nextAt || find(name) != null) {
                continue;
            }
            String result = connect(name, retry.address);
            if (result.startsWith("Connecting")) {
                continue;
            }
            if (retry.attempt >= RECONNECT_DELAY_MS.length) {
                reconnects.remove(name);
                message(name + ": reconnect failed (" + result + ")");
            } else {
                scheduleReconnect(name, retry.address, retry.attempt + 1);
            }
        }
        for (GameSession session : sessions) {
            if (session == active) {
                continue;
            }
            if (!session.playable()) {
                // A server that never answers would leave the account "loading" forever.
                if (session.connection != null && session.connection.isOpen()
                        && System.currentTimeMillis() - session.startedAt > CONNECT_TIMEOUT_MS) {
                    session.stopping = true;
                    session.connection.disconnect(Text.literal("Multiacc: connect timeout"));
                    drop(session);
                    message(session.name + ": no response from server, stopped");
                }
                continue;
            }
            try {
                applyBackground(session, () -> tickBackground(session, module));
            } catch (Exception exception) {
                // One account failing must never take the whole client down with it.
                failBackground(session, exception);
                continue;
            }

            ClientPlayNetworkHandler handler = session.handler;
            ClientWorld world = session.world;
            ClientPlayerEntity player = session.player;
            if (!sessions.contains(session) || handler == null || world == null || player == null) {
                continue;
            }

            if (!handler.isLoaded()
                    && world.getChunkManager().isChunkLoaded(player.getBlockX() >> 4, player.getBlockZ() >> 4)) {
                ((ClientPlayNetworkHandlerAccessor) handler).cheatclient$setPlayerLoaded();
            }

            if (module.autoRespawn.get() && player.isDead() && ++session.respawnTicks >= 20) {
                session.respawnTicks = 0;
                handler.sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.PERFORM_RESPAWN));
            }
        }
    }

    /** One background account's tick; a disconnect may clear the session between any two calls. */
    private void tickBackground(GameSession session, Multiacc module) {
        long started = System.nanoTime();
        try {
            ClientPlayNetworkHandler handler = session.handler;
            ClientPlayerInteractionManager interactionManager = session.interactionManager;
            if (handler == null || interactionManager == null || session.player == null) {
                return;
            }
            handler.tick();
            if (!sessions.contains(session)) {
                return;
            }
            interactionManager = session.interactionManager;
            if (interactionManager != null) {
                interactionManager.tick();
            }
            if (!sessions.contains(session)) {
                return;
            }
            tickPlayer(session, module);
        } finally {
            StallLogger.report("background tick " + session.name, started, 150);
        }
    }

    /**
     * Runs vanilla physics for a background player. Without this it never moves, so
     * its stale onGround flag and missing position packets trip movement checks.
     */
    private void tickPlayer(GameSession session, Multiacc module) {
        ClientPlayNetworkHandler handler = session.handler;
        ClientPlayerEntity player = session.player;
        if (handler == null || player == null || !handler.isLoaded()) {
            return;
        }
        if (module.backgroundAntiAfk.get() && ++session.antiAfkTicks >= 40) {
            session.antiAfkTicks = 0;
            player.setYaw(player.getYaw() + (float) (Math.random() * 20.0 - 10.0));
        }
        // Vanilla only sends movement packets for the camera entity; lend it to this player for one tick.
        Entity camera = client.getCameraEntity();
        ((MinecraftClientAccessor) client).cheatclient$setCamera(player);
        try {
            player.tick();
        } finally {
            ((MinecraftClientAccessor) client).cheatclient$setCamera(camera);
        }
        // MinecraftClient sends this only for the active account; without it the server sees no tick boundary.
        if (sessions.contains(session) && session.handler == handler) {
            handler.sendPacket(ClientTickEndC2SPacket.INSTANCE);
        }
    }

    /** Drops one background account after its tick or packet threw; the other accounts stay online. */
    public void failBackground(GameSession session, Exception exception) {
        if (!sessions.contains(session)) {
            return;
        }
        CheatClient.LOGGER.warn("Multiacc: dropping {} after an error", session.name, exception);
        session.stopping = true;
        if (session.connection != null) {
            try {
                session.connection.disconnect(Text.literal("Multiacc: account error"));
            } catch (Exception ignored) {
                // Already closed; only removing the session matters here.
            }
        }
        drop(session);
        message(session.name + ": dropped after an error");
        scheduleReconnect(session, true);
    }

    public boolean activate(GameSession target) {
        if (target == null || target.world == null || target.player == null) {
            return false;
        }
        if (target == active) {
            return true;
        }
        if (active != null) {
            active.world = client.world;
            active.player = client.player;
            active.interactionManager = client.interactionManager;
            if (active.player != null) {
                active.player.input = active.idleInput;
            }
        }
        com.he.cheatclient.statistics.Statistics.invalidate();
        active = target;
        long joinStart = System.nanoTime();
        client.joinWorld(target.world);
        StallLogger.report("joinWorld " + target.name, joinStart, 200);
        client.player = target.player;
        client.interactionManager = target.interactionManager;
        target.player.input = new KeyboardInput(client.options);
        client.setCameraEntity(target.player);
        // ClientPlayerEntity.tick() returns before movement while this flag is false, so an
        // account switched to before its initial chunks finish would stand frozen forever.
        if (target.handler != null && !target.handler.isLoaded()) {
            ((ClientPlayNetworkHandlerAccessor) target.handler).cheatclient$setPlayerLoaded();
        }
        CheatClient.LOGGER.info("Multiacc: activated {} (loaded={}, camera={})",
                target.name, target.handler != null && target.handler.isLoaded(),
                client.getCameraEntity() == target.player);
        client.setScreen(null);
        // Background sessions run on a short view distance; ask for the real one again.
        target.handler.sendPacket(new ClientOptionsC2SPacket(client.options.getSyncedOptions()));
        // Xaero skips background joins, so this account may need its session now.
        XaeroSessions.ensure(target.handler);
        return true;
    }

    public String switchTo(String name) {
        pendingSwitch = null;
        GameSession target = name == null || name.isEmpty() || name.equalsIgnoreCase("next")
                ? nextPlayable()
                : find(name);
        if (target == null) {
            return name == null || name.isEmpty() || name.equalsIgnoreCase("next")
                    ? "No other playable account"
                    : "Not connected: " + name;
        }
        if (!target.playable()) {
            return target.name + " is still loading";
        }
        return activate(target) ? "Now playing as " + target.name : "Cannot switch to " + target.name;
    }

    private GameSession nextPlayable() {
        if (sessions.isEmpty()) {
            return null;
        }
        int start = active == null ? 0 : sessions.indexOf(active) + 1;
        for (int i = 0; i < sessions.size(); i++) {
            GameSession session = sessions.get((start + i) % sessions.size());
            if (session != active && session.playable()) {
                return session;
            }
        }
        return null;
    }

    public boolean hasPlayableExcept(GameSession session) {
        return firstPlayableExcept(session) != null;
    }

    public GameSession firstPlayableExcept(GameSession session) {
        for (GameSession candidate : sessions) {
            if (candidate != session && candidate.playable()) {
                return candidate;
            }
        }
        return null;
    }

    public String stop(String name) {
        GameSession session = find(name);
        if (session == null) {
            return reconnects.remove(name) != null ? "Stopped " + name : "Not connected: " + name;
        }
        if (session != active) {
            close(session);
            return "Stopped " + name;
        }
        GameSession replacement = firstPlayableExcept(session);
        if (replacement != null) {
            activate(replacement);
            close(session);
            return "Stopped " + name + ", now playing as " + replacement.name;
        }
        forget(session);
        if (client.world != null) {
            client.disconnect(Text.literal("Multiacc: stopped"));
        }
        return "Stopped " + name;
    }

    public void stopAll() {
        pendingSwitch = null;
        reconnects.clear();
        for (GameSession session : new ArrayList<>(sessions)) {
            if (session != active) {
                close(session);
            }
        }
        GameSession old = active;
        if (old != null) {
            forget(old);
            if (client.world != null) {
                client.disconnect(Text.literal("Multiacc: stopped"));
            }
        }
        sessions.clear();
        byConnection.clear();
        active = null;
    }

    public void stopBackground() {
        pendingSwitch = null;
        reconnects.clear();
        for (GameSession session : new ArrayList<>(sessions)) {
            if (session != active) {
                close(session);
            }
        }
    }

    public String chat(String message, boolean all) {
        if (message == null || message.isBlank()) {
            return "Usage: -acc chat <text>";
        }
        int sent = 0;
        if (all) {
            for (GameSession session : sessions) {
                if (session.playable()) {
                    sendChat(session, message);
                    sent++;
                }
            }
        } else if (active != null && active.playable()) {
            sendChat(active, message);
            sent = 1;
        }
        return sent == 0 ? "No connected account" : "Sent to " + sent + " account(s)";
    }

    private void sendChat(GameSession session, String message) {
        if (message.startsWith("/")) {
            session.handler.sendChatCommand(message.substring(1));
        } else {
            session.handler.sendChatMessage(message);
        }
    }

    public String list() {
        if (sessions.isEmpty()) {
            return "No accounts connected";
        }
        StringBuilder builder = new StringBuilder();
        for (GameSession session : sessions) {
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(session.name);
            if (session == active) {
                builder.append(" [active]");
            } else if (session.playable()) {
                builder.append(" [online]");
            } else {
                builder.append(" [loading]");
            }
        }
        return builder.toString();
    }

    /** Called from the login/config handler when a background connection fails. */
    public void loginFailed(GameSession session, String reason) {
        client.execute(() -> {
            if (pendingSwitch == session) {
                pendingSwitch = null;
            }
            if (!sessions.remove(session)) {
                return;
            }
            if (session.connection != null) {
                byConnection.remove(session.connection);
            }
            session.clear();
            message(session.name + ": " + reason);
            if (!session.stopping) {
                scheduleReconnect(session);
            }
        });
    }

    /** Called from the play handler when its connection drops. */
    public void drop(GameSession session) {
        drop(session, null);
    }

    /** Drops a session and shows the server's kick reason; null means a plain disconnect. */
    public void drop(GameSession session, String reason) {
        if (!client.isOnThread()) {
            client.execute(() -> drop(session, reason));
            return;
        }
        if (pendingSwitch == session) {
            pendingSwitch = null;
        }
        if (sessions.remove(session) && !session.stopping) {
            message(session.name + ": " + (reason == null || reason.isBlank() ? "disconnected" : reason));
        }
        if (session.connection != null) {
            byConnection.remove(session.connection);
        }
        if (active == session) {
            active = null;
        }
        session.clear();
        if (!session.stopping) {
            scheduleReconnect(session);
        }
    }

    /** Queues a retry after an unplanned disconnect; three attempts, then it gives up. */
    private void scheduleReconnect(GameSession session) {
        scheduleReconnect(session, false);
    }

    private void scheduleReconnect(GameSession session, boolean force) {
        Multiacc module = module();
        if ((!force && session.stopping) || session.address == null || module == null || !module.isEnabled()) {
            return;
        }
        Reconnect previous = reconnects.get(session.name);
        scheduleReconnect(session.name, session.address, previous == null ? 1 : previous.attempt + 1);
    }

    private void scheduleReconnect(String name, String address, int attempt) {
        if (attempt > RECONNECT_DELAY_MS.length) {
            reconnects.remove(name);
            message(name + ": reconnect failed, giving up");
            return;
        }
        long delay = RECONNECT_DELAY_MS[attempt - 1];
        reconnects.put(name, new Reconnect(address, attempt, System.currentTimeMillis() + delay));
        message(name + ": disconnected, reconnecting in " + delay / 1000 + "s");
    }

    public void forget(GameSession session) {
        if (!client.isOnThread()) {
            client.execute(() -> forget(session));
            return;
        }
        if (pendingSwitch == session) {
            pendingSwitch = null;
        }
        sessions.remove(session);
        reconnects.remove(session.name);
        if (session.connection != null) {
            byConnection.remove(session.connection);
        }
        if (active == session) {
            active = null;
        }
        session.clear();
    }

    private void close(GameSession session) {
        if (session.connection == null) {
            forget(session);
            return;
        }
        session.stopping = true;
        long started = System.nanoTime();
        session.connection.disconnect(Text.literal("Multiacc: stopped"));
        session.connection.handleDisconnection();
        StallLogger.report("stop " + session.name, started, 100);
    }

    public void message(String text) {
        if (client.inGameHud != null) {
            client.inGameHud.getChatHud().addMessage(Text.literal("[Multiacc] " + text));
        }
    }

    /** Yellow account tag for chat that arrived on a background account; null for the active one. */
    public Text backgroundChatPrefix() {
        GameSession session = backgroundSession;
        if (session == null) {
            return null;
        }
        return Text.literal("[" + session.name + "] ").formatted(Formatting.YELLOW);
    }

    /** True when the background account is on the active account's server, so both receive the same broadcast. */
    public boolean backgroundOnSameServer() {
        GameSession session = backgroundSession;
        GameSession current = active;
        return session != null && current != null && sameServer(session, current);
    }

    /**
     * Consumes an identical line shown within the dedup window. Active copies only match
     * lines that came from a background account, so repeating your own text is never eaten.
     */
    public boolean duplicateChat(String text, boolean backgroundSourceOnly) {
        long now = System.currentTimeMillis();
        while (!recentChat.isEmpty() && now - recentChat.peekFirst().time() > CHAT_DEDUP_MS) {
            recentChat.removeFirst();
        }
        Iterator<RecentLine> iterator = recentChat.iterator();
        while (iterator.hasNext()) {
            RecentLine line = iterator.next();
            if (line.text().equals(text) && (!backgroundSourceOnly || line.background())) {
                iterator.remove();
                return true;
            }
        }
        return false;
    }

    public void rememberChat(String text, boolean background) {
        recentChat.addLast(new RecentLine(text, System.currentTimeMillis(), background));
        while (recentChat.size() > 200) {
            recentChat.removeFirst();
        }
    }

    private static boolean sameServer(GameSession first, GameSession second) {
        return first.address != null && second.address != null
                && !first.address.isBlank() && first.address.trim().equalsIgnoreCase(second.address.trim());
    }

    private record RecentLine(String text, long time, boolean background) {
    }

    private record Reconnect(String address, int attempt, long nextAt) {
    }
}
