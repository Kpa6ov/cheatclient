package com.he.cheatclient.relay;

import com.he.cheatclient.module.extras.AutoReconnect;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.client.network.Address;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Offline: real target snapshot, module's own retry flow and ticket resolution. No public DNS or sockets. */
public final class ClientChatRetryCheck {
    private static final String A = "a.example.org:25565", B = "b.example.org:25566";
    private static final long DELAY = TimeUnit.SECONDS.toNanos(3);
    private static final byte[] IP = {8, 8, 8, 8};

    private static InetSocketAddress endpoint(String host, byte[] ip, int port) throws Exception {
        return new InetSocketAddress(InetAddress.getByAddress(host, ip), port);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    // Follow RetryAudit's entry points without making private production state public for tests.
    private static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        Method m = type.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }

    private static final class Series {
        final AutoReconnect module = new AutoReconnect();
        final Object flow;
        final Method snapshot, begin, screenChanged, manual, automatic, countdown;
        Object failure;

        Series() throws Exception {
            var field = AutoReconnect.class.getDeclaredField("flow");
            field.setAccessible(true);
            flow = field.get(module);
            snapshot = method(AutoReconnect.class, "snapshot", ServerAddress.class, ServerInfo.class, Screen.class);
            Class<?> type = flow.getClass();
            begin = method(type, "begin", Object.class, Object.class, boolean.class);
            screenChanged = method(type, "screenChanged", Object.class, Object.class, boolean.class, boolean.class);
            manual = method(type, "manual", Object.class);
            automatic = method(type, "automatic", Object.class, long.class, long.class, int.class);
            countdown = method(type, "countdown", Object.class, long.class, long.class);
        }

        void refusal(ServerAddress request, ServerInfo info, boolean sameSeries, InetSocketAddress answer,
                     boolean accepted) throws Exception {
            var origin = new Object();
            failure = new Object();
            Object target = snapshot.invoke(null, request, info, null);
            check(target != null, "snapshot missing");
            begin.invoke(flow, origin, target, sameSeries);
            if (!sameSeries && accepted) {
                check(ClientChatAddress.consume(request).orElseThrow().getInetSocketAddress().equals(answer), "first resolution");
            } else if (sameSeries) {
                var lookups = new AtomicInteger();
                var result = ClientChatAddress.consume(request, query -> {
                    check(query != request && query.equals(request), "only recheck exact B");
                    lookups.incrementAndGet();
                    return Optional.ofNullable(answer).map(Address::create);
                });
                check(result != null && result.isPresent() == accepted, "retry not guarded or bad resolution");
                check(lookups.get() == 1, "one fresh check per attempt");
                if (accepted) check(result.get().getInetSocketAddress().equals(answer), "wrong destination");
                check(ClientChatAddress.consume(request).isEmpty(), "replayed retry ticket");
            }
            screenChanged.invoke(flow, origin, failure, true, false);
        }

        Object manual() throws Exception {
            return manual.invoke(flow, failure);
        }

        Object tick(long now, int limit) throws Exception {
            return automatic.invoke(flow, failure, now, DELAY, limit);
        }

        void cancel() throws Exception {
            screenChanged.invoke(flow, failure, new Object(), false, false);
        }
    }

    private static ServerAddress address(Object target) throws Exception {
        check(target != null, "no retry target");
        return (ServerAddress) method(target.getClass(), "address").invoke(target);
    }

    private static ServerInfo info(String text) {
        return new ServerInfo("test", text, ServerInfo.ServerType.OTHER);
    }

