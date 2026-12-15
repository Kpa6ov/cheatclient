package com.he.cheatclient.relay;

import com.google.gson.JsonObject;

/** Wire-level presence contract. No Minecraft instance, DNS, sockets, or account are used. */
public final class ClientChatVisibilityCheck {
    private static final String DOMAIN = "game.example.org:24444";
    private static final String IP = "8.8.8.8:25590"; // Inert fixture; never resolved or contacted.
    private static final String NAME = "Тестовый сервер";
    private static final String ICON = "sample";
    private static final long NOW = 123456;

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static RelayClient.Presence received(JsonObject packet) {
        return RelayClient.readPresence(packet, "peer", "Player", NOW);
    }

    private static void blank(RelayClient.Presence peer, boolean explicit) {
        require(peer.server().isEmpty() && peer.serverName().isEmpty() && peer.iconBase64().isEmpty(),
                "hidden data must not survive parsing");
        require(peer.serverHidden() == explicit, "unknown is not an opt-out");
        String expected = explicit ? "Показ выключен игроком" : "Адрес недоступен";
        require(ClientChatPresence.serverTitle(peer).equals(expected), "card: " + expected);
    }

    private static void pair(boolean a, boolean b) {
        JsonObject left = new JsonObject(), right = new JsonObject();
        left.addProperty("mode", "world");
        right.addProperty("mode", "dead");
        ClientChatPresence.writeServer(left, !a, DOMAIN, NAME, ICON);
        ClientChatPresence.writeServer(right, !b, IP, NAME, ICON);
        RelayClient.Presence fromA = received(left), fromB = received(right);
        require(fromA.server().equals(a ? DOMAIN : "") && fromB.server().equals(b ? IP : ""),
                "independent switches");
        if (!a) blank(fromA, true);
        if (!b) blank(fromB, true);
        if (a) require(fromA.serverName().equals(NAME) && fromA.iconBase64().equals(ICON), "visible domain");
        if (b) require(fromB.serverName().equals(NAME) && fromB.iconBase64().equals(ICON), "visible IP");
    }

    public static void main(String[] args) {
        for (int mask = 0; mask < 4; mask++) pair((mask & 1) != 0, (mask & 2) != 0);
        JsonObject hello = new JsonObject();
        hello.addProperty("mode", "world");
        hello.addProperty("elapsedPlayMs", 5678);
        ClientChatPresence.writeServer(hello, false, DOMAIN, NAME, ICON);
        RelayClient.Presence first = received(hello);
        var target = new ClientChatTarget("public", 1, "peer", first.server(), NOW);
        require(target.current("public", 1, "self", "", first.uuid(), first.server(), first.mode(), NOW, NOW),
                "initial public target");
        ClientChatPresence.writeServer(hello, true, DOMAIN, NAME, ICON);
        require(!hello.has("serverName") && !hello.has("iconBase64") && hello.get("server").getAsString().isEmpty(),
                "opt-out removes stale fields on wire");
        var withdrawn = received(hello);
        blank(withdrawn, true);
        require(withdrawn.elapsedPlayMs() == 5678 && withdrawn.mode().equals("world"), "elapsed and mode unchanged");
        require(!target.current("public", 1, "self", "", withdrawn.uuid(), withdrawn.server(),
                withdrawn.mode(), NOW, NOW), "revoked target cannot be confirmed");
        hello.remove("serverHidden"); // Legacy client or a projecting relay.
        blank(received(hello), false);
        hello.addProperty("serverHidden", "true");
        blank(received(hello), false);
        hello.addProperty("serverHidden", true);
        hello.addProperty("server", DOMAIN);
        hello.addProperty("serverName", NAME);
        hello.addProperty("iconBase64", ICON);
        blank(received(hello), true);
        ClientChatPresence.writeServer(hello, false, IP, NAME, "");
        require(!hello.has("serverHidden") && !hello.has("iconBase64"), "no stale opt-out or icon");
        require(received(hello).server().equals(IP) && !target.current("public", 1, "self", "", "peer",
                IP, "world", NOW, NOW), "changed target must be re-approved");
        ClientChatPresence.writeServer(hello, false, "", NAME, ICON);
        blank(received(hello), false);
        require(!hello.has("serverHidden") && !hello.has("serverName") && !hello.has("iconBase64"),
                "unavailable is neutral and carries no details");
        for (String invalid : new String[] {"192.168.10.2:25565", "pc.lan", "127.0.0.1", "localhost:25565"}) {
            hello.addProperty("server", invalid);
            hello.addProperty("serverName", NAME);
            hello.addProperty("iconBase64", ICON);
            blank(received(hello), false);
        }
        // The relay strips values longer than 255. Reconstruct the default port without clipping.
        for (int length = 246; length <= 253; length++) {
            String prefix = ("a".repeat(63) + ".").repeat(3);
            String host = prefix + "b".repeat(length - prefix.length() - 12) + ".example.org";
            String canonical = ClientChatTarget.normalize(host);
            String wire = ClientChatPresence.wireAddress(canonical);
            require(wire.length() <= 255 && !wire.isEmpty(), "wire size " + length);
            ClientChatPresence.writeServer(hello, false, wire, NAME, ICON);
            require(received(hello).server().equals(host + ":25565"), "lossless host " + length);
            String custom = host + ":24444";
            String customWire = ClientChatPresence.wireAddress(custom);
            require(customWire.equals(custom.length() > 255 ? "" : custom), "never substitute a custom port");
        }
        hello.addProperty("server", DOMAIN);
        hello.addProperty("mode", "menu");
        var menu = received(hello);
        require(menu.server().isEmpty() && menu.serverName().isEmpty() && menu.iconBase64().isEmpty()
                && ClientChatPresence.serverTitle(menu).equals("В меню"), "menu has no public target");
        blank(new RelayClient.Presence("peer", "Old", "", "world", 0, NOW), false);
        System.out.println("ClientChatVisibilityCheck PASS: 4 combinations, domain/IP, withdrawal, "
                + "metadata clearing, changed target, legacy/filtered relay, private addresses and menu");
    }
}
