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
        transferAndAccountIsolation();
        transferRetryBudget();
        com.he.cheatclient.gui.ReconnectLayoutCheck.run();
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
        flow.failed(failure, "A");
        flow.automatic(failure, 0, DELAY, 3);
        flow.cancelTimer();
        require(flow.countdown(failure, DELAY, DELAY) == -1, "disable cancels countdown");
        require(flow.automatic(failure, DELAY, DELAY, 3) == null, "re-enable starts fresh delay");
        require("A".equals(flow.manual(failure)), "manual can supersede active timer");
        require(flow.automatic(failure, DELAY * 2, DELAY, 3) == null, "manual cancels old timer");
        flow.joined();
        flow.suppress();
        flow.failed(failure, "A");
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

    private static void transferAndAccountIsolation() {
        var chain = new ReconnectChain<String>();
        var flow = new ReconnectFlow<String>();
        Object entry = new Object(), other = new Object();
        Object user = new Object(), alternate = new Object();
        Object socketA = new Object(), socketB = new Object(), socketC = new Object();
        Object first = new Object(), second = new Object(), failure = new Object();
        String selected = "a.test:25577";
        chain.start(user, entry, () -> socketA, selected);
        flow.begin(first, selected, false);
        require(selected.equals(chain.current(user, null)), "pre-JOIN must keep the original domain");
        require(chain.transfer(alternate, socketA, entry) == null, "foreign owner");
        require(chain.transfer(user, socketB, entry) == null, "foreign connection");
        require(chain.transfer(user, socketA, other) == null, "foreign server entry");
        require(chain.transfer(user, null, entry) == null, "cookie login without a transfer");
        require(chain.bind(socketA, entry), "JOIN through A");
        flow.joined();
        require(selected.equals(chain.current(user, socketA)), "JOIN erased the original address");
        require(chain.current(alternate, socketA) == null && chain.current(user, socketB) == null,
                "a background or switched account inherited A");

        String forwarded = chain.transfer(user, socketA, entry);
        require(selected.equals(forwarded), "a legitimate A -> B transfer must keep A");
        chain.start(user, entry, () -> socketB, forwarded);
        flow.begin(second, forwarded, true);
        require(chain.retired(socketA) && !chain.matches(socketA, entry), "late callback from A");
        require(chain.matches(socketB, entry), "B not bound");
        require(chain.bind(socketB, entry), "JOIN through B");
        flow.joined();
        require(selected.equals(chain.current(user, socketB)), "PLAY on B retargeted the origin");
        require(selected.equals(chain.current(user, null)), "reconfiguration lost A without PLAY");
        flow.failed(failure, chain.current(user, null));
        require(selected.equals(flow.manual(failure)) && flow.manual(failure) == null,
                "manual retry from reconfiguration must consume exactly one A");

        chain.start(user, other, () -> socketC, "c.test:25578");
        flow.begin(first, chain.current(user, null), false);
        flow.screenChanged(first, failure, true, false);
        require(chain.retired(socketB) && chain.transfer(user, socketB, entry) == null, "late B transfer revived A");
        require("c.test:25578".equals(flow.manual(failure)), "manual entry C must replace A before JOIN");
        chain.clear();
        require(chain.current(user, null) == null && chain.retired(socketC), "voluntary exit kept C");
        chain.start(user, entry, () -> socketA, selected);
        chain.start(user, other, () -> socketB, null);
        require(chain.current(user, null) == null, "unsupported LAN/Realm login reused A");
        System.out.println("ReconnectChain: A -> B -> CONFIGURATION -> A, C replaces A, stale/foreign/unsupported blocked");
    }

    private static void transferRetryBudget() {
        var flow = new ReconnectFlow<String>();
        Object attempt = new Object(), failure = new Object();
        flow.begin(attempt, "A", false);
        flow.screenChanged(attempt, failure, true, false);
        for (int i = 0; i < 2; i++) {
            require(flow.automatic(failure, 0, DELAY, 2) == null, "timer started prematurely");
            require("A".equals(flow.automatic(failure, DELAY, DELAY, 2)), "missing retry before cap");
            flow.begin(attempt, "A", true);
            flow.joined(); // short-lived forwarding lobby
            flow.begin(attempt, "A", true);
            flow.failed(failure, "A");
        }
        require(flow.automatic(failure, 0, DELAY, 2) == null
                && flow.automatic(failure, DELAY, DELAY, 2) == null, "A -> B loop bypassed limit");
        flow.joined();
        flow.settled(); // ordinary successful game
        flow.failed(failure, "A");
        require(flow.automatic(failure, 0, DELAY, 2) == null
                && "A".equals(flow.automatic(failure, DELAY, DELAY, 2)), "loaded game must restore budget");
        System.out.println("Transfer countdown: 2 attempts, cap retained across forwarded joins, loaded game resets");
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
