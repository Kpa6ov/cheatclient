package com.he.cheatclient.relay;

import com.google.gson.JsonObject;
import net.minecraft.client.network.ServerAddress;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/** Standalone checks. Socket fixtures bind to loopback only; no real server or account is involved. */
public final class ClientChatPresenceCheck {
    private static final long NOW = 200_000;
    private static final String ROOM = "group-a";
    private static final String A = "a.example.org:25565", B = "b.example.org:25566";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        var clock = new ClientChatPresence.PlayClock();
        long s = 1_000_000_000L;
        clock.sample(0, false);
        check(clock.sample(500 * s, true) == 0, "title menu");
        check(clock.sample(510 * s, true) == 10_000, "world");
        check(clock.sample(520 * s, false) == 20_000, "room / relay / Panic cannot reset clock");
        check(clock.sample(540 * s, true) == 20_000, "paused menu");
        check(clock.sample(550 * s, false) == 30_000, "second world");
        check("1 ч 2 мин".equals(ClientChatPresence.duration(3_720_000)), "hour formatting");
        var old = new RelayClient.Presence("old", "legacy", A, "world", 1, NOW);
        check("—".equals(ClientChatPresence.duration(old.elapsedPlayMs())), "legacy since must not appear as playtime");
        JsonObject hidden = new JsonObject();
        hidden.addProperty("server", A);
        hidden.addProperty("serverName", "stale");
        hidden.addProperty("iconBase64", "stale");
        ClientChatPresence.setVisible(false);
        ClientChatPresence.write(hidden);
        check(hidden.get("server").getAsString().isEmpty() && !hidden.has("serverName") && !hidden.has("iconBase64"),
                "no stale details in hidden presence");
        check(ClientChatPresence.label("Имя\n\u202Eигрока").equals("Имяигрока"), "no bidi or newline");
        check(ClientChatPresence.label("Н".repeat(900)).length() == 64, "long nickname");
        for (String invalid : new String[] {"", "localhost:25565", "mc.local", "mc.home.arpa", "pc.lan", "lan",
                "127.1", "127.0.0.1:12", "10.0.0.1", "100.85.19.1", "169.254.0.1", "172.20.21.1", "192.168.1.1",
                "[::1]", "[ff02::1]:44", "[fd00::1]", "[::ffff:127.0.0.1]", "[fe80::1%12]", "[64:ff9b::a00:1]",
                "a.example.org:65536", "a.example.org:0", "a.example.org:1:2", "a.example.org:", "https://a.example.org",
                "a.example.org/u", "user@example.org", "foo..org", "ex ample.org", "99.99.99.999", "2130706433"}) {
            check(ClientChatTarget.normalize(invalid).isEmpty(), "invalid endpoint: " + invalid);
        }
        check(A.equals(ClientChatTarget.normalize("A.EXAMPLE.ORG")), "canonical port");
        check("[2606:4700:4700::1111]:25565".equals(ClientChatTarget.normalize("[2606:4700:4700::1111]")), "IPv6");
        check(ClientChatTarget.normalize("игра.рф:777").startsWith("xn--"), "IDN display");
        check(ClientChatIcon.decode("https://example.org/icon.png") == null, "URL is not an icon");
        check(ClientChatIcon.decode("A".repeat(32769)) == null, "base64 bound");
        check(ClientChatIcon.encode(new byte[24 * 1024 + 1]).isEmpty(), "outgoing icon bound");
        check(ClientChatIcon.encode(png(65)).isEmpty(), "icon dimensions");
        byte[] raw = png(64);
        check(ClientChatIcon.decode(ClientChatIcon.encode(raw)) != null, "64x64 icon");
        raw[33] ^= 1;
        check(ClientChatIcon.decode(Base64.getEncoder().encodeToString(raw)) == null, "bad PNG checksum or length");

