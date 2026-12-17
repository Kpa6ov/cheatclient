package com.he.cheatclient.module.extras;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.relay.ClientChatAddress;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.multiplayer.CodeOfConductScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.network.ClientConnection;
import net.minecraft.text.TranslatableTextContent;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** Retries the server associated with the current disconnect screen, never a global last host. */
public class AutoReconnect extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", 3, 1, 30, 1));
    private final NumberSetting attempts = add(new NumberSetting("Attempts", 3, 0, 10, 1));
    private final ReconnectFlow<Target> flow = new ReconnectFlow<>(Target::available, Target::retry);
    private final ReconnectChain<Target> chain = new ReconnectChain<>();
    private Target retryInProgress;
    private ClientConnection transferFrom;

    private record Account(UUID id, String name) {}

    private record Target(ServerAddress address, ServerInfo info, Screen parent) {
        boolean available() {
            return ClientChatAddress.canRetry(address, info.address);
        }

        Target retry() {
            ServerAddress request = ClientChatAddress.retry(address, info.address);
            return request == null ? null : new Target(request, info, parent);
        }
    }

    public AutoReconnect() {
        super("AutoReconnect", "Reconnects to the disconnected server", Category.MISC);
    }

    public static AutoReconnect instance() {
        return CheatClient.MODULES == null ? null : CheatClient.MODULES.get(AutoReconnect.class);
    }

    private Account account() {
        var manager = MultiSessionManager.INSTANCE;
        var active = manager == null ? null : manager.active();
        var session = mc.getSession();
        return active == null ? new Account(session.getUuidOrNull(), session.getUsername())
                : new Account(active.uuid, active.name);
    }

    private Target current() {
        if (MultiSessionManager.isBackground() || mc.isInSingleplayer()) return null;
        var handler = mc.getNetworkHandler();
        return chain.current(account(), handler == null ? null : handler.getConnection());
    }

    /** Read-only foreground identity for statistics, including the originally selected domain and port. */
    public static String originalServer() {
        AutoReconnect module = instance();
        if (module == null || module.mc == null || !module.mc.isOnThread()) return "";
        Target source = module.current();
        return source == null ? "" : source.info().address;
    }

    /** Called at the private ConnectScreen entry, after the origin becomes the active screen. */
    public void connectionStarted(ConnectScreen origin, ServerAddress address, ServerInfo info, Screen parent,
                                  boolean ordinaryLogin, Supplier<ClientConnection> connection) {
        if (mc.currentScreen != origin || MultiSessionManager.isBackground()) return;
        // Match only the synchronous vanilla start issued by this module, not a future manual join.
        Target retry = retryInProgress;
        boolean sameSeries = retry != null && retry.address() == address && retry.info() == info;
        // A cookie login alone is not authority to reuse an earlier address. Only the exact
        // server-transfer call from the current socket and original ServerInfo inherits it.
        Account owner = account();
        Target target = ordinaryLogin ? snapshot(address, info, parent) : chain.transfer(owner, transferFrom, info);
        chain.start(owner, info, connection, target);
        flow.begin(origin, target, sameSeries || (!ordinaryLogin && target != null));
    }

    public void screenChanged(Screen previous, Screen next) {
        boolean dialog = next != null && connectionDialog(next.getClass());
        boolean canceled = previous instanceof ConnectScreen && !(next instanceof DisconnectedScreen)
                && !dialog && mc.getNetworkHandler() == null;
        if (previous != next && (canceled || previous instanceof DisconnectedScreen
                || next instanceof TitleScreen || next instanceof MultiplayerScreen)) leave();
        flow.screenChanged(previous, next, next instanceof DisconnectedScreen, dialog);
        // Vanilla restores ConnectScreen before disconnecting on an explicit required-pack refusal.
        // Leave the manual button available, but don't immediately prompt the user again.
        if (next instanceof DisconnectedScreen failure && flow.hasTarget(failure)
                && failure.getNarratedTitle().getSiblings().stream().anyMatch(part ->
                part.getContent() instanceof TranslatableTextContent key
                        && key.getKey().equals("multiplayer.requiredTexturePrompt.disconnect"))) {
            flow.suppress();
        }
    }

    private static boolean connectionDialog(Class<?> type) {
        // The resource-pack prompt is package-private. Match its mapped owner, not a name or every ConfirmScreen.
        return CodeOfConductScreen.class.isAssignableFrom(type)
                || ConfirmScreen.class.isAssignableFrom(type) && type.getEnclosingClass() == ClientCommonNetworkHandler.class;
    }

    /** Captured before vanilla tears down a LOGIN, CONFIGURATION or PLAY handler. */
    public boolean acceptDisconnect(ClientConnection connection, ServerInfo info, Screen next) {
        if (!mc.isOnThread() || MultiSessionManager.isBackground()) return true;
        if (chain.retired(connection)) return false;
        if (next instanceof DisconnectedScreen failure) {
            flow.failed(failure, chain.bind(connection, info) ? current() : null);
        }
        return true;
    }

    /** Bound only for vanilla's synchronous ConnectScreen.connect invocation, never persisted. */
    public void transfer(ClientConnection connection, Runnable connect) {
        if (!mc.isOnThread() || MultiSessionManager.isBackground()) {
            connect.run();
            return;
        }
        if (chain.retired(connection)) return;
        transferFrom = connection;
        try {
            connect.run();
        } finally {
            transferFrom = null;
        }
    }

    public void leave() {
        if (transferFrom != null || retryInProgress != null) return;
        chain.clear();
        flow.joined();
    }

    public void joined() {
        var handler = mc == null ? null : mc.getNetworkHandler();
        if (handler != null) chain.bind(handler.getConnection(), handler.getServerInfo());
        flow.joined();
    }

    private static Target snapshot(ServerAddress address, ServerInfo info, Screen parent) {
        if (address == null || info == null || info.isRealm() || info.isLocal()
                || address.getPort() < 1 || address.getAddress().isBlank() || info.address == null || !ServerAddress.isValid(info.address)) {
            return null;
        }
        // Keep the original validated address and a private copy of settings. Never reparse a mutable list entry.
        ClientChatAddress.track(info, address);
        ServerInfo snapshot = ServerInfo.fromNbt(info.toNbt());
        // Keep only a real multiplayer-list parent; never make a failed screen its own parent.
        return new Target(address, snapshot, parent instanceof MultiplayerScreen ? parent : null);
    }

    public boolean canReconnect(DisconnectedScreen screen) {
        return mc.currentScreen == screen && mc.isMultiplayerEnabled() && current() != null && flow.hasTarget(screen);
    }

    public boolean reconnectNow(DisconnectedScreen screen) {
        if (!canReconnect(screen)) return false;
        Target next = flow.manual(screen);
        if (next == null) return false;
        start(next);
        return true;
    }

    private void start(Target target) {
        Screen parent = target.parent() != null ? target.parent() : new MultiplayerScreen(new TitleScreen());
        retryInProgress = target;
        try {
            // Null cookie storage is the vanilla LOGIN branch. Non-null requests a server transfer.
            ConnectScreen.connect(parent, mc, target.address(), target.info(), false, null);
        } finally {
            retryInProgress = null;
        }
    }

    public int countdownSeconds() {
        return isEnabled() && current() != null ? flow.countdown(mc.currentScreen, System.nanoTime(), delayNanos()) : -1;
    }

    private long delayNanos() {
        return TimeUnit.SECONDS.toNanos(delay.get().longValue());
    }

    @Override
    public void onDisable() {
        flow.cancelTimer();
    }

    @Override
    public void onEnable() {
        flow.cancelTimer();
    }

    /** AutoLog suppresses automatic retries, including across module toggles. */
    public static void suppressNext() {
        AutoReconnect module = instance();
        if (module != null) module.flow.suppress();
    }

    @Override
    public void onTick() {
        var handler = mc.getNetworkHandler();
        if (handler != null && handler.isLoaded() && current() != null) flow.settled();
        if (!(mc.currentScreen instanceof DisconnectedScreen failure) || !canReconnect(failure)) {
            flow.cancelTimer();
            return;
        }
        Target next = flow.automatic(mc.currentScreen, System.nanoTime(), delayNanos(), attempts.get().intValue());
        if (next != null) start(next);
    }
}

