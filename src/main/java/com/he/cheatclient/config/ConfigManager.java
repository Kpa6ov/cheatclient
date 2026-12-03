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
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.util.Friends;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
 *     including the active profile name and the autoload/announce preferences.</li>
 * </ul>
 */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern PROFILE_NAME = Pattern.compile("[\\p{L}\\p{N}_-]{1,32}");

    private final Path path = FabricLoader.getInstance().getConfigDir().resolve("cheatclient.json");
    private final Path profilesDir = FabricLoader.getInstance().getConfigDir()
            .resolve("cheatclient").resolve("profiles");
    public final Map<String, int[]> panelPositions = new HashMap<>();
    private final Map<String, String> serverProfiles = new LinkedHashMap<>();
    /** Per-server module snapshots: every server keeps its own tuned state. */
    private final Map<String, JsonObject> serverStates = new LinkedHashMap<>();
    private String currentServer = "";
    private boolean restoringServer;

    private String activeProfile = "";
    private String guiTab = "MODULES";
    private String guiCategory = "COMBAT";
    private boolean perServer = false;
    private boolean profileAutoLoad = true;
    private boolean profileAnnounce = true;

    public String activeProfile() {
        return activeProfile;
    }

    public boolean profileAutoLoad() {
        return profileAutoLoad;
    }

    public void setProfileAutoLoad(boolean value) {
        profileAutoLoad = value;
    }

    public boolean profileAnnounce() {
        return profileAnnounce;
    }

    public void setProfileAnnounce(boolean value) {
        profileAnnounce = value;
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

        root.addProperty("perServer", perServer);

        // Profiles state lives outside the module list now; the removed Profiles
        // module used to persist the selection inside its hidden ModeSetting.
        root.addProperty("activeProfile", activeProfile);
        root.addProperty("autoload", profileAutoLoad);
        root.addProperty("announce", profileAnnounce);

        JsonObject servers = new JsonObject();
        serverProfiles.forEach(servers::addProperty);
        root.add("servers", servers);

        JsonObject states = new JsonObject();
        serverStates.forEach(states::add);
        root.add("serverStates", states);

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

            if (root.has("servers")) {
                JsonObject servers = root.getAsJsonObject("servers");
                for (String address : servers.keySet()) {
                    serverProfiles.put(address, servers.get(address).getAsString());
                }
            }

            if (root.has("perServer")) {
                perServer = root.get("perServer").getAsBoolean();
            }

            if (root.has("serverStates")) {
                JsonObject states = root.getAsJsonObject("serverStates");
                for (String address : states.keySet()) {
                    if (states.get(address).isJsonObject()) {
                        serverStates.put(address, states.getAsJsonObject(address));
                    }
                }
            }

            // The saved state is already the active profile's state; do not reload it
            // on startup and throw away edits made after the last profile switch.
            loadProfilePreferences(root);
        } catch (Exception exception) {
            CheatClient.LOGGER.warn("Failed to load config", exception);
        }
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

    public String bindServer(String rawServer, String rawProfile) {
        String server = normalizeServer(rawServer);
        String name = normalizeName(rawProfile);
        if (server.isEmpty()) {
            return "Usage: -cfg bind <server> <profile>";
        }
        if (name == null || !profiles().contains(name)) {
            return "No profile named " + rawProfile;
        }
        serverProfiles.put(server, name);
        return "Server " + server + " will load " + name;
    }

    public String unbindServer(String rawServer) {
        String server = normalizeServer(rawServer);
        if (serverProfiles.remove(server) == null) {
            return "No binding for " + server;
        }
        return "Removed binding for " + server;
    }

    public Map<String, String> serverBindings() {
        return Map.copyOf(serverProfiles);
    }

    /**
     * Called from the Fabric join event. A background Multiacc connection must not
     * swap the profile of the session the player is actually looking at. The event
     * can run off the render thread, so the actual switch is deferred.
     */
    public void onServerJoin(ClientPlayNetworkHandler handler, MinecraftClient client) {
        if (MultiSessionManager.isBackground() || handler != client.getNetworkHandler()) {
            return;
        }
        String address = client.isInSingleplayer()
                ? "singleplayer"
                : client.getCurrentServerEntry() == null ? "" : client.getCurrentServerEntry().address;

        // Per-server state: each server keeps its own enabled modules and settings.
        if (perServer && !address.isEmpty()) {
            client.execute(() -> {
                if (handler != client.getNetworkHandler()) {
                    return;
                }
                String key = normalizeServer(address);
                JsonObject snapshot = serverStates.get(key);
                if (snapshot != null) {
                    restoringServer = true;
                    try {
                        applyState(snapshot.deepCopy());
                    } finally {
                        restoringServer = false;
                    }
                } else {
                    JsonObject fresh = new JsonObject();
                    writeState(fresh);
                    serverStates.put(key, fresh);
                }
                currentServer = key;
            });
        }

        // Autoload/announce for the bound profile lives in the service now.
        ProfileService service = ProfileService.INSTANCE;
        if (service != null) {
            service.onServerJoin(handler, client, address);
        }
    }

    /** Leaves: freeze the live state into the slot of the server we just left. */
    public void onServerLeave() {
        if (!perServer || currentServer.isEmpty() || restoringServer) {
            currentServer = "";
            return;
        }
        JsonObject snapshot = new JsonObject();
        writeState(snapshot);
        serverStates.put(currentServer, snapshot);
        currentServer = "";
        save();
    }

    public boolean perServer() {
        return perServer;
    }

    public void setPerServer(boolean value) {
        perServer = value;
        save();
    }

    public String loadForServer(String address) {
        String key = normalizeServer(address);
        if (key.isEmpty()) {
            return null;
        }
        String name = serverProfiles.get(key);
        if (name == null) {
            int colon = key.indexOf(':');
            if (colon > 0) {
                name = serverProfiles.get(key.substring(0, colon));
            }
        }
        if (name == null) {
            return null;
        }
        if (!profiles().contains(name)) {
            return "Profile " + name + " bound to " + key + " is missing";
        }
        return loadProfile(name);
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
     * Restores the active profile name plus the autoload/announce preferences.
     * Configs written before the Profiles module was removed kept them in that
     * module's settings; those values are migrated once and then persisted at the
     * top level under {@code activeProfile}, {@code autoload} and {@code announce}.
     */
    private void loadProfilePreferences(JsonObject root) {
        boolean hasActive = root.has("activeProfile") && root.get("activeProfile").isJsonPrimitive();
        if (hasActive) {
            activeProfile = root.get("activeProfile").getAsString();
        }
        if (root.has("autoload")) {
            profileAutoLoad = root.get("autoload").getAsBoolean();
        }
        if (root.has("announce")) {
            profileAnnounce = root.get("announce").getAsBoolean();
        }

        JsonObject legacy = legacyProfilesSettings(root);
        if (legacy != null) {
            if (!hasActive && legacy.has("Profile") && legacy.get("Profile").isJsonPrimitive()) {
                String name = legacy.get("Profile").getAsString();
                if (!"None".equalsIgnoreCase(name)) {
                    activeProfile = name;
                }
            }
            if (!root.has("autoload") && legacy.has("AutoLoad")) {
                profileAutoLoad = legacy.get("AutoLoad").getAsBoolean();
            }
            if (!root.has("announce") && legacy.has("Announce")) {
                profileAnnounce = legacy.get("Announce").getAsBoolean();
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

    private static String normalizeServer(String raw) {
        if (raw == null) {
            return "";
        }
        String server = raw.trim().toLowerCase(Locale.ROOT);
        while (server.endsWith("/")) {
            server = server.substring(0, server.length() - 1);
        }
        return server;
    }
}
