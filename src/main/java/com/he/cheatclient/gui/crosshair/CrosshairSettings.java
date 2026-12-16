package com.he.cheatclient.gui.crosshair;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable snapshot; field names and units match the reference editor's JSON. */
public final class CrosshairSettings {
    private static final Pattern RGB = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final CrosshairSettings DEFAULTS = new CrosshairSettings(Map.ofEntries(
            Map.entry("shape", 1), Map.entry("size", 9), Map.entry("width", 2), Map.entry("gap", 4),
            Map.entry("angle", 0), Map.entry("alpha", 100), Map.entry("dot", true), Map.entry("ds", 2),
            Map.entry("round", false), Map.entry("outline", true), Map.entry("ow", 1), Map.entry("oc", "#10121e"),
            Map.entry("color", "#ffffff"), Map.entry("mode", 0), Map.entry("shadow", false),
            Map.entry("scale", 100), Map.entry("x", 0), Map.entry("y", 0), Map.entry("tint", false),
            Map.entry("keep", true), Map.entry("png", ""), Map.entry("file", ""), Map.entry("hit", false),
            Map.entry("dynamic", false), Map.entry("target", false), Map.entry("tc", "#ff7979"),
            Map.entry("friend", false), Map.entry("fc", "#63ffa6"), Map.entry("charge", false),
            Map.entry("speed", 1)
    ));
    /** Longest valid 2 MiB PNG data URL in the approved schema. */
    private static final int PNG_TEXT_LIMIT = (2 * 1024 * 1024 + 2) / 3 * 4 + 22;
    private final Map<String, Object> values;

    private CrosshairSettings(Map<String, Object> known) {
        this.values = Map.copyOf(known);
    }

    public static CrosshairSettings defaults() {
        return DEFAULTS;
    }

    public Map<String, Object> values() {
        return values;
    }

    public Object get(String field) {
        Object value = values.get(field);
        if (value == null) throw new IllegalArgumentException("Неизвестный параметр: " + field);
        return value;
    }

    public int integer(String field) {
        return ((Number) get(field)).intValue();
    }

    public double number(String field) {
        return ((Number) get(field)).doubleValue();
    }

    public boolean flag(String field) {
        return (Boolean) get(field);
    }

    public String text(String field) {
        return (String) get(field);
    }

    public int color(String field) {
        return 0xff000000 | Integer.parseInt(text(field).substring(1), 16);
    }

    public CrosshairSettings with(String field, Object value) {
        return withAll(Map.of(field, value));
    }

    public CrosshairSettings withAll(Map<String, ?> overrides) {
        Map<String, Object> result = new LinkedHashMap<>(values);
        for (var entry : overrides.entrySet()) {
            String key = entry.getKey();
            result.put(key, checked(key, get(key), entry.getValue()));
        }
        return result.equals(values) ? this : new CrosshairSettings(result);
    }

    private static Object checked(String key, Object previous, Object value) {
        if (previous instanceof Boolean && value instanceof Boolean) return value;
        if (previous instanceof String && value instanceof String text) {
            switch (key) {
                case "oc", "color", "tc", "fc" -> {
                    if (RGB.matcher(text).matches()) return text.toLowerCase(java.util.Locale.ROOT);
                }
                case "png" -> {
                    if (text.isEmpty() || (text.length() <= PNG_TEXT_LIMIT && text.startsWith("data:image/png;base64,"))) return text;
                }
                case "file" -> {
                    if (text.length() <= 255 && text.codePoints().noneMatch(Character::isISOControl)
                            && text.indexOf('/') < 0 && text.indexOf('\\') < 0) return text;
                }
                default -> { }
            }
        }
        if (previous instanceof Number && value instanceof Number number) {
            double n = number.doubleValue();
            double min = switch (key) {
                case "x", "y" -> -64;
                case "width", "ow", "speed" -> .5;
                case "size", "ds", "scale" -> 1;
                default -> 0;
            };
            double max = switch (key) {
                case "shape", "width" -> 8;
                case "mode" -> 2;
                case "size" -> 40;
                case "gap" -> 20;
                case "angle" -> 360;
                case "alpha" -> 100;
                case "ds" -> 10;
                case "ow" -> 4;
                case "scale" -> 400;
                case "x", "y" -> 64;
                case "speed" -> 3;
                default -> -1;
            };
            if (Double.isFinite(n) && n >= min && n <= max
                    && (!(key.equals("shape") || key.equals("mode")) || n == Math.rint(n))) {
                if (n == (int) n) return (int) n;
                return n;
            }
        }
        throw new IllegalArgumentException("Некорректный параметр: " + key);
    }

    @Override public boolean equals(Object other) {
        return other instanceof CrosshairSettings settings && values.equals(settings.values);
    }

    @Override public int hashCode() {
        return Objects.hashCode(values);
    }
}
