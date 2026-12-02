package com.he.cheatclient.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.HudWidget;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Named HUD layouts: enabled elements and their offsets, separate from module configs. */
public final class HudLayouts {
    private HudLayouts() {
    }

    public static Path directory() {
        return FabricLoader.getInstance().getConfigDir().resolve("cheatclient").resolve("hud");
    }

    public static List<String> names() {
        List<String> result = new ArrayList<>();
        Path dir = directory();
        if (Files.notExists(dir)) {
            return result;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(path -> path.getFileName().toString().endsWith(".json"))
                    .forEach(path -> {
                        String file = path.getFileName().toString();
                        result.add(file.substring(0, file.length() - 5));
                    });
        } catch (IOException ignored) {
        }
        result.sort(String::compareTo);
        return result;
    }

    public static boolean save(String name) {
        if (name == null || name.isBlank() || CheatClient.MODULES == null) {
            return false;
        }
        JsonObject root = new JsonObject();
        for (Module module : CheatClient.MODULES.all()) {
            int[] offset = offsetOf(module);
            if (offset == null) {
                continue;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("enabled", module.isEnabled());
            entry.addProperty("x", offset[0]);
            entry.addProperty("y", offset[1]);
            root.add(module.name, entry);
        }
        try {
            Path dir = directory();
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(name.trim() + ".json"), root.toString(), StandardCharsets.UTF_8);
            return true;
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("HUD layout save failed", exception);
            return false;
        }
    }

    public static boolean load(String name) {
        if (name == null || name.isBlank() || CheatClient.MODULES == null) {
            return false;
        }
        Path file = directory().resolve(name.trim() + ".json");
        if (Files.notExists(file)) {
            return false;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            for (Module module : CheatClient.MODULES.all()) {
                if (!root.has(module.name)) {
                    continue;
                }
                JsonObject entry = root.getAsJsonObject(module.name);
                if (entry.has("enabled")) {
                    module.setEnabled(entry.get("enabled").getAsBoolean());
                }
                if (entry.has("x") && entry.has("y")) {
                    applyOffset(module, entry.get("x").getAsInt(), entry.get("y").getAsInt());
                }
            }
            if (CheatClient.CONFIG != null) {
                CheatClient.CONFIG.save();
            }
            return true;
        } catch (Exception exception) {
            CheatClient.LOGGER.warn("HUD layout load failed", exception);
            return false;
        }
    }

    private static int[] offsetOf(Module module) {
        if (module instanceof HudWidget widget) {
            return new int[]{widget.offsetX(), widget.offsetY()};
        }
        if (module instanceof TargetHUD target) {
            return new int[]{target.offsetX(), target.offsetY()};
        }
        if (module instanceof HudStats stats) {
            return new int[]{stats.offsetX(), stats.offsetY()};
        }
        return null;
    }

    private static void applyOffset(Module module, int x, int y) {
        if (module instanceof HudWidget widget) {
            widget.setOffset(x, y);
        } else if (module instanceof TargetHUD target) {
            target.setOffset(x, y);
        } else if (module instanceof HudStats stats) {
            stats.setOffset(x, y);
        }
    }
}
