package com.he.cheatclient.relay;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Offline by default. Local WSS integration is opt-in and hardwired to loopback. */
public final class ClientChatRoomsCheck {
    private static void ensure(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void await(BooleanSupplier ok, String step) throws Exception {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!ok.getAsBoolean()) {
            if (System.nanoTime() >= end) throw new AssertionError("timeout: " + step);
            Thread.sleep(25);
        }
    }

    private static void start(RelayClient client, String port, String id) {
        client.connect("127.0.0.1", port, "test", System.getenv("CC_TEST_KEY"), id, id);
    }

    public static void main(String[] args) throws Exception {
        RelayClient a = new RelayClient(), b = new RelayClient(), c = new RelayClient();
        String pass = UUID.randomUUID().toString();
        ensure(!a.groupsAvailable() && a.view().rooms().size() == 1, "initial state");
        ensure(!a.selectRoom("missing") && !a.leaveGroup("public"), "non-member");
        ensure(!a.createGroup("Alpha", pass) && !a.joinGroup("Alpha", pass), "fail closed");
        ensure(!a.sendChat("private", "text") && !a.sendChat("test"), "offline");
        long initial = a.sessionVersion();
        a.disconnect();
        ensure(a.sessionVersion() != initial && a.activeRoom().equals("public"), "invalidate authorization");
        ensure(new RelayClient.Presence("A","A","","menu",0,0).elapsedPlayMs() == -1, "legacy clock");
        System.out.println("PASS: default public, offline credentials denied, no implicit private send, legacy presence");
        if (args.length != 2) return;
        try {
            String port = args[1];
            start(a, port, "A");
            if (args[0].equals("reject")) {
                await(() -> a.status().contains("TLS"), "unknown certificate rejected");
                ensure(!a.connected() && !a.joinGroup("Alpha", pass), "no TLS fallback");
                System.out.println("PASS: unknown certificate, no fallback");
                return;
            }
            if (args[0].equals("legacy")) {
                await(() -> a.connected() && a.groupStatus().contains("недоступны"), "old relay");
                ensure(!a.groupsAvailable() && !a.createGroup("Alpha", pass) && !a.joinGroup("Alpha", pass),
                        "no credentials to old server");
                start(b, port, "B");
                await(() -> b.connected() && b.groupStatus().contains("недоступны"), "second legacy client");
                ensure(a.sendChat("public", "обычный чат"), "legacy public");
                await(() -> !b.lines().isEmpty() && b.lines().getFirst().text().equals("обычный чат"), "legacy delivery");
                System.out.println("PASS: legacy public remains; private credentials blocked");
                return;
            }
            start(b, port, "B");
            start(c, port, "C");
            await(() -> a.groupsAvailable() && b.groupsAvailable() && c.groupsAvailable(), "verified handshake");
            AtomicInteger fromA = new AtomicInteger(), fromOthers = new AtomicInteger();
            b.setIncomingListener(line -> {
                if (line.senderId().equals("A")) fromA.incrementAndGet();
                else fromOthers.incrementAndGet();
            });
            ensure(a.sendChat("public", "&a&lОбщий&r"), "public send");
            await(() -> b.lines().size() == 1 && c.lines().size() == 1 && fromA.get() == 1, "public payload");
            ensure(b.lines().getFirst().text().equals("&a&lОбщий&r"), "body intact");
            b.markRead("public");
            ensure(a.createGroup("Север", pass), "create north");
            await(() -> a.rooms().size() == 2, "north");
            String north = a.activeRoom();
            ensure(c.createGroup("Юг", pass), "create south");
            await(() -> c.rooms().size() == 2, "south");
            ensure(!north.equals(c.activeRoom()), "different rooms");
            ensure(b.joinGroup("Север", "wrong-1234"), "rejected request");
            await(() -> !b.groupPending(), "bad password");
            ensure(b.rooms().size() == 1 && b.groupStatus().contains("Неверное"), "no access");
            ensure(b.joinGroup("Север", pass), "join");
            await(() -> north.equals(b.activeRoom()) && b.online().size() == 1 && a.online().size() == 1,
                    "private presence");
            ensure(b.selectRoom("public") && !b.sendChat(north, "draft"), "changed-room draft rejected");
            ensure(a.sendChat(north, "&bПривет &oмир&r"), "private send");
            await(() -> fromA.get() == 2 && b.rooms().getLast().unread() == 1, "one private callback");
            ensure(b.lines().size() == 1 && b.selectRoom(north) && b.lines().size() == 1
                    && b.lines().getFirst().text().equals("&bПривет &oмир&r"), "separate histories");
            ensure(b.viewReading("public", b.sessionVersion()).rooms().getLast().unread() == 1, "wrong room not read");
            ensure(b.viewReading(north, b.sessionVersion() - 1).rooms().getLast().unread() == 1, "old view not read");
            var snapshot = b.viewReading(north, b.sessionVersion());
            ensure(snapshot.lines().size() == 1 && snapshot.rooms().getLast().unread() == 1, "atomic read shows original unread count");
            ensure(b.rooms().getLast().unread() == 0 && c.lines().isEmpty() && c.online().isEmpty(), "isolation");
            ensure(b.leaveGroup(north) && b.lastChangeWasLeave() && !b.sendChat(north, "draft"), "leave");
            await(() -> a.online().isEmpty(), "membership release");
            ensure(b.joinGroup("Север", pass), "rejoin");
            await(() -> b.activeRoom().equals(north), "member again");
            b.disconnect();
            await(() -> a.online().isEmpty(), "disconnected");
            start(b, port, "B");
            await(b::groupsAvailable, "reconnected");
            ensure(b.rooms().size() == 1 && !b.sendChat(north, "draft") && b.lines().isEmpty(), "no downgrade");
            ensure(fromA.get() == 2 && fromOthers.get() == 0, "no repeats");
            System.out.println("PASS: three Java clients, public and two groups, credential rejection, real WSS " +
                    "presence/history/unread isolation, formatted messages, authenticated leave/rejoin and reconnect");
        } finally {
            a.disconnect();
            b.disconnect();
            c.disconnect();
        }
    }
}