/** Client-thread state, with screen identities and an injected clock in tests. */
final class ReconnectFlow<T> {
    private final Predicate<T> available;
    private final UnaryOperator<T> prepare;
    private Object origin;
    private Object dialog;
    private Object failure;
    private T target;
    private boolean suppressed;
    private boolean waiting;
    private long waitStart;
    private int automaticTries;

    ReconnectFlow() {
        this(ignored -> true, UnaryOperator.identity());
    }

    ReconnectFlow(Predicate<T> available, UnaryOperator<T> prepare) {
        this.available = available;
        this.prepare = prepare;
    }

    void begin(Object origin, T target, boolean sameSeries) {
        this.origin = origin;
        dialog = null;
        this.target = target;
        failure = null;
        waiting = false;
        if (!sameSeries) {
            automaticTries = 0;
            suppressed = false;
        }
    }

    void screenChanged(Object previous, Object next, boolean nextIsFailure, boolean connectionDialog) {
        if (previous == next || (failure != null && failure == next)) return;
        boolean fromAttempt = origin != null && (previous == origin || (dialog != null && previous == dialog));
        if (fromAttempt && (next == origin || connectionDialog)) {
            dialog = next == origin ? null : next;
            return;
        }
        if (fromAttempt && nextIsFailure) {
            origin = null;
            dialog = null;
            failure = next;
            waiting = false;
            return;
        }
        if (fromAttempt || (failure != null && failure == previous)) {
            origin = null;
            dialog = null;
            failure = null;
            target = null;
            waiting = false;
        }
    }

