package com.he.cheatclient.gui.crosshair;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** An exported file is the HTML editor's flat object, not the mod's private collection. */
final class CrosshairJson {
    static final int EXPORT_LIMIT = 3_100_000;
    private static final int STORE_LIMIT = 24 * 1024 * 1024;
    private static final Map<String, CrosshairSettings> BUILT_INS;

    static {
        var defaults = CrosshairSettings.defaults();
        var builtIns = new LinkedHashMap<String, CrosshairSettings>();
        builtIns.put("Default", defaults);
        builtIns.put("Minimal", defaults.withAll(Map.of("shape", 2, "size", 4, "color", "#6bffcb")));
        builtIns.put("Orbit", defaults.withAll(Map.of("shape", 4, "size", 7, "width", 1, "mode", 1)));
        builtIns.put("Precision", defaults.withAll(Map.of("shape", 7, "gap", 3, "size", 5,
                "width", 1, "color", "#f9ec81")));
        BUILT_INS = Collections.unmodifiableMap(builtIns);
    }

    private CrosshairJson() {}

    record State(CrosshairSettings current, Map<String, CrosshairSettings> saved, String selected) {
        State {
            saved = Collections.unmodifiableMap(new LinkedHashMap<>(saved));
        }
    }

    static Map<String, CrosshairSettings> builtIns() {
        return BUILT_INS;
    }

    static String newName(String raw, CrosshairSettings settings, Map<String, CrosshairSettings> saved) {
        String name = CrosshairStore.trimName(raw);
        if (name.length() > 36 || name.isEmpty()
                || name.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR
                || Character.getType(c) == Character.FORMAT || Character.getType(c) == Character.SURROGATE)) {
            throw new IllegalArgumentException("Введите имя от 1 до 36 символов");
        }
        if (BUILT_INS.keySet().stream().anyMatch(name::equalsIgnoreCase)
                || saved.keySet().stream().anyMatch(name::equalsIgnoreCase)) {
            throw new IllegalArgumentException("Имя уже занято");
        }
        // Keep room for the active PNG, metadata and UTF-8 filenames in a bounded collection.
        long total = saved.values().stream().mapToLong(s -> s.text("png").length()).sum();
        if (saved.size() >= 128 || total + settings.text("png").length() > 20 * 1024 * 1024) {
            throw new IllegalArgumentException("Нет места для пресета. Экспортируйте JSON");
        }
        return name;
    }

    static CrosshairSettings portable(CrosshairSettings value) {
        if (value.integer("shape") == 8 || value.text("png").isEmpty() && value.text("file").isEmpty()) return value;
        return value.withAll(Map.of("png", "", "file", ""));
    }

    static CrosshairSettings read(Path path) throws IOException {
        try (JsonReader in = reader(path, EXPORT_LIMIT)) {
            var value = settings(in, true);
            end(in);
            return value;
        }
    }

    static void export(Path path, CrosshairSettings value, Path storeFile) throws IOException {
        CrosshairFiles.checkExport(path, storeFile);
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
            throw new IOException("Выберите отдельный файл .json");
        }
        CrosshairSettings data = portable(value);
        if (data.integer("shape") == 8) CrosshairAssets.fromDataUrl(data.text("png"));
        CrosshairFiles.write(path, EXPORT_LIMIT, false, false, writer -> {
            JsonWriter out = new JsonWriter(writer);
            out.setIndent("  ");
            writeSettings(out, data);
            out.flush();
        });
    }

    static State load(Path path) throws IOException {
        var saved = new LinkedHashMap<String, CrosshairSettings>();
        try (JsonReader in = reader(path, STORE_LIMIT)) {
            var keys = new HashSet<String>();
            CrosshairSettings current = null;
            String selected = null;
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                if (!keys.add(key) || keys.size() > 16) throw invalid();
                switch (key) {
                    case "version" -> {
                        if (in.peek() != JsonToken.NUMBER || in.nextInt() != 1) throw invalid();
                    }
                    case "selected" -> {
                        if (in.peek() != JsonToken.STRING) throw invalid();
                        selected = in.nextString();
                    }
                    case "current" -> current = settings(in, false);
                    case "presets" -> {
                        in.beginObject();
                        while (in.hasNext()) {
                            String name = in.nextName();
                            var preset = settings(in, false);
                            saved.put(newName(name, preset, saved), preset);
                        }
                        in.endObject();
                    }
                    default -> in.skipValue();
                }
            }
            in.endObject();
            end(in);
            if (!keys.contains("version") || !keys.contains("presets") || current == null) throw invalid();
            if (selected != null && !current.equals(saved.getOrDefault(selected, BUILT_INS.get(selected)))) {
                selected = null;
            }
            return new State(current, saved, selected);
        }
    }

    static void save(Path path, State state, boolean backup) throws IOException {
        CrosshairFiles.write(path, STORE_LIMIT, true, backup, writer -> {
            JsonWriter out = new JsonWriter(writer);
            out.beginObject().name("version").value(1);
            if (state.selected() != null) out.name("selected").value(state.selected());
            writeSettings(out.name("current"), state.current());
            out.name("presets").beginObject();
            for (var entry : state.saved().entrySet()) writeSettings(out.name(entry.getKey()), entry.getValue());
            out.endObject().endObject();
            out.flush();
        });
    }

    private static JsonReader reader(Path file, int limit) throws IOException {
        var bytes = new ByteArrayInputStream(CrosshairFiles.read(file, limit));
        var in = new JsonReader(new InputStreamReader(bytes, StandardCharsets.UTF_8.newDecoder()));
        in.setStrictness(Strictness.STRICT);
        in.setNestingLimit(32);
        return in;
    }

    private static CrosshairSettings settings(JsonReader in, boolean importing) throws IOException {
        var defaults = CrosshairSettings.defaults();
        var fields = new HashMap<String, Object>();
        in.beginObject();
        while (in.hasNext()) {
            String key = in.nextName();
            if (!defaults.values().containsKey(key)) {
                in.skipValue();
                continue;
            }
            if (fields.containsKey(key)) throw invalid();
            Object value = switch (in.peek()) {
                case NUMBER -> in.nextDouble();
                case BOOLEAN -> in.nextBoolean();
                case STRING -> in.nextString();
                default -> throw invalid();
            };
            fields.put(key, value);
        }
        in.endObject();
        if (!fields.containsKey("shape")) throw invalid();
        var settings = defaults.withAll(fields);
        if (settings.text("file").contains(":")
                || settings.text("file").codePoints().anyMatch(c -> Character.getType(c) == Character.SURROGATE)) {
            throw invalid();
        }
        // Imported bytes are untrusted. Internal presets are decoded lazily, one active PNG at a time.
        if (importing && (settings.integer("shape") == 8 || !settings.text("png").isEmpty())) {
            CrosshairAssets.fromDataUrl(settings.text("png"));
        }
        return portable(settings);
    }

    private static void writeSettings(JsonWriter out, CrosshairSettings settings) throws IOException {
        out.beginObject();
        for (var entry : portable(settings).values().entrySet()) {
            out.name(entry.getKey());
            Object value = entry.getValue();
            if (value instanceof Boolean flag) out.value(flag);
            else if (value instanceof Number number) out.value(number);
            else out.value((String) value);
        }
        out.endObject();
    }

    private static void end(JsonReader in) throws IOException {
        if (in.peek() != JsonToken.END_DOCUMENT) throw invalid();
    }

    private static IOException invalid() {
        return new IOException("Некорректный JSON прицела");
    }
}
