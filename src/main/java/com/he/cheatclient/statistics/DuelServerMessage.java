package com.he.cheatclient.statistics;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The two complete Russian plugin announcements we have evidence for. This parser does not
 * authenticate a sender: call it only for server system/title components from the foreground
 * connection, never player chat. A death is not a result and a result is not a death.
 */
final class DuelServerMessage {
    private static final String DEATH = "[ᴅᴜᴇʟs] Игрок ";
    private static final String DIED = " умер.";
    private static final String END = "Игра окончена!";
    private static final String WIN = "Победители:";
    private static final String LOSS = "Проигравшие:";
    static final int MAX_CHARS = 2048, MAX_TEAM = 16;

    sealed interface Event permits Death, Result {}
    record Death(String player) implements Event {}
    record Result(Set<String> winners, Set<String> losers) implements Event {
        Result { winners = Set.copyOf(winners); losers = Set.copyOf(losers); }
    }

    private DuelServerMessage() {}

    static Event parse(String text) {
        if (text == null || text.isEmpty() || text.length() > MAX_CHARS) return null;
        String s = visible(text);
        if (s == null) return null;
        if (s.startsWith(DEATH) && s.endsWith(DIED)) {
            if (s.length() <= DEATH.length() + DIED.length()) return null;
            String id = account(s.substring(DEATH.length(), s.length() - DIED.length()));
            return id == null ? null : new Death(id);
        }
        // A whole result in one trusted component (literal or styled siblings), not independent
        // text fragments accumulated across messages, channels, or sessions.
        if (!s.startsWith(END + " - ")) return null;
        String[] parts = s.split(" - ", 4);
        if (parts.length != 3 || !parts[0].equals(END)) return null;
        String first = parts[1], second = parts[2];
        if (first.startsWith(LOSS)) { String swap = first; first = second; second = swap; }
        Set<String> winners = roster(first, WIN), losers = roster(second, LOSS);
        return winners == null || losers == null || !Collections.disjoint(winners, losers)
                ? null : new Result(winners, losers);
    }

    private static Set<String> roster(String line, String label) {
        if (!line.startsWith(label)) return null;
        String[] names = line.substring(label.length()).split(",", MAX_TEAM + 1);
        if (names.length > MAX_TEAM) return null;
        var ids = new HashSet<String>();
        for (String name : names) {
            String id = account(name.strip());
            if (id == null || !ids.add(id)) return null;
        }
        return ids;
    }

    // Validate before case-folding. Unicode normalization or a Unicode-aware case-insensitive
    // pattern would turn lookalike names into a different player's account.
    static String account(String name) {
        if (name == null || name.isEmpty() || name.length() > 16) return null;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_'))
                return null;
        }
        return name.toLowerCase(Locale.ROOT);
    }

    private static boolean hex(char c) {
        return c >= '0' && c <= '9' || c >= 'A' && c <= 'F' || c >= 'a' && c <= 'f';
    }

    // Only collapse explicit presentation whitespace, never concatenate tokens separated by a
    // newline. Accept ordinary legacy styling and complete §x RGB sequences, not obfuscated
    // identities, invisible control characters, partial hex sequences or unknown formatting.
    private static String visible(String raw) {
        var out = new StringBuilder(raw.length());
        boolean gap = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§') {
                if (++i == raw.length()) return null;
                char code = raw.charAt(i);
                if (code == 'x' || code == 'X') {
                    for (int n = 0; n < 6; n++) {
                        if (i + 2 >= raw.length() || raw.charAt(i + 1) != '§' || !hex(raw.charAt(i + 2)))
                            return null;
                        i += 2;
                    }
                } else if (!hex(code) && "lLmMnNoOrR".indexOf(code) < 0) return null;
            } else if (c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '\u00a0' || c == '\u202f') {
                gap = out.length() != 0;
            } else {
                if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                        || Character.isWhitespace(c) || Character.isSpaceChar(c)) return null;
                if (gap) out.append(' ');
                gap = false;
                out.append(c);
            }
        }
        return out.toString();
    }
}