    void failed(Object screen, T target) {
        origin = null;
        dialog = null;
        failure = screen;
        this.target = target;
        waiting = false;
    }

    // JOIN may only be a forwarding lobby. A failed transfer must not reset the retry limit.
    void settled() {
        automaticTries = 0;
    }

    void joined() {
        origin = null;
        dialog = null;
        failure = null;
        target = null;
        waiting = false;
        suppressed = false;
    }

    boolean hasTarget(Object screen) {
        return failure != null && failure == screen && target != null && available.test(target);
    }

    void suppress() {
        suppressed = true;
        waiting = false;
    }

    void cancelTimer() {
        waiting = false;
    }

    T manual(Object screen) {
        T result = take(screen);
        if (result != null) automaticTries = 0;
        return result;
    }

    private T take(Object screen) {
        if (!hasTarget(screen)) return null;
        T result = target;
        target = null;
        failure = null;
        waiting = false;
        // Issue a ticket only once, after retiring the previous screen and its timer.
        return prepare.apply(result);
    }

    T automatic(Object screen, long now, long delay, int limit) {
        if (!hasTarget(screen) || suppressed || (limit > 0 && automaticTries >= limit)) {
            waiting = false;
            return null;
        }
        if (!waiting) {
            waitStart = now;
            waiting = true;
            return null;
        }
        if (now - waitStart < delay) return null;
        if (automaticTries < Integer.MAX_VALUE) automaticTries++;
        return take(screen);
    }

    int countdown(Object screen, long now, long delay) {
        if (!waiting || !hasTarget(screen)) return -1;
        long remaining = Math.max(0L, delay - (now - waitStart));
        return (int) ((remaining + TimeUnit.SECONDS.toNanos(1) - 1) / TimeUnit.SECONDS.toNanos(1));
    }
}