    private static ServerAddress initial(Series flow, ServerInfo entry, InetSocketAddress b) throws Exception {
        ServerAddress request = ServerAddress.parse(B);
        check(ClientChatAddress.remember(request, b, System.nanoTime()), "approved B");
        flow.refusal(request, entry, false, b, true);
        return request;
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.createGameVersion();
        var dialog = method(AutoReconnect.class, "connectionDialog", Class.class);
        Class<?> pack = java.util.Arrays.stream(ClientCommonNetworkHandler.class.getDeclaredClasses())
                .filter(ConfirmScreen.class::isAssignableFrom).findFirst().orElseThrow();
        check((boolean) dialog.invoke(null, pack) && !(boolean) dialog.invoke(null, ConfirmScreen.class),
                "only vanilla resource-pack confirmation may preserve the attempt");
        var b = endpoint("b.example.org", IP, 25566);
        var series = new Series();
        check(!series.module.isEnabled(), "manual retry must not need automation");
        series.refusal(ServerAddress.parse(A), info(A), false, null, false);
        series.module.joined();
        var mutable = info(B);
        var first = initial(series, mutable, b);
        mutable.address = A; // changing a server-list entry must not retarget the saved snapshot
        ServerAddress retry = address(series.manual());
        check(retry != first && retry.equals(first), "A -> B: spent identity reused or wrong target");
        check(series.manual() == null && series.tick(DELAY, 0) == null, "one click, no duplicate");
        check(ClientChatAddress.consume(first).isEmpty(), "old ticket must remain spent");
        check(ClientChatAddress.retry(first, B) == null, "one child per attempt");
        series.refusal(retry, info(B), true, b, true);
        System.out.println("Manual OFF: A -> B refusal before JOIN; same B, fresh reservation, 1 retry, 0 duplicates");

        for (int i = 0; i < 3; i++) {
            check(series.tick(0, 3) == null && series.tick(DELAY - 1, 3) == null, "early timer");
            ServerAddress next = address(series.tick(DELAY, 3));
            check(next != retry && next.equals(first), "wrong automatic retry");
            check(series.manual() == null, "timer and click both fired");
            series.refusal(next, info(B), true, b, true);
            retry = next;
        }
        check(series.tick(0, 3) == null && series.tick(DELAY, 3) == null, "Attempts limit lost");
        check(series.tick(0, 0) == null, "unlimited timer must wait");
        check((int) series.countdown.invoke(series.flow, series.failure, 1L, DELAY) == 3, "timer missing");
        var click = address(series.manual());
        check(series.tick(DELAY, 0) == null, "manual superseded active timer");
        series.refusal(click, info(B), true, b, true);
        check(series.tick(0, 3) == null, "no immediate auto");
        series.cancel();
        check(series.tick(DELAY, 3) == null && series.manual() == null, "cancel left stale timer");
        System.out.println("Delay=3, Attempts=3 and unlimited, timer vs click, cancellation passed");

        for (InetSocketAddress changed : new InetSocketAddress[]{
                endpoint("b.example.org", new byte[]{8, 8, 4, 4}, 25566),
                endpoint("other.example.org", IP, 25566), endpoint("b.example.org", IP, 25565),
                endpoint("b.example.org", new byte[]{127, 0, 0, 1}, 25566)}) {
            initial(series, info(B), b);
            series.refusal(address(series.manual()), info(B), true, changed, false);
            check(series.manual() == null && series.tick(0, 0) == null && series.tick(DELAY, 0) == null,
                    "changed endpoint must require fresh confirmation");
        }
        var playInfo = info(B);
        var bound = initial(series, playInfo, b);
        series.module.joined();
        check(ClientChatAddress.playAddress(playInfo) == bound, "PLAY lost confirmed endpoint");
        playInfo.address = A;
        check(ClientChatAddress.retry(bound, playInfo.address) == null, "changed displayed address");
        var vanilla = ServerAddress.parse(B);
        series.refusal(vanilla, info(B), false, null, false);
        check(address(series.manual()) == vanilla && ClientChatAddress.consume(vanilla) == null,
                "same host from ordinary login is not a ClientChat ticket");
        System.out.println("ClientChatRetryCheck PASS: change IP/SRV host/port/LAN, PLAY pin, vanilla identity");
    }
}
