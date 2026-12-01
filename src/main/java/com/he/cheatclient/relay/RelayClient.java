package com.he.cheatclient.relay;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Client chat over the same relay the emote mods use. The server is a blind
 * fan-out of binary frames inside a room, so everything here is JSON in a
 * binary frame: text frames are reserved for keepalive and the relay drops them.
 *
 * Presence is peer to peer. Each client announces itself, answers "who" and
 * expires entries it has not heard from, so the relay needs no state at all.
 */
public final class RelayClient {
    public static final RelayClient INSTANCE = new RelayClient();

    private static final int LOG_LIMIT = 200;
    private static final long HEARTBEAT_MS = 30_000L;
    private static final long PRESENCE_TTL_MS = 65_000L;
    private static final int MAX_TEXT = 256;

    public record Line(long time, String from, String text, boolean system) {
    }

    public record Presence(String uuid, String name, String server, String mode,
                           long since, long seen) {
    }

    private final Map<String, Presence> online = new ConcurrentHashMap<>();
    private final Deque<Line> lines = new ArrayDeque<>();

    private HttpClient http;
    private volatile WebSocket socket;
    private volatile String status = "off";
    private volatile long lastHello;

    private String nick = "";
    private String uuid = "";
    private long sessionStart = System.currentTimeMillis();

    private RelayClient() {
    }

    public synchronized String connect(String host, String port, String room, String key,
                                       String nick, String uuid) {
        disconnect();
        this.nick = nick == null || nick.isBlank() ? "anon" : nick.trim();
        this.uuid = uuid == null || uuid.isBlank() ? UUID.randomUUID().toString() : uuid;
        this.sessionStart = System.currentTimeMillis();
        this.status = "connecting";

        String portPart = port == null || port.isBlank() ? "8443" : port.trim();
        String roomPart = room == null || room.isBlank() ? "cheatclient" : room.trim();
        String uri = "wss://" + host.trim() + ":" + portPart + "/ws?room="
                + URLEncoder.encode(roomPart, StandardCharsets.UTF_8);

        try {
            if (http == null) {
                http = HttpClient.newBuilder()
                        .sslContext(trustSelfSigned())
                        .connectTimeout(Duration.ofSeconds(8))
                        .build();
            }
            WebSocket ws = http.newWebSocketBuilder()
                    .header("x-relay-key", key == null ? "" : key)
                    .buildAsync(URI.create(uri), new Listener())
                    .get(15, TimeUnit.SECONDS);
            socket = ws;
            status = "online";
            lastHello = System.currentTimeMillis();
            sendHello();
            sendJson("{\"t\":\"who\"}");
        } catch (Exception error) {
            socket = null;
            status = "offline: " + rootMessage(error);
        }
        return status;
    }

