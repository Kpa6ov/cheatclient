package com.he.cheatclient.gui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** UI-thread, message-body-free state. The relay is authoritative for history and membership. */
final class ClientChatNoticeState {
    private static final long LIFETIME_MS = 4_500;
    private static final int MEMORY = 512;
    private final Map<Event, Boolean> seen = new LinkedHashMap<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private long started, last;

    private record Event(String room, String sender, String id) {}
    record Obstacle(int x, int y, int w, int h) {}

    /** Only the first live message of a burst should play a sound. */
    boolean accept(long now, String room, String sender, String id, String self, boolean system,
                   boolean member, boolean reading) {
        if (system || !member || room == null || sender == null || sender.equals(self)
                || id == null || id.isBlank()) return false;
        if (seen.putIfAbsent(new Event(room, sender, id), true) != null) return false;
        if (seen.size() > MEMORY) seen.remove(seen.keySet().iterator().next());
        if (reading) return false;
        if (now - last >= LIFETIME_MS) clear();
        boolean first = counts.isEmpty();
        if (first) started = now;
        last = now;
        counts.merge(room, 1, (n, v) -> Math.min(1_000, n + v));
        return first;
    }

    void update(long now, Predicate<String> available, String reading) {
        if (now - last >= LIFETIME_MS) clear();
        else counts.keySet().removeIf(id -> id.equals(reading) || !available.test(id));
    }

    boolean empty() { return counts.isEmpty(); }
    boolean visible(boolean enabled, boolean hasPlayer, boolean hudHidden, boolean panic) {
        return enabled && hasPlayer && !hudHidden && !panic && !empty();
    }
    void clear() { counts.clear(); }
    float fade(long now) {
        if (empty()) return 0;
        return Math.clamp(Math.min(now - started, last + LIFETIME_MS - now) / 200f, 0f, 1f);
    }

    String label(String key, String group) {
        int count = counts.values().stream().mapToInt(Integer::intValue).sum();
        String total = count <= 1 ? "" : " ×" + (count > 999 ? "999+" : count);
        String action = key == null || key.isBlank() ? "" : " · Нажмите " + key;
        String source = counts.size() > 1 ? " · Несколько чатов" :
                group == null ? "" : " · Группа: " + group;
        return "Новое сообщение" + total + action + source;
    }

    String onlyRoom() {
        return counts.size() == 1 ? counts.keySet().iterator().next() : null;
    }

    // Vanilla 1.21.11 renderStatusBars/renderArmor, in scaled GUI coordinates.
    static int armorTop(int height, float health, float absorption, boolean armor) {
        int rows = Math.max(1, (int) Math.ceil((health + Math.ceil(absorption)) / 20d));
        return height - 39 - (rows - 1) * Math.max(3, 12 - rows) - (armor ? 10 : 0);
    }

    static int top(int x, int width, int height, int bar, List<Obstacle> blocked) {
        int y = bar - 6 - height;
        for (int attempts = 0; attempts <= blocked.size(); attempts++) {
            int before = y;
            for (Obstacle b : blocked) {
                if (b.w > 0 && b.h > 0 && x < b.x + b.w + 2 && b.x < x + width + 2
                        && y < b.y + b.h + 2 && b.y < y + height + 4)
                    y = b.y - 4 - height;
            }
            if (before == y) break;
        }
        return Math.max(2, y);
    }
}
