package com.he.cheatclient.relay;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.net.ssl.SSLException;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

/**
 * Independent sockets: the legacy binary bus has NO privilege to issue a group
 * response. Only verified TLS + negotiated v1 + a server ready event on the
 * separate group path allow credentials. Nothing is replayed on reconnect.
 */
public final class RelayClient {
    public static final String PUBLIC = "public";
    private static final String V1 = "clientchat.groups.v1";
    private static final int MAX_TEXT = 256, MAX_FRAME = 40 * 1024;
    private static final long HEARTBEAT_MS = 30_000, PRESENCE_TTL_MS = 65_000;
    private static final String UNAVAILABLE = "Группы недоступны на этом сервере";
    public static final RelayClient INSTANCE = new RelayClient();

    public record Line(long time, String from, String text, boolean system,
                       String roomId, String id, String senderId) {
        public Line(long time, String from, String text, boolean system) {
            this(time, from, text, system, PUBLIC, "", "");
        }
    }

    public record Presence(String uuid, String name, String server, String mode, long since,
                           long seen, long elapsedPlayMs, String serverName, String iconBase64, boolean serverHidden) {
        public Presence {
            // A hidden/invalid peer must not leave a usable target or a stale icon anywhere in the UI.
            server = !serverHidden && ClientChatTarget.inWorld(mode) ? ClientChatTarget.normalize(server) : "";
            if (server.isEmpty()) {
                serverName = "";
                iconBase64 = "";
            }
        }
        public Presence(String uuid, String name, String server, String mode, long since, long seen,
                        long elapsedPlayMs, String serverName, String iconBase64) {
            this(uuid, name, server, mode, since, seen, elapsedPlayMs, serverName, iconBase64, false);
        }
        public Presence(String uuid, String name, String server, String mode, long since, long seen) {
            this(uuid, name, server, mode, since, seen, -1, "", "");
        }
    }

    public record Room(String id, String name, boolean privateRoom, int unread) {}
    private static final class Conversation {
        final String id, name;
        final ArrayDeque<Line> lines = new ArrayDeque<>();
        final Map<String, Presence> peers = new LinkedHashMap<>();
        int unread;
        Conversation(String id, String name) { this.id = id; this.name = name; }
        Room summary() { return new Room(id, name, !PUBLIC.equals(id), unread); }
        void add(Line line) {
            if (lines.size() >= 200) lines.removeFirst();
            lines.addLast(line);
        }
    }

    private final Map<String, Conversation> channels = new LinkedHashMap<>();
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private String nick = "", uuid = "", active = PUBLIC, status = "Выключено", groupStatus = UNAVAILABLE;
    private long epoch, version, sessionStart, lastHello, presenceRevision, requestAt;
    private Listener legacy, groups;
    private boolean ready, pending, explicitLeave;
    private String pendingId = "";
    private long successfulJoins;
    private Consumer<Line> incoming;

    RelayClient() { channels.put(PUBLIC, new Conversation(PUBLIC, "Общий")); }

