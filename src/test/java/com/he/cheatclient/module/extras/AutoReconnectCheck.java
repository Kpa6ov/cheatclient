package com.he.cheatclient.module.extras;

import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.TimeUnit;

/** Profile checks, run explicitly as a Java main after Gradle testClasses. */
public final class AutoReconnectCheck {
    private static final long DELAY = TimeUnit.SECONDS.toNanos(3);

    public static void main(String[] args) throws Exception {
        initialRefusal();
        staleAndCancellation();
        timersAndSuppression();
        loopbackRefusal();
        System.out.println("AutoReconnectCheck: all scenarios passed");
    }

    private static void initialRefusal() {
        var flow = new ReconnectFlow<String>();
        Object connecting = new Object();
        Object failure = new Object();
        flow.begin(connecting, "B", false);
        flow.screenChanged(connecting, failure, true, false);
        flow.screenChanged(failure, failure, true, false); // same screen, including repeat initialization
        require("B".equals(flow.manual(failure)), "first refusal before JOIN must retry B");
        require(flow.manual(failure) == null, "double click must not send a second attempt");
        require(flow.automatic(failure, DELAY * 2, DELAY, 3) == null, "popped target must not auto-send");
        System.out.println("Synthetic initial refusal with automation off: before click=1, click delta=1, duplicate=0");
    }

    private static void staleAndCancellation() {
        var flow = new ReconnectFlow<String>();
        Object a = new Object();
        Object b = new Object();
        Object failure = new Object();
        Object menu = new Object();
        flow.begin(a, "A", false);
        flow.joined();
        flow.begin(b, "B", false);
        flow.screenChanged(a, new Object(), true, false); // not B's origin
        flow.screenChanged(b, failure, true, false);
        require("B".equals(flow.manual(failure)), "A visited then B refused must retry only B");
        flow.begin(b, "B", false);
        flow.screenChanged(b, menu, false, false);
        flow.screenChanged(menu, failure, true, false);
        require(flow.manual(failure) == null, "failure appearing after cancel must not revive target");
        flow.begin(b, "B", false);
        flow.screenChanged(b, failure, true, false);
        flow.screenChanged(failure, menu, false, false);
        flow.screenChanged(menu, failure, true, false);
        require(flow.manual(failure) == null, "menu must invalidate previous screen identity");
        flow.begin(b, null, false);
        flow.screenChanged(b, failure, true, false);
        require(!flow.hasTarget(failure), "unknown or unsupported host must not reuse old target");
        var prompt = new Object();
        flow.begin(b, "B", false);
        flow.screenChanged(b, prompt, false, true);
        flow.screenChanged(prompt, b, false, false);
        flow.screenChanged(b, failure, true, false);
        require("B".equals(flow.manual(failure)), "a confirmation dialog must not lose the attempt");
        flow.begin(b, "B", false);
        flow.screenChanged(b, prompt, false, true);
        flow.screenChanged(prompt, menu, false, false);
        flow.screenChanged(menu, failure, true, false);
        require(!flow.hasTarget(failure), "leaving confirmation for the menu must invalidate the attempt");
        System.out.println("Synthetic lifecycle: A → B, cancel, menu/reopen and unknown target passed");
    }

    private static void timersAndSuppression() {
        for (int limit : new int[]{0, 1, 3}) {
            var flow = new ReconnectFlow<String>();
            Object origin = new Object();
            Object failure = new Object();
            flow.begin(origin, "B", false);
            flow.screenChanged(origin, failure, true, false);
            int expected = limit == 0 ? 12 : limit;
            for (int i = 0; i < expected; i++) {
                require(flow.automatic(failure, 0, DELAY, limit) == null, "schedule only");
                require(flow.countdown(failure, 1, DELAY) == 3, "ceil countdown");
                require(flow.automatic(failure, DELAY - 1, DELAY, limit) == null, "must not run early");
                require("B".equals(flow.automatic(failure, DELAY, DELAY, limit)), "due retry");
                require(flow.automatic(failure, DELAY, DELAY, limit) == null, "must not double-send");
                flow.begin(origin, "B", true);
                flow.screenChanged(origin, failure, true, false);
            }
            if (limit > 0) {
                flow.automatic(failure, 0, DELAY, limit);
                require(flow.automatic(failure, DELAY, DELAY, limit) == null, "attempt limit across retry screens");
            }
        }
        var flow = new ReconnectFlow<String>();
        Object origin = new Object();
        Object failure = new Object();
        flow.playFailed(failure, "A");
        flow.automatic(failure, 0, DELAY, 3);
        flow.cancelTimer();
        require(flow.countdown(failure, DELAY, DELAY) == -1, "disable cancels countdown");
        require(flow.automatic(failure, DELAY, DELAY, 3) == null, "re-enable starts fresh delay");
        require("A".equals(flow.manual(failure)), "manual can supersede active timer");
        require(flow.automatic(failure, DELAY * 2, DELAY, 3) == null, "manual cancels old timer");
        flow.joined();
        flow.suppress();
        flow.playFailed(failure, "A");
        flow.cancelTimer();
        require(flow.automatic(failure, 0, DELAY, 0) == null, "AutoLog suppression through toggle");
        require(flow.automatic(failure, DELAY, DELAY, 0) == null, "AutoLog suppression stays");
        require("A".equals(flow.manual(failure)), "explicit retry remains possible after AutoLog");
        flow.begin(origin, "A", true);
        flow.screenChanged(origin, failure, true, false);
        require(flow.automatic(failure, DELAY * 2, DELAY, 0) == null, "AutoLog still blocks auto after manual failure");
        flow.begin(origin, "B", false);
        flow.screenChanged(origin, failure, true, false);
        flow.automatic(failure, 0, DELAY, 1);
        require("B".equals(flow.automatic(failure, DELAY, DELAY, 1)), "fresh navigation starts a new series");
        System.out.println("Synthetic countdown, limits 0/1/3, toggle, manual vs timer, and AutoLog passed");
    }

    private static void loopbackRefusal() throws Exception {
        var flow = new ReconnectFlow<InetSocketAddress>();
        InetAddress loopback = InetAddress.getLoopbackAddress();
        int port;
        try (ServerSocket reserved = new ServerSocket(0, 1, loopback)) {
            port = reserved.getLocalPort();
        }
        var address = new InetSocketAddress(loopback, port);
        Object origin = new Object();
        Object failure = new Object();
        flow.begin(origin, address, false);
        require(refused(address), "initial loopback TCP refusal");
        flow.screenChanged(origin, failure, true, false);
        var retry = flow.manual(failure);
        require(address.equals(retry) && refused(retry), "one second TCP refusal to same endpoint");
        require(flow.manual(failure) == null, "no third connection after double click");
        System.out.println("Loopback TCP smoke (not Minecraft): initial refusal=1, manual refusal=1, duplicates=0");
    }

    private static boolean refused(InetSocketAddress target) throws Exception {
        try (Socket client = new Socket()) {
            client.connect(target, 1000);
            return false;
        } catch (ConnectException expected) {
            return true;
        }
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