    public synchronized void disconnect() {
        WebSocket ws = socket;
        socket = null;
        if (ws != null) {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
            } catch (RuntimeException ignored) {
                // already closed by the peer
            }
            ws.abort();
        }
        status = "off";
        online.clear();
    }

    public boolean connected() {
        return socket != null;
    }

    public String status() {
        return status;
    }

    public String selfNick() {
        return nick;
    }

    public List<Line> lines() {
        synchronized (lines) {
            return new ArrayList<>(lines);
        }
    }

    public List<Presence> online() {
        List<Presence> list = new ArrayList<>(online.values());
        list.sort(Comparator.comparing(Presence::name, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    /** Liveness: heartbeat plus expiry of peers that went silent. */
    public void tick() {
        if (socket == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastHello >= HEARTBEAT_MS) {
            lastHello = now;
            sendHello();
        }
        online.values().removeIf(p -> now - p.seen() > PRESENCE_TTL_MS);
    }

    public boolean sendChat(String text) {
        if (text == null) {
            return false;
        }
        String body = text.trim();
        if (body.isEmpty() || socket == null) {
            return false;
        }
        if (body.length() > MAX_TEXT) {
            body = body.substring(0, MAX_TEXT);
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("t", "chat");
        payload.addProperty("nick", nick);
        payload.addProperty("uuid", uuid);
        payload.addProperty("text", body);
        payload.addProperty("ts", System.currentTimeMillis());
        if (!sendJson(payload.toString())) {
            return false;
        }
        addLine(new Line(System.currentTimeMillis(), nick, body, false));
        return true;
    }

    private void sendHello() {
        JsonObject payload = new JsonObject();
        payload.addProperty("t", "hello");
        payload.addProperty("nick", nick);
        payload.addProperty("uuid", uuid);
        payload.addProperty("server", currentServer());
        payload.addProperty("mode", currentMode());
        payload.addProperty("since", sessionStart);
        sendJson(payload.toString());
    }

    private boolean sendJson(String json) {
        WebSocket ws = socket;
        if (ws == null) {
            return false;
        }
        try {
            ws.sendBinary(ByteBuffer.wrap(json.getBytes(StandardCharsets.UTF_8)), true);
            return true;
        } catch (RuntimeException error) {
            socket = null;
            status = "offline: " + rootMessage(error);
            return false;
        }
    }

    private void handle(String json) {
        JsonObject object;
        try {
            object = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException malformed) {
            return;
        }
        String type = string(object, "t");
        switch (type) {
            case "hello" -> {
                Presence presence = readPresence(object);
                if (presence != null) {
                    online.put(presence.uuid(), presence);
                }
            }
            case "who" -> sendHello();
            case "bye" -> online.remove(string(object, "uuid"));
            case "chat" -> {
                String from = string(object, "nick");
                String body = string(object, "text");
                if (body == null || body.isEmpty()) {
                    return;
                }
                long ts = object.has("ts") ? object.get("ts").getAsLong() : System.currentTimeMillis();
                addLine(new Line(ts, from == null ? "?" : from, body, false));
                Presence previous = online.get(string(object, "uuid"));
                if (previous != null) {
                    online.put(previous.uuid(), new Presence(previous.uuid(), previous.name(),
                            previous.server(), previous.mode(), previous.since(), System.currentTimeMillis()));
                }
            }
            default -> {
                // Unknown message types belong to another mod sharing the relay.
            }
        }
    }

    private Presence readPresence(JsonObject object) {
        String id = string(object, "uuid");
        String name = string(object, "nick");
        if (id == null || name == null) {
            return null;
        }
        return new Presence(id, name, string(object, "server"), string(object, "mode"),
                object.has("since") ? object.get("since").getAsLong() : System.currentTimeMillis(),
                System.currentTimeMillis());
    }

    private void addLine(Line line) {
        synchronized (lines) {
            lines.addLast(line);
            while (lines.size() > LOG_LIMIT) {
                lines.removeFirst();
            }
        }
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive()
                ? object.get(key).getAsString() : null;
    }

    private static String currentServer() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return "";
        }
        if (client.getCurrentServerEntry() != null) {
            return client.getCurrentServerEntry().address;
        }
        return client.isInSingleplayer() ? "singleplayer" : "";
    }

    private static String currentMode() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return "menu";
        }
        return client.player.isAlive() ? "world" : "dead";
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }

    /** The relay ships a self-signed certificate for its IP; pin nothing here. */
    private static SSLContext trustSelfSigned() throws Exception {
        TrustManager[] managers = {new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        }};
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, managers, new SecureRandom());
        return context;
    }

    private final class Listener implements WebSocket.Listener {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        @Override
        public void onOpen(WebSocket ws) {
            ws.request(1);
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
            byte[] chunk = new byte[data.remaining()];
            data.get(chunk);
            buffer.write(chunk, 0, chunk.length);
            if (last) {
                String text = buffer.toString(StandardCharsets.UTF_8);
                buffer.reset();
                handle(text);
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            // Text frames are keepalive only; the relay never mirrors them.
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            if (socket == ws) {
                socket = null;
                status = "closed";
            }
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            if (socket == ws) {
                socket = null;
                status = "offline: " + rootMessage(error);
            }
        }
    }
}