    public synchronized String connect(String host, String port, String room, String key,
                                       String nick, String uuid) {
        disconnect();
        this.nick = nick == null || nick.isBlank() ? "anon" : nick.trim();
        this.uuid = uuid == null || uuid.isBlank() ? UUID.randomUUID().toString() : uuid;
        sessionStart = System.currentTimeMillis();
        status = "Подключение…";
        groupStatus = "Проверка поддержки групп…";
        try {
            String name = host.trim();
            int number = port == null || port.isBlank() ? 8443 : Integer.parseInt(port.trim());
            if (number < 1 || number > 65535 || name.isEmpty() || name.contains("%")
                    || !safe(this.nick, 64) || !safe(this.uuid, 64)) throw new IllegalArgumentException();
            URI base = new URI("wss", null, name, number, "/ws", null, null);
            if (base.getHost() == null || !base.getHost().equalsIgnoreCase(name)
                    || base.getRawUserInfo() != null) throw new IllegalArgumentException();
            String publicBus = room == null || room.isBlank() ? "cheatclient" : room.trim();
            URI bus = URI.create(base + "?room=" + URLEncoder.encode(publicBus, StandardCharsets.UTF_8));
            HttpClient http = RelayTrust.client(name);
            String relayKey = key == null ? "" : key;
            Listener current = legacy = new Listener(false);
            http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).header("x-relay-key", relayKey)
                    .buildAsync(bus, current).whenComplete((ws,error) -> {
                        synchronized (RelayClient.this) {
                            if (!current.current()) return;
                            if (error != null) { current.fail(error); return; }
                            Listener secure = groups = new Listener(true);
                            groupStatus = "Проверка поддержки групп…";
                            try {
                                http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
                                        .header("x-relay-key", relayKey).subprotocols(V1)
                                        .buildAsync(base.resolve("/ws/groups"), secure)
                                        .whenComplete((socket, err) -> { if (err != null) secure.fail(err); });
                            } catch (RuntimeException e) { secure.fail(e); }
                        }
                    });
        } catch (Exception e) {
            disconnect();
            status = "Проверьте адрес и параметры relay";
        }
        return status;
    }

    public synchronized void disconnect() {
        epoch++;
        Listener old = legacy;
        legacy = null;
        if (old != null) old.stop();
        clearGroups();
        channels.put(PUBLIC, new Conversation(PUBLIC, "Общий"));
        status = "Выключено";
    }

    private void clearGroups() {
        Listener old = groups;
        groups = null;
        if (old != null) old.stop();
        channels.keySet().removeIf(id -> !PUBLIC.equals(id));
        if (!PUBLIC.equals(active)) active = PUBLIC;
        ready = pending = explicitLeave = false;
        groupStatus = UNAVAILABLE;
        version++;
    }

    public synchronized boolean connected() { return legacy != null && legacy.socket != null; }
    public synchronized String status() { return status; }
    public synchronized String selfNick() { return nick; }
    public synchronized String selfId() { return uuid; }
    public synchronized long sessionVersion() { return version; }
    public synchronized boolean lastChangeWasLeave() { return explicitLeave; }
    public record View(String roomId, long version, List<Room> rooms, List<Line> lines, List<Presence> peers) {}
    public synchronized View view() { return new View(active, version, rooms(), lines(), online()); }
    /** Mark exactly the selected snapshot, never a later incoming frame or different conversation. */
    public synchronized View viewReading(String expectedRoom, long expectedVersion) {
        View rendered = view();
        if (version == expectedVersion && active.equals(expectedRoom)) markRead(active);
        return rendered;
    }
    public synchronized boolean groupsAvailable() { return ready && groups != null && groups.socket != null; }
    public synchronized String groupStatus() { return groupStatus; }
    public synchronized long successfulJoins() { return successfulJoins; }
    public synchronized boolean groupPending() { return pending; }
    public synchronized String activeRoom() { return active; }
    public synchronized List<Room> rooms() { return channels.values().stream().map(Conversation::summary).toList(); }
    public synchronized List<Line> lines() { return List.copyOf(channels.get(active).lines); }
    public synchronized List<Presence> online() {
        List<Presence> list = new ArrayList<>(channels.get(active).peers.values());
        list.sort(Comparator.comparing(Presence::name, String.CASE_INSENSITIVE_ORDER));
        return list;
    }
    public synchronized void setIncomingListener(Consumer<Line> listener) { incoming = listener; }
    public synchronized boolean selectRoom(String id) {
        if (!channels.containsKey(id)) return false;
        active = id;
        return true;
    }
    public synchronized void markRead(String id) {
        Conversation room = channels.get(id);
        if (room != null) room.unread = 0;
    }

    public synchronized boolean createGroup(String name, String password) { return auth("create", name, password); }
    public synchronized boolean joinGroup(String name, String password) { return auth("join", name, password); }

    private boolean auth(String command, String name, String password) {
        if (!groupsAvailable() || pending) return false;
        if (!safe(name, 64) || name.isBlank()) return error("name");
        if (!safe(password, 128) || password.length() < 8 || password.isBlank()) return error("password");
        JsonObject obj = envelope(command);
        pendingId = UUID.randomUUID().toString();
        obj.addProperty("requestId", pendingId);
        obj.addProperty("name", name);
        obj.addProperty("password", password);
        if (!groups.send(obj)) return error("busy");
        pending = true;
        requestAt = System.currentTimeMillis();
        groupStatus = "Проверка…";
        return true;
    }

    public synchronized boolean leaveGroup(String id) {
        if (PUBLIC.equals(id) || !channels.containsKey(id) || !groupsAvailable() || pending) return false;
        JsonObject msg = type("leave");
        msg.addProperty("room", id);
        if (!groups.send(msg)) return false;
        channels.remove(id);
        explicitLeave = true;
        if (id.equals(active)) active = PUBLIC;
        version++;
        groupStatus = "Вы покинули группу";
        return true;
    }

    private boolean error(String code) {
        groupStatus = switch (code) {
            case "name" -> "Название: 1–32 буквы, цифры, пробелы, _ . -";
            case "password" -> "Пароль: от 8 до 128 символов";
            case "identity" -> "Проверьте свой ник";
            case "exists" -> "Название уже занято";
            case "duplicate" -> "Игрок уже в группе";
            case "denied" -> "Неверное название или пароль";
            case "member" -> "Нет доступа к группе";
            case "rate" -> "Слишком много попыток. Подождите минуту";
            case "limit" -> "Достигнут лимит групп или участников";
            default -> "Попробуйте ещё раз позже";
        };
        return false;
    }

    public synchronized void tick() {
        if (!connected()) return;
        long now = System.currentTimeMillis();
        if (pending && now - requestAt > 20_000) {
            clearGroups();
            groupStatus = "Истекло время ожидания. Переподключитесь";
        }
        long revision = ClientChatPresence.revision();
        if (now - lastHello >= HEARTBEAT_MS || presenceRevision != revision) {
            lastHello = now;
            presenceRevision = revision;
            hello(legacy);
            if (channels.size() > 1) hello(groups);
        }
        for (Conversation state : channels.values()) state.peers.values().removeIf(p -> now - p.seen() > PRESENCE_TTL_MS);
    }

    public synchronized boolean sendChat(String text) { return sendChat(active, text); }

    public synchronized boolean sendChat(String expectedRoomId, String text) {
        if (!active.equals(expectedRoomId) || !connected() || text == null) return false;
        String body = text.trim();
        if (body.isEmpty() || !safe(body, MAX_TEXT)) return false;
        boolean privateRoom = !PUBLIC.equals(active);
        if (privateRoom && !groupsAvailable()) return false;
        JsonObject msg = envelope("chat");
        String id = UUID.randomUUID().toString();
        long time = System.currentTimeMillis();
        msg.addProperty("id", id);
        msg.addProperty("text", body);
        msg.addProperty("ts", time);
        if (privateRoom) msg.addProperty("room", active);
        Conversation state = channels.get(active);
        if (!(privateRoom ? groups : legacy).send(msg)) return false;
        state.add(new Line(time, nick, body, false, state.id, id, uuid));
        return true;
    }

    private JsonObject envelope(String name) {
        JsonObject msg = type(name);
        msg.addProperty("nick", nick);
        msg.addProperty("uuid", uuid);
        return msg;
    }

    private static JsonObject type(String name) {
        JsonObject msg = new JsonObject();
        msg.addProperty("t", name);
        return msg;
    }

    private void hello(Listener target) {
        if (target == null) return;
        JsonObject msg = envelope("hello");
        ClientChatPresence.write(msg);
        msg.addProperty("since", sessionStart);
        target.send(msg);
    }

    private Line handle(boolean secure, JsonObject msg) {
        String kind = string(msg, "t", 16);
        if (secure) {
            if (!ready) {
                if ("ready".equals(kind) && V1.equals(string(msg, "protocol", 64))) {
                    ready = true;
                    groupStatus = "Группы доступны";
                }
                return null;
            }
            if (("error".equals(kind) || "joined".equals(kind))
                    && (!pending || !pendingId.equals(string(msg, "requestId", 36)))) return null;
            if ("error".equals(kind)) {
                pending = false;
                error(string(msg, "code", 24));
                return null;
            }
            if ("joined".equals(kind)) {
                String id = string(msg, "room", 64);
                String name = string(msg, "name", 64);
                if (!pending || name.isBlank() || !id.matches("[0-9a-f-]{36}")
                        || channels.size() > 8 || channels.containsKey(id)) return null;
                channels.put(id, new Conversation(id, name));
                active = id;
                successfulJoins++;
                pending = false;
                groupStatus = "Вы в группе";
                hello(groups);
                return null;
            }
        } else if (msg.has("room") || msg.has("roomId")) {
            return null;
        }
        Conversation state = channels.get(secure ? string(msg, "room", 64) : PUBLIC);
        if (state == null || secure && PUBLIC.equals(state.id)) return null;
        if ("who".equals(kind) && !secure) {
            long now = System.currentTimeMillis();
            if (now - legacy.lastReply >= 1000) { legacy.lastReply = now; hello(legacy); }
            return null;
        }
        String id = string(msg, "uuid", 64);
        if (id.isBlank() || uuid.equals(id)) return null;
        if ("bye".equals(kind)) { state.peers.remove(id); return null; }
        String sender = string(msg, "nick", 64);
        if (sender.isBlank()) return null;
        long now = System.currentTimeMillis();
        if ("hello".equals(kind)) {
            if (state.peers.size() < 128 || state.peers.containsKey(id)) {
                state.peers.put(id, readPresence(msg, id, sender, now));
            }
        } else if ("chat".equals(kind)) {
            String body = string(msg, "text", MAX_TEXT);
            if (body.isBlank() || flag(msg, "system")) return null;
            long time = number(msg, "ts", now);
            String key = string(msg, "id", 96);
            if (key.isEmpty()) key = UUID.nameUUIDFromBytes((id + "\0" + sender + "\0"
                    + number(msg, "ts", 0) + "\0" + body).getBytes(StandardCharsets.UTF_8)).toString();
            if (!seen.add(state.id + ":" + id + ":" + key)) return null;
            if (seen.size() > 2048) seen.removeFirst();
            boolean history = flag(msg, "history");
            Line line = new Line(time, sender, body, false, state.id, key, id);
            state.add(line);
            if (history) return null;
            state.unread = Math.min(999, state.unread + 1);
            return line;
        }
        return null;
    }

    static Presence readPresence(JsonObject msg, String id, String sender, long now) {
        JsonElement hidden = msg.get("serverHidden");
        boolean optedOut = hidden != null && hidden.isJsonPrimitive()
                && hidden.getAsJsonPrimitive().isBoolean() && hidden.getAsBoolean();
        return new Presence(id, sender, string(msg, "server", 255), string(msg, "mode", 16),
                number(msg, "since", now), now, number(msg, "elapsedPlayMs", -1),
                string(msg, "serverName", 128), string(msg, "iconBase64", 32768), optedOut);
    }

    private static boolean safe(String value, int len) {
        return value != null && value.length() <= len && value.codePoints().noneMatch(c ->
                Character.isISOControl(c) || c == '§' || Character.getType(c) == Character.SURROGATE
                        || Character.getType(c) == Character.FORMAT);
    }
    private static String string(JsonObject obj, String key, int max) {
        JsonElement element = obj.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) return "";
        String value = element.getAsString();
        return safe(value, max) ? value : "";
    }
    private static boolean flag(JsonObject obj, String key) {
        JsonElement e = obj.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsBoolean();
    }
    private static long number(JsonObject obj, String key, long fallback) {
        JsonElement e = obj.get(key);
        try {
            return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()
                    ? e.getAsBigDecimal().longValueExact() : fallback;
        } catch (ArithmeticException | NumberFormatException badValue) { return fallback; }
    }

    /** Serialized sends prevent concurrent JDK sendBinary calls; queued bytes
     * belong to this particular socket, never to its replacement. */
    private final class Listener implements WebSocket.Listener {
        final long token = epoch;
        final boolean secure;
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        final ArrayDeque<byte[]> writes = new ArrayDeque<>();
        byte[] queuedHello;
        WebSocket socket;
        long lastReply;
        boolean drop;
        Listener(boolean secure) { this.secure = secure; }
        boolean current() { return token == epoch && this == (secure ? groups : legacy); }
        void stop() {
            if (socket != null) socket.abort();
            socket = null;
            writes.clear();
            queuedHello = null;
        }
        void fail(Throwable problem) {
            synchronized (RelayClient.this) {
                if (!current()) return;
                boolean tls = false;
                for (Throwable e = problem; e != null; e = e.getCause()) tls |= e instanceof SSLException;
                if (secure) {
                    clearGroups();
                    if (tls) groupStatus = "Ошибка проверки сертификата TLS";
                } else {
                    disconnect();
                    status = tls ? "Ошибка проверки сертификата TLS" : "Нет соединения с relay";
                }
            }
        }

        boolean send(JsonObject message) {
            boolean hello = "hello".equals(string(message, "t", 16));
            if (socket == null || !current() || !hello && writes.size() >= 32) return false;
            byte[] data = message.toString().getBytes(StandardCharsets.UTF_8);
            if (data.length > MAX_FRAME) return false;
            if (hello) {
                // Reserve one slot for a revocation even when the chat queue is full.
                // Coalesce unsent snapshots; never change an in-flight WebSocket write.
                if (queuedHello != null) writes.remove(queuedHello);
                queuedHello = data;
            }
            if (hello && !writes.isEmpty() && string(message, "server", 255).isEmpty()) {
                // Withdraw after the in-flight frame, without reordering chat or group commands.
                byte[] inFlight = writes.removeFirst();
                writes.addFirst(data);
                writes.addFirst(inFlight);
            } else {
                writes.addLast(data);
            }
            if (writes.size() == 1) next();
            return current() && socket != null;
        }
        void next() {
            try {
                byte[] frame = writes.getFirst();
                if (queuedHello == frame) queuedHello = null;
                socket.sendBinary(ByteBuffer.wrap(frame), true).whenComplete((ws,error) -> {
                    synchronized (RelayClient.this) {
                        if (!current()) return;
                        if (error != null) { fail(error); return; }
                        writes.removeFirst();
                        if (!writes.isEmpty()) next();
                    }
                });
            } catch (RuntimeException error) { fail(error); }
        }

        @Override public void onOpen(WebSocket ws) {
            synchronized (RelayClient.this) {
                if (!current()) { ws.abort(); return; }
                if (secure && !V1.equals(ws.getSubprotocol())) { ws.abort(); fail(null); return; }
                socket = ws;
                if (!secure) {
                    status = "В сети";
                    lastHello = System.currentTimeMillis();
                    presenceRevision = ClientChatPresence.revision();
                    hello(this);
                    send(type("who"));
                }
            }
            ws.request(1);
        }

        @Override public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer bytes, boolean last) {
            if (bytes.remaining() > MAX_FRAME - buffer.size()) drop = true;
            if (!drop) {
                byte[] chunk = new byte[bytes.remaining()];
                bytes.get(chunk);
                buffer.writeBytes(chunk);
            }
            try {
                if (last && !drop) {
                    JsonObject msg = JsonParser.parseString(buffer.toString(StandardCharsets.UTF_8)).getAsJsonObject();
                    Line line;
                    Consumer<Line> callback;
                    synchronized (RelayClient.this) {
                        if (!current() || socket != ws) return null;
                        line = handle(secure, msg);
                        callback = incoming;
                    }
                    if (line != null && callback != null) callback.accept(line);
                }
            } catch (RuntimeException ignored) {
                // A legacy room may also carry opaque binary frames. Never log the payload.
            } finally {
                if (last) { buffer.reset(); drop = false; }
                ws.request(1);
            }
            return null;
        }
        @Override public CompletionStage<?> onText(WebSocket ws, CharSequence text, boolean last) {
            ws.request(1);
            return null;
        }
        @Override public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            fail(null);
            return null;
        }
        @Override public void onError(WebSocket ws, Throwable error) { fail(error); }
    }
}
