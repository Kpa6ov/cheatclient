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

    private record Snapshot(long elapsed, String mode, String address, String name, String icon) {}
    private static volatile Snapshot snapshot = new Snapshot(0, "menu", "", "", "");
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

    public static void setVisible(boolean value) {
        visible = value;
        if (!value && !snapshot.address.isEmpty()) hide(snapshot.elapsed, snapshot.mode);
    }

    private static void publish(Snapshot next) {
        Snapshot old = snapshot;
        snapshot = next;
        // A clock advance alone should not cause a broadcast on every tick.
        if (!old.mode.equals(next.mode) || !old.address.equals(next.address)
                || !old.name.equals(next.name) || !old.icon.equals(next.icon)) revision++;
    }

    private static void hide(long elapsed, String mode) {
        lastIcon = null;
        lastEncoded = "";
        lastAddress = null;
        normalized = "";
        publish(new Snapshot(elapsed, mode, "", "", ""));
    }

    /** Registered independently from module enable/disable, Panic, relay session and active room. */
    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean playing = client != null && client.world != null && client.player != null
                && !(client.currentScreen instanceof GameMenuScreen) && !client.isPaused();
        long elapsed = playClock.sample(System.nanoTime(), playing);
        String mode = !playing ? "menu" : client.player.isAlive() ? "world" : "dead";
        if (!playing || !visible || client.isInSingleplayer() || client.getNetworkHandler() == null) {
            hide(elapsed, mode);
            return;
        }
        ServerInfo info = client.getCurrentServerEntry();
        var connection = client.getNetworkHandler().getConnection();
        if (info == null || info.isLocal() || info.isRealm() || !connection.isOpen()
                || !(connection.getAddress() instanceof InetSocketAddress actual)
                || !ClientChatTarget.publicIp(actual.getAddress())) {
            hide(elapsed, mode);
            return;
        }
        if (!Objects.equals(lastAddress, info.address)) {
            lastAddress = info.address;
            normalized = ClientChatTarget.normalize(lastAddress);
        }
        if (normalized.isEmpty()) {
            hide(elapsed, mode);
            return;
        }
        byte[] icon = info.getFavicon();
        if (icon != null && icon.length > 24 * 1024) icon = null;
        if (!Arrays.equals(lastIcon, icon)) {
            lastIcon = icon == null ? null : icon.clone();
            lastEncoded = ClientChatIcon.encode(lastIcon);
        }
        publish(new Snapshot(elapsed, mode, normalized, label(info.name), lastEncoded));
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
        hello.addProperty("server", now.address);
        if (!now.address.isEmpty()) {
            hello.addProperty("serverName", now.name);
            if (!now.icon.isEmpty()) hello.addProperty("iconBase64", now.icon);
            else hello.remove("iconBase64");
        } else {
            hello.remove("serverName");
            hello.remove("iconBase64");
        }
    }

    public static String duration(long millis) {
        if (millis < 0) return "—";
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis);
        return minutes / 60 + " ч " + minutes % 60 + " мин";
    }
}
