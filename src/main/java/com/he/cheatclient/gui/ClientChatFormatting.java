package com.he.cheatclient.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * ClientChat wire format. Only an explicit, tiny alphabet changes style; content
 * is always literal text. Never feed message strings to a component serializer.
 */
final class ClientChatFormatting {
    static final int LIMIT = 256; // UTF-16 code units, including the saved prefix
    static final String COLORS = "0123456789abcdef";
    static final String EFFECTS = "klmno";
    static final Style DEFAULT = new Style(-1, 0);

    record Style(int color, int bits) {
        boolean has(char effect) {
            int index = EFFECTS.indexOf(effect);
            return index >= 0 && (bits & (1 << index)) != 0;
        }

        // Changing a palette color keeps the user's button choices. A manual
        // Minecraft color code, by contrast, resets any previous decorations.
        Style toggle(char code) {
            int index = COLORS.indexOf(code);
            if (index >= 0) return new Style(index == color ? -1 : index, bits);
            int effect = EFFECTS.indexOf(code);
            return effect < 0 ? DEFAULT : new Style(color, bits ^ (1 << effect));
        }

        String prefix() {
            StringBuilder result = new StringBuilder();
            if (color >= 0) result.append('&').append(COLORS.charAt(color));
            for (int i = 0; i < EFFECTS.length(); i++) {
                char effect = EFFECTS.charAt(i);
                if (has(effect)) result.append('&').append(effect);
            }
            return result.toString();
        }

        private Style code(char code) {
            int index = COLORS.indexOf(code);
            if (index >= 0) return new Style(index, 0);
            if (code == 'r') return DEFAULT;
            int effect = EFFECTS.indexOf(code);
            return effect < 0 ? null : new Style(color, bits | (1 << effect));
        }
    }

    record Run(String text, Style style) {}
    record Row(List<Run> runs) {}

    @FunctionalInterface
    interface Measure {
        int width(String text, Style style);
    }

    private ClientChatFormatting() {}

    // Restrict codes to ASCII (Unicode case folding can alias e.g. the Kelvin sign).
    private static char lower(char c) {
        return c >= 'A' && c <= 'Z' ? (char)(c + 'a' - 'A') : c;
    }

    static Style restored(String value) {
        if (value == null || value.length() > 12 || (value.length() & 1) != 0) return DEFAULT;
        Style result = DEFAULT;
        for (int i = 0; i < value.length(); i += 2) {
            if (value.charAt(i) != '&') return DEFAULT;
            result = result.code(lower(value.charAt(i + 1)));
            if (result == null) return DEFAULT;
        }
        return result;
    }

    static List<Run> parse(String text) {
        List<Run> result = new ArrayList<>();
        StringBuilder literal = new StringBuilder();
        Style current = DEFAULT;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' && i + 1 < text.length()) {
                char code = lower(text.charAt(i + 1));
                if (code == '&') {
                    literal.append('&');
                    i++;
                    continue;
                }
                Style next = current.code(code);
                if (next != null) {
                    if (!next.equals(current) && !literal.isEmpty()) {
                        result.add(new Run(literal.toString(), current));
                        literal.setLength(0);
                    }
                    current = next;
                    i++;
                    continue;
                }
            }
            literal.append(c);
        }
        if (!literal.isEmpty()) result.add(new Run(literal.toString(), current));
        return List.copyOf(result);
    }

    // Same character restrictions as the group and public relay. Reject the
    // edit explicitly instead of dropping hidden characters during paste.
    static boolean allowed(String value) {
        return value.codePoints().noneMatch(c -> Character.isISOControl(c) || c == '§'
                || Character.getType(c) == Character.SURROGATE || Character.getType(c) == Character.FORMAT);
    }

    /** Reject rather than silently dropping a suffix or splitting an escaped '&'. */
    static String wire(Style saved, String draft) {
        String body = draft.strip();
        String prefix = saved.prefix();
        if (!allowed(draft) || body.isEmpty() || body.length() + prefix.length() > LIMIT) return null;
        if (parse(body).stream().allMatch(run -> run.text().isBlank())) return null;
        return prefix + body;
    }

    /**
     * Resolve styling first, then wrap by the widths used by the renderer.
     * Retain spaces, explicit newlines and supplementary code points. A glyph
     * wider than one whole row occupies a row by itself and is clipped by the UI.
     */
    static List<Row> wrap(List<Run> runs, int width, Measure measure) {
        List<Row> rows = new ArrayList<>();
        List<Run> row = new ArrayList<>();
        int used = 0;
        for (Run run : runs) {
            String text = run.text();
            for (int start = 0; start < text.length();) {
                if (text.charAt(start) == '\n') {
                    rows.add(new Row(List.copyOf(row)));
                    row.clear();
                    used = 0;
                    start++;
                    continue;
                }
                int end = text.indexOf('\n', start);
                if (end < 0) end = text.length();
                int fit = end;
                if (measure.width(text.substring(start, end), run.style()) > width - used) {
                    int low = 0, high = text.codePointCount(start, end);
                    while (low < high) {
                        int mid = (low + high + 1) >>> 1;
                        String test = text.substring(start, text.offsetByCodePoints(start, mid));
                        if (measure.width(test, run.style()) <= width - used) low = mid;
                        else high = mid - 1;
                    }
                    if (low == 0 && !row.isEmpty()) {
                        rows.add(new Row(List.copyOf(row)));
                        row.clear();
                        used = 0;
                        continue;
                    }
                    fit = text.offsetByCodePoints(start, Math.max(1, low));
                    int space = text.lastIndexOf(' ', fit - 1);
                    if (space > start && fit < end) fit = space + 1;
                }
                String piece = text.substring(start, fit);
                row.add(new Run(piece, run.style()));
                used += measure.width(piece, run.style());
                if (fit < end) {
                    rows.add(new Row(List.copyOf(row)));
                    row.clear();
                    used = 0;
                }
                start = fit;
            }
        }
        if (!row.isEmpty() || rows.isEmpty()) rows.add(new Row(List.copyOf(row)));
        return List.copyOf(rows);
    }
}