        var target = new ClientChatTarget(ROOM, 7, "player", B, NOW);
        check(target.current(ROOM, 7, "me", A, "player", B, "world", NOW, NOW), "valid request");
        check(!target.current(ROOM, 7, "me", A, "player", B, "menu", NOW, NOW), "player in menu");
        check(!target.current(ROOM, 7, "me", A, "player", "", "world", NOW, NOW), "hidden");
        check(!target.current(ROOM, 7, "player", A, "player", B, "world", NOW, NOW), "self");
        check(!target.current(ROOM, 7, "me", B, "player", B, "world", NOW, NOW), "same destination");
        check(!target.current(ROOM, 7, "me", A, "player", A, "world", NOW, NOW), "changed target");
        check(!target.current(ROOM, 7, "me", A, "player", B, "world", NOW - 65_001, NOW), "stale presence");
        check(!target.current(ROOM, 7, "me", A, "player", B, "world", NOW + 66_000, NOW + 66_000), "expired dialog");
        check(!target.current("other", 7, "me", A, "player", B, "world", NOW, NOW), "room changed");
        check(!target.current(ROOM, 8, "me", A, "player", B, "world", NOW, NOW), "session changed");
        check(!target.current(ROOM, 7, "me", A, "other", B, "world", NOW, NOW), "player changed");
        tickets();
        localSwitch(target);
        System.out.println("ClientChatPresenceCheck PASS: play clock, legacy, privacy, sanitization, icons, join guards, address tickets");
    }

    private static byte[] png(int size) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "PNG", out);
        return out.toByteArray();
    }

    private static void tickets() throws Exception {
        // Construct synthetic InetAddresses, never resolve the test domain or contact this address.
        ServerAddress request = ServerAddress.parse(B);
        InetAddress ip = InetAddress.getByAddress("b.example.org", new byte[]{8, 8, 8, 8});
        InetSocketAddress endpoint = new InetSocketAddress(ip, 25566);
        long now = System.nanoTime();
        check(!ClientChatAddress.remember(request, new InetSocketAddress(InetAddress.getLoopbackAddress(), 25566), now),
                "LAN resolution");
        check(!ClientChatAddress.remember(request, new InetSocketAddress(ip, 12345), now), "changed SRV port");
        var changed = new InetSocketAddress(InetAddress.getByAddress("other.example.org", ip.getAddress()), 25566);
        check(!ClientChatAddress.remember(request, changed, now), "changed SRV hostname");
        check(ClientChatAddress.remember(request, endpoint, now), "approval");
        check(ClientChatAddress.consume(ServerAddress.parse(B)) == null, "unrelated equal requests remain vanilla");
        check(ClientChatAddress.consume(request).orElseThrow().getInetSocketAddress().equals(endpoint), "exact endpoint");
        check(ClientChatAddress.consume(request).isEmpty(), "consumed request never reruns DNS");
        var stale = ServerAddress.parse(B);
        check(ClientChatAddress.remember(stale, endpoint, now - TimeUnit.SECONDS.toNanos(16)), "stale fixture");
        check(ClientChatAddress.consume(stale).isEmpty(), "expired request never reruns DNS");
    }

    private static void localSwitch(ClientChatTarget target) throws Exception {
        // Exercise the production decision against two loopback TCP doubles; not a Minecraft login.
        InetAddress loopback = InetAddress.getLoopbackAddress();
        try (var a = new ServerSocket(0, 1, loopback); var b = new ServerSocket(0, 1, loopback);
             var clientA = new Socket(loopback, a.getLocalPort()); var peerA = a.accept()) {
            peerA.setSoTimeout(2000);
            b.setSoTimeout(2000);
            check(!ClientChatTarget.publicIp(loopback), "fixture IP never accepted in production");
            check(!target.current(ROOM, 7, "me", A, "player", "changed.example.org", "world", NOW, NOW), "reject change");
            clientA.getOutputStream().write(1);
            check(peerA.getInputStream().read() == 1, "origin still connected");
            if (target.current(ROOM, 7, "me", A, "player", B, "world", NOW, NOW)) {
                clientA.close();
                check(peerA.getInputStream().read() == -1, "A closed before B");
                try (var clientB = new Socket(loopback, b.getLocalPort()); var peerB = b.accept()) {
                    peerB.setSoTimeout(2000);
                    clientB.getOutputStream().write(2);
                    check(peerB.getInputStream().read() == 2, "B connected");
                }
            } else throw new AssertionError("B was not approved");
        }
        System.out.println("Local TCP doubles: rejected address change kept A; approved A -> B. Not a game login.");
    }
}
