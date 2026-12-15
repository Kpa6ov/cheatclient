package com.he.cheatclient.relay;

import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.network.ServerInfo;

import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** The game thread publishes snapshots, never a Minecraft object, to the WebSocket listener. */
public final class ClientChatPresence {
    static final class PlayClock {
        private boolean playing;
        private long previous, elapsed;

        long sample(long nowNanos, boolean active) {
            if (playing) elapsed += Math.max(0, nowNanos - previous);
            previous = nowNanos;
            playing = active;
            return TimeUnit.NANOSECONDS.toMillis(elapsed);
        }
    }

    /** Local explanations must not be sent over the wire (e.g. singleplayer or LAN). */
    private enum Status {
        OFF("Показ выключен"), MENU("В меню"), PAUSED("Игра на паузе"),
        SINGLE("Одиночный мир"), NO_CONNECTION("Нет подключения"),
        NO_INFO("Нет данных о сервере"), PRIVATE("Непубличный адрес"),
        REALM("Сервер Realms"), UNAVAILABLE("Адрес недоступен"), PUBLIC("Адрес доступен");

        final String text;
        Status(String text) { this.text = text; }
    }

    private record Snapshot(long elapsed, String mode, String address, String name, String icon, Status status) {
        boolean optedOut() { return status == Status.OFF && ClientChatTarget.inWorld(mode); }
    }

    private static volatile Snapshot snapshot = new Snapshot(0, "menu", "", "", "", Status.OFF);
    private static volatile long revision;
    private static final PlayClock playClock = new PlayClock();
    private static boolean visible;
    private static byte[] lastIcon;
    private static String lastEncoded = "";
    private static String lastAddress;
    private static String normalized = "";

    private ClientChatPresence() {}

    public static long revision() {
        return revision;
    }

    public static String localStatus() {
        return snapshot.status.text;
    }

    public static void setVisible(boolean value) {
        visible = value;
        if (!value && snapshot.status != Status.OFF) hide(snapshot.elapsed, snapshot.mode, Status.OFF);
    }

    private static void publish(Snapshot next) {
        Snapshot old = snapshot;
        snapshot = next;
        // A clock advance alone should not cause a broadcast on every tick.
        if (!old.mode.equals(next.mode) || !old.address.equals(next.address)
                || !old.name.equals(next.name) || !old.icon.equals(next.icon)
                || old.optedOut() != next.optedOut()) revision++;
    }

    private static void hide(long elapsed, String mode, Status status) {
        lastIcon = null;
        lastEncoded = "";
        lastAddress = null;
        normalized = "";
        publish(new Snapshot(elapsed, mode, "", "", "", status));
    }

    /** Registered independently from module enable/disable, Panic, relay session and active room. */
    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean playing = client != null && client.world != null && client.player != null
                && !(client.currentScreen instanceof GameMenuScreen) && !client.isPaused();
        long elapsed = playClock.sample(System.nanoTime(), playing);
        String mode = !playing ? "menu" : client.player.isAlive() ? "world" : "dead";
        if (!visible) {
            hide(elapsed, mode, Status.OFF);
            return;
        }
        if (!playing) {
            hide(elapsed, mode, client != null && client.world != null ? Status.PAUSED : Status.MENU);
            return;
        }
        if (client.isInSingleplayer()) {
            hide(elapsed, mode, Status.SINGLE);
            return;
        }
        var handler = client.getNetworkHandler();
        if (handler == null || !handler.getConnection().isOpen()) {
            hide(elapsed, mode, Status.NO_CONNECTION);
            return;
        }
        ServerInfo info = client.getCurrentServerEntry();
        if (info == null || info.isLocal() || info.isRealm()) {
            hide(elapsed, mode, info == null ? Status.NO_INFO : info.isRealm() ? Status.REALM : Status.PRIVATE);
            return;
        }
        if (!(handler.getConnection().getAddress() instanceof InetSocketAddress actual) || actual.isUnresolved()) {
            hide(elapsed, mode, Status.UNAVAILABLE);
            return;
        }
        if (!ClientChatTarget.publicIp(actual.getAddress())) {
            hide(elapsed, mode, Status.PRIVATE);
            return;
        }
        if (!Objects.equals(lastAddress, info.address)) {
            lastAddress = info.address;
            normalized = wireAddress(ClientChatTarget.normalize(lastAddress));
        }
        if (normalized.isEmpty()) {
            hide(elapsed, mode, Status.UNAVAILABLE);
            return;
        }
        byte[] icon = info.getFavicon();
        if (icon != null && icon.length > 24 * 1024) icon = null;
        if (!Arrays.equals(lastIcon, icon)) {
            lastIcon = icon == null ? null : icon.clone();
            lastEncoded = ClientChatIcon.encode(lastIcon);
        }
        publish(new Snapshot(elapsed, mode, normalized, label(info.name), lastEncoded, Status.PUBLIC));
    }

    /** Legacy peers and the v1 room relay both cap the address at 255 characters.
     * Only the default port may be elided, never a custom port or part of the host. */
    static String wireAddress(String canonical) {
        if (canonical.length() <= 255) return canonical;
        String suffix = ":25565";
        return canonical.endsWith(suffix) && canonical.length() <= 253 + suffix.length()
                ? canonical.substring(0, canonical.length() - suffix.length()) : "";
    }

    public static String label(String value) {
        if (value == null || value.isBlank()) return "";
        StringBuilder clean = new StringBuilder();
        value.codePoints().limit(64).filter(c -> !Character.isISOControl(c)
                && Character.getType(c) != Character.FORMAT && c != '\u00a7'
                && c != 0x2028 && c != 0x2029).forEach(clean::appendCodePoint);
        return clean.toString().strip();
    }

    public static void write(JsonObject hello) {
        Snapshot now = snapshot;
        hello.addProperty("mode", now.mode);
        hello.addProperty("elapsedPlayMs", now.elapsed);
        writeServer(hello, now.optedOut(), now.address, now.name, now.icon);
    }

    static void writeServer(JsonObject hello, boolean hidden, String address, String name, String icon) {
        hello.addProperty("server", hidden ? "" : address);
        // Legacy readers ignore this optional bit. Do not overload mode or the address fields.
        if (hidden) hello.addProperty("serverHidden", true);
        else hello.remove("serverHidden");
        if (!hidden && !address.isEmpty()) {
            hello.addProperty("serverName", name);
            if (!icon.isEmpty()) hello.addProperty("iconBase64", icon);
            else hello.remove("iconBase64");
        } else {
            hello.remove("serverName");
            hello.remove("iconBase64");
        }
    }

    public static String serverTitle(RelayClient.Presence peer) {
        if (!peer.server().isEmpty()) {
            String name = label(peer.serverName());
            return name.isBlank() ? "Сервер Minecraft" : name;
        }
        if ("menu".equals(peer.mode())) return "В меню";
        return peer.serverHidden() ? "Показ выключен игроком" : "Адрес недоступен";
    }

    public static String duration(long millis) {
        if (millis < 0) return "—";
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis);
        return minutes / 60 + " ч " + minutes % 60 + " мин";
    }
}
