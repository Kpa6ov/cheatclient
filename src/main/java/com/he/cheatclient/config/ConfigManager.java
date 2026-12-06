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
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.render.HUD;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.HudWidget;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.util.Friends;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Two layers on purpose:
 * <ul>
 *     <li>{@code cheatclient.json} keeps the live state plus global things (theme, friends, panels);</li>
 *     <li>{@code cheatclient/profiles/<name>.json} keeps module snapshots that can be swapped
 *     mid-game. {@link ProfileService} exposes the cards and hotkeys; this class only stores,
 *     including the active profile name.</li>
 * </ul>
 *
 * <p>Settings are universal: nothing is loaded or swapped automatically when the player
 * joins a world or a server. A snapshot is applied only by hand (Configs tab or
 * {@code -cfg load}).</p>
 */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern PROFILE_NAME = Pattern.compile("[\\p{L}\\p{N}_-]{1,32}");
    /** Set once after the one-time HUD migration, so later launches never touch HUD state. */
    private static final String HUD_DEFAULTS_OFF = "hudDefaultsOff";

    private final Path path = FabricLoader.getInstance().getConfigDir().resolve("cheatclient.json");
    private final Path profilesDir = FabricLoader.getInstance().getConfigDir()
            .resolve("cheatclient").resolve("profiles");
    public final Map<String, int[]> panelPositions = new HashMap<>();

    /**
     * Modules exactly as their constructors build them (everything off, every setting
     * at its default), captured before the saved state is applied. The "+ Новый"
     * profile is written from this snapshot, never from the live state.
     */
    private JsonObject pristineModules;
    private boolean hudDefaultsOff;

    private String activeProfile = "";
    private String guiTab = "MODULES";
    private String guiCategory = "COMBAT";

    public String activeProfile() {
        return activeProfile;
    }

    /** Last ClickGUI tab/category; restored on the next open and across restarts. */
    public String guiTab() {
        return guiTab;
    }

    public String guiCategory() {
        return guiCategory;
    }

    public void setGuiSelection(String tab, String category) {
        guiTab = tab;
        guiCategory = category;
    }

    public void save() {
        JsonObject root = new JsonObject();
        writeState(root);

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
        theme.addProperty("uiScale", Theme.uiScale);
        theme.addProperty("sounds", Theme.sounds);
        root.add("theme", theme);

        JsonObject gui = new JsonObject();
        gui.addProperty("tab", guiTab);
        gui.addProperty("category", guiCategory);
        root.add("gui", gui);

        root.addProperty("activeProfile", activeProfile);
        root.addProperty(HUD_DEFAULTS_OFF, hudDefaultsOff);

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root));
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Failed to save config", exception);
        }
    }

    public void load() {
        // The constructors are the only place that still knows the defaults: capture
        // them before the saved state overwrites every setting.
        capturePristineState();
        if (!Files.exists(path)) {
            // Fresh install: there is nothing to migrate, but the flag must already be
            // true so the first save never looks like an old config on the next launch.
            hudDefaultsOff = true;
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();

            hudDefaultsOff = root.has(HUD_DEFAULTS_OFF)
                    && root.get(HUD_DEFAULTS_OFF).isJsonPrimitive()
                    && root.get(HUD_DEFAULTS_OFF).getAsBoolean();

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
                if (theme.has("uiScale")) {
                    Theme.setUiScale(theme.get("uiScale").getAsFloat());
                }
                Theme.sounds = !theme.has("sounds") || theme.get("sounds").getAsBoolean();
            }

            if (root.has("gui")) {
                JsonObject gui = root.getAsJsonObject("gui");
                if (gui.has("tab")) {
                    guiTab = gui.get("tab").getAsString();
                }
                if (gui.has("category")) {
                    guiCategory = gui.get("category").getAsString();
                }
            }

            applyState(root);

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

            // The saved state is already the active profile's state; do not reload it
            // on startup and throw away edits made after the last profile switch.
            loadProfilePreferences(root);

            if (!hudDefaultsOff) {
                migrateHudDefaults();
            }
        } catch (Exception exception) {
            CheatClient.LOGGER.warn("Failed to load config", exception);
        }
    }

    /**
     * One-time migration for configs written before visual HUD elements became opt-in:
     * turn every HUD overlay off once, then remember it under {@code hudDefaultsOff}.
     * From the next launch on the flag is present and the user's own HUD choices win.
     */
    private void migrateHudDefaults() {
        int disabled = 0;
        for (Module module : CheatClient.MODULES.all()) {
            if (module.isEnabled() && isVisualHud(module)) {
                module.setEnabled(false);
                disabled++;
            }
        }
        hudDefaultsOff = true;
        CheatClient.LOGGER.info("HUD defaults migration: disabled {} widget(s)", disabled);
        // Persist both the flag and the now-all-off state right away, so a crash before
        // the next save cannot leave the old widget pile enabled.
        save();
    }

    /**
     * Everything the HUD editor lists as an element ({@link HudWidget} implementations,
     * {@link HudStats}, {@link TargetHUD}, {@link Nametags}) plus the watermark/array-list
     * overlay {@link HUD}. These are the visual readouts that must not switch on by
     * themselves.
     */
    private static boolean isVisualHud(Module module) {
        return module instanceof HudWidget
                || module instanceof HudStats
                || module instanceof TargetHUD
                || module instanceof Nametags
                || module instanceof HUD;
    }

    /**
     * Writes a new profile from the captured constructor defaults: every module is
     * {@code enabled: false} and every setting holds its default value. Nothing of the
     * live state is copied. The file is applied immediately and becomes the active
     * profile, so the modules really do switch off and the settings reset.
     */
    public String createBlankProfile(String rawName) {
        String name = normalizeName(rawName);
        if (name == null) {
            return "Profile name: 1-32 letters, digits, _ -";
        }
        JsonObject root = blankState();
        try {
            Files.createDirectories(profilesDir);
            Files.writeString(profileFile(name), GSON.toJson(root));
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Failed to save blank profile {}", name, exception);
            return "Could not save profile " + name;
        }
        // Apply at once: modules switch off and settings return to their defaults; the
        // user then enables what they want and saves with "Сохранить текущее".
        applyState(root);
        activeProfile = name;
        // Persist the applied state and the new active profile, otherwise a restart
        // would bring the old live state back from cheatclient.json.
        save();
        invalidateProfileCache();
        CheatClient.LOGGER.info("Created blank profile {}", name);
        return "Created blank profile " + name;
    }

    /** Snapshot with every module disabled and every setting at its constructor default. */
    private JsonObject blankState() {
        JsonObject root = new JsonObject();
        JsonObject modules = new JsonObject();
        for (Module module : CheatClient.MODULES.all()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("enabled", false);
            JsonObject settings = new JsonObject();
            JsonObject pristine = pristineModules == null ? null
                    : pristineModules.getAsJsonObject(module.name);
            if (pristine != null && pristine.has("settings")
                    && pristine.get("settings").isJsonObject()) {
                JsonObject defaults = pristine.getAsJsonObject("settings");
                for (String key : defaults.keySet()) {
                    settings.add(key, defaults.get(key).deepCopy());
                }
            }
            entry.add("settings", settings);
            modules.add(module.name, entry);
        }
        root.add("modules", modules);
        return root;
    }

    /**
     * Keeps the module state as the constructors left it: nothing loaded yet, so every
     * enabled flag is false and every setting still holds the value passed to its
     * constructor.
     */
    private void capturePristineState() {
        if (pristineModules != null || CheatClient.MODULES == null) {
            return;
        }
        JsonObject root = new JsonObject();
        writeState(root);
        pristineModules = root.getAsJsonObject("modules");
    }

    /** Snapshot of every gameplay module. */
    public String saveProfile(String rawName) {
        String name = normalizeName(rawName);
        if (name == null) {
            return "Profile name: 1-32 letters, digits, _ -";
        }
        JsonObject root = new JsonObject();
        writeState(root);
        try {
            Files.createDirectories(profilesDir);
            Files.writeString(profileFile(name), GSON.toJson(root));
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Failed to save profile {}", name, exception);
            return "Could not save profile " + name;
        }
        activeProfile = name;
        invalidateProfileCache();
        return "Saved profile " + name;
    }

    public String loadProfile(String rawName) {
        String name = normalizeName(rawName);
        if (name == null) {
            return "Unknown profile";
        }
        Path file = profileFile(name);
        if (!Files.exists(file)) {
            return "No profile named " + name;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            applyState(root);
        } catch (Exception exception) {
            CheatClient.LOGGER.warn("Failed to load profile {}", name, exception);
            return "Profile " + name + " is broken";
        }
        activeProfile = name;
        invalidateProfileCache();
        return "Loaded profile " + name;
    }

    /** Moves a profile file; the live state is untouched. */
    public String renameProfile(String rawFrom, String rawTo) {
        String from = normalizeName(rawFrom);
        String to = normalizeName(rawTo);
        if (from == null || to == null) {
            return "Имя: 1-32 буквы, цифры, _ -";
        }
        if (from.equals(to)) {
            return "Имя не изменилось";
        }
        Path source = profileFile(from);
        Path destination = profileFile(to);
        if (!Files.exists(source)) {
            return "Нет конфига " + from;
        }
        if (Files.exists(destination)) {
            return "Имя занято: " + to;
        }
        try {
            Files.move(source, destination);
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Failed to rename profile {} -> {}", from, to, exception);
            return "Не удалось переименовать";
        }
        if (from.equals(activeProfile)) {
            activeProfile = to;
        }
        invalidateProfileCache();
        return null;
    }

    public String deleteProfile(String rawName) {
        String name = normalizeName(rawName);
        if (name == null) {
            return "Unknown profile";
        }
        Path file = profileFile(name);
        if (!Files.exists(file)) {
            return "No profile named " + name;
        }
        try {
            Files.delete(file);
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Failed to delete profile {}", name, exception);
            return "Could not delete profile " + name;
        }
        if (name.equals(activeProfile)) {
            activeProfile = "";
        }
        invalidateProfileCache();
        return "Deleted profile " + name;
    }

    public String cycleProfile(int direction) {
        List<String> names = profiles();
        if (names.isEmpty()) {
            return "No profiles yet: -cfg save <name>";
        }
        int index = names.indexOf(activeProfile);
        int next = index < 0
                ? (direction >= 0 ? 0 : names.size() - 1)
                : Math.floorMod(index + direction, names.size());
        return loadProfile(names.get(next));
    }

    public List<String> profiles() {
        if (!Files.isDirectory(profilesDir)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(profilesDir)) {
            return stream.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".json"))
                    .map(name -> name.substring(0, name.length() - ".json".length()))
                    .sorted()
                    .toList();
        } catch (IOException exception) {
            return List.of();
        }
    }

    public boolean hasProfile(String rawName) {
        String name = normalizeName(rawName);
        return name != null && Files.exists(profileFile(name));
    }

    private void writeState(JsonObject root) {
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
    }

    private void applyState(JsonObject root) {
        if (!root.has("modules")) {
            return;
        }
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
            // A snapshot must switch modules off as well, not only on.
            module.setEnabled(entry.has("enabled") && entry.get("enabled").getAsBoolean());
        }
    }

    /**
     * Restores the active profile name. Configs written before the Profiles module
     * was removed kept the selection in that module's settings; the value is
     * migrated once and then persisted at the top level under {@code activeProfile}.
     */
    private void loadProfilePreferences(JsonObject root) {
        boolean hasActive = root.has("activeProfile") && root.get("activeProfile").isJsonPrimitive();
        if (hasActive) {
            activeProfile = root.get("activeProfile").getAsString();
        }

        JsonObject legacy = legacyProfilesSettings(root);
        if (legacy != null && !hasActive && legacy.has("Profile") && legacy.get("Profile").isJsonPrimitive()) {
            String name = legacy.get("Profile").getAsString();
            if (!"None".equalsIgnoreCase(name)) {
                activeProfile = name;
            }
        }
        // A profile file removed outside the game must not stay "active".
        if (!activeProfile.isEmpty() && !profiles().contains(activeProfile)) {
            activeProfile = "";
        }
    }

    /** Settings of the removed {@code Profiles} module, or null when absent. */
    private static JsonObject legacyProfilesSettings(JsonObject root) {
        if (!root.has("modules") || !root.get("modules").isJsonObject()) {
            return null;
        }
        JsonObject modules = root.getAsJsonObject("modules");
        if (!modules.has("Profiles") || !modules.get("Profiles").isJsonObject()) {
            return null;
        }
        JsonObject module = modules.getAsJsonObject("Profiles");
        if (!module.has("settings") || !module.get("settings").isJsonObject()) {
            return null;
        }
        return module.getAsJsonObject("settings");
    }

    private static void invalidateProfileCache() {
        ProfileService service = ProfileService.INSTANCE;
        if (service != null) {
            service.invalidate();
        }
    }

    private Path profileFile(String name) {
        return profilesDir.resolve(name + ".json");
    }

    private static String normalizeName(String raw) {
        if (raw == null) {
            return null;
        }
        String name = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '-');
        if (name.equals("none")) {
            return null;
        }
        return PROFILE_NAME.matcher(name).matches() ? name : null;
    }
}
