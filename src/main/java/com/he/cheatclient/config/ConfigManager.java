package com.he.cheatclient.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.util.Friends;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path path = FabricLoader.getInstance().getConfigDir().resolve("cheatclient.json");
    public final Map<String, int[]> panelPositions = new HashMap<>();

    public void save() {
        JsonObject root = new JsonObject();
        JsonObject modules = new JsonObject();

        for (Module module : CheatClient.MODULES.all()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("enabled", module.isEnabled());

            JsonObject settings = new JsonObject();
            for (Setting<?> setting : module.settings.all()) {
                settings.add(setting.name, setting.toJson());
            }
            entry.add("settings", settings);
            modules.add(module.name, entry);
        }
        root.add("modules", modules);

        JsonObject panels = new JsonObject();
        panelPositions.forEach((name, position) -> {
            JsonArray array = new JsonArray();
            array.add(position[0]);
            array.add(position[1]);
            panels.add(name, array);
        });
        root.add("panels", panels);

        JsonArray friends = new JsonArray();
        Friends.all().forEach(friends::add);
        root.add("friends", friends);

        JsonObject theme = new JsonObject();
        theme.addProperty("preset", Theme.preset.name());
        theme.addProperty("accent", Theme.accentOverride);
        theme.addProperty("opacity", Theme.opacity);
        theme.addProperty("sounds", Theme.sounds);
        root.add("theme", theme);

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root));
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Failed to save config", exception);
        }
    }

    public void load() {
        if (!Files.exists(path)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();

            if (root.has("theme")) {
                JsonObject theme = root.getAsJsonObject("theme");
                Theme.Preset preset = Theme.Preset.MINT;
                if (theme.has("preset")) {
                    try {
                        preset = Theme.Preset.valueOf(theme.get("preset").getAsString());
                    } catch (IllegalArgumentException ignored) {
                        // an unknown preset from an older config falls back to the default
                    }
                }
                Theme.setPreset(preset);
                if (theme.has("accent") && theme.get("accent").getAsInt() != 0) {
                    Theme.setAccent(theme.get("accent").getAsInt());
                }
                if (theme.has("opacity")) {
                    Theme.setOpacity(theme.get("opacity").getAsFloat());
                }
                Theme.sounds = !theme.has("sounds") || theme.get("sounds").getAsBoolean();
            }

            if (root.has("modules")) {
                JsonObject modules = root.getAsJsonObject("modules");
                for (Module module : CheatClient.MODULES.all()) {
                    if (!modules.has(module.name)) {
                        continue;
                    }
                    JsonObject entry = modules.getAsJsonObject(module.name);
                    if (entry.has("settings")) {
                        JsonObject settings = entry.getAsJsonObject("settings");
                        for (Setting<?> setting : module.settings.all()) {
                            if (settings.has(setting.name)) {
                                setting.fromJson(settings.get(setting.name));
                            }
                        }
                    }
                    if (entry.has("enabled") && entry.get("enabled").getAsBoolean()) {
                        module.setEnabled(true);
                    }
                }
            }

            if (root.has("friends")) {
                List<String> friends = new ArrayList<>();
                for (JsonElement element : root.getAsJsonArray("friends")) {
                    friends.add(element.getAsString());
                }
                Friends.setAll(friends);
            }

            if (root.has("panels")) {
                JsonObject panels = root.getAsJsonObject("panels");
                for (String key : panels.keySet()) {
                    JsonArray array = panels.getAsJsonArray(key);
                    panelPositions.put(key, new int[]{array.get(0).getAsInt(), array.get(1).getAsInt()});
                }
            }
        } catch (Exception exception) {
            CheatClient.LOGGER.warn("Failed to load config", exception);
        }
    }
}
