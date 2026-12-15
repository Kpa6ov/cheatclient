package com.he.cheatclient.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.CheatClient;
import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.misc.Panic;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.Setting;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Named module snapshots ("profiles") living in {@code config/cheatclient/profiles}.
 *
 * <p>This service replaces the former {@code Profiles} module: the ClickGUI's
 * Configs tab and the {@code -cfg} chat commands read the card data, apply,
 * save, rename and delete snapshots through it. It also owns the Next/Previous
 * hotkeys (default {@code ]} and {@code [}), so those keep working with no module
 * registered at all. Nothing here runs automatically on join: a snapshot is
 * applied only when the player picks it.</p>
 */
public final class ProfileService {
    public static ProfileService INSTANCE;

    private static final long CACHE_TTL_MS = 1000L;

    private final List<ProfileInfo> infos = new ArrayList<>();
    private final Map<String, ProfileDetail> details = new HashMap<>();
    private boolean cacheDirty = true;
    private long cacheAt;
    private int nextKey = GLFW.GLFW_KEY_RIGHT_BRACKET;
    private int previousKey = GLFW.GLFW_KEY_LEFT_BRACKET;

    public ProfileService() {
        INSTANCE = this;
    }

    /**
     * What a snapshot is allowed to touch. Old files without a {@code kind} field are
     * combat profiles (existing profiles keep working as PvP configs), and combat
     * snapshots never switch HUD widgets on/off or move them.
     */
    public enum Kind {
        COMBAT("combat", "PVP"),
        HUD("hud", "HUD");

        private final String jsonName;
        private final String badge;

        Kind(String jsonName, String badge) {
            this.jsonName = jsonName;
            this.badge = badge;
        }

        /** Value of the profile file's {@code "kind"} field. */
        public String jsonName() {
            return jsonName;
        }

        /** Short corner badge on the Configs card: {@code PVP} or {@code HUD}. */
        public String badge() {
            return badge;
        }

        /** True when {@code module} belongs to this kind's half of the live state. */
        public boolean includes(Module module) {
            // The pause switch, its bind and its resume list belong to the live config only.
            if (module == null || module instanceof Panic) {
                return false;
            }
            boolean hud = ModuleManager.isHudElement(module);
            return this == HUD ? hud : !hud;
        }

        /** Missing or unknown {@code kind} means combat, for backward compatibility. */
        public static Kind fromJson(String value) {
            return "hud".equalsIgnoreCase(value) ? HUD : COMBAT;
        }
    }

    /**
     * One card: the profile name, its kind, how many modules of that kind the snapshot
     * enables and when it changed.
     */
    public record ProfileInfo(String name, Kind kind, int enabledModules, long modifiedAt) {
    }

    /** One "label: value" line in the profile preview. */
    public record ProfileSetting(String label, String value) {
    }

    /** One enabled module of a snapshot with key settings for the profile preview. */
    public record ProfileModule(String name, List<ProfileSetting> settings) {
    }

    /** Preview contents of one profile snapshot. */
    public record ProfileDetail(int enabledModules, List<ProfileModule> modules) {
    }

    // ------------------------------------------------------------------
    // Hotkeys. Called from ModuleManager.onKey before the module binds so they
    // work with the ClickGUI closed and without any module being registered.
    // ------------------------------------------------------------------

    public boolean handleKey(int key) {
        if (CheatClient.CONFIG == null) {
            return false;
        }
        if (key == nextKey) {
            ChatCommands.reply(CheatClient.CONFIG.cycleProfile(1));
            invalidate();
            return true;
        }
        if (key == previousKey) {
            ChatCommands.reply(CheatClient.CONFIG.cycleProfile(-1));
            invalidate();
            return true;
        }
        return false;
    }

    public int nextKey() {
        return nextKey;
    }

    public int previousKey() {
        return previousKey;
    }

    public void setNextKey(int key) {
        nextKey = key;
    }

    public void setPreviousKey(int key) {
        previousKey = key;
    }

    // ------------------------------------------------------------------
    // Card data. The files are small; a one second cache keeps the render
    // thread from touching the disk on every frame.
    // ------------------------------------------------------------------

    public List<ProfileInfo> profileInfos() {
        refreshInfoCache();
        return infos;
    }

    public ProfileDetail detailOf(String name) {
        refreshInfoCache();
        ProfileDetail cached = details.get(name);
        if (cached != null) {
            return cached;
        }
        ProfileDetail detail = buildDetail(name);
        details.put(name, detail);
        return detail;
    }

    public boolean isActive(String name) {
        return name != null && CheatClient.CONFIG != null
                && name.equalsIgnoreCase(CheatClient.CONFIG.activeProfile());
    }

    /** Left click on a card: apply the snapshot right away, no confirmation. */
    public String applyProfile(String name) {
        if (CheatClient.CONFIG == null) {
            return "Configs unavailable";
        }
        if (name == null || name.isEmpty() || !CheatClient.CONFIG.hasProfile(name)) {
            invalidate();
            return "Профиль не найден: " + name;
        }
        String result = CheatClient.CONFIG.loadProfile(name);
        invalidate();
        if (result != null && result.startsWith("Loaded profile")) {
            return "Профиль применён: " + name;
        }
        return result;
    }

    /** Overwrites the profile file with the live module state. */
    public String saveCurrent(String name) {
        if (CheatClient.CONFIG == null) {
            return "Configs unavailable";
        }
        String result = CheatClient.CONFIG.saveProfile(name);
        CheatClient.CONFIG.save();
        invalidate();
        if (result != null && result.startsWith("Saved profile")) {
            return "Сохранено в профиль: " + name;
        }
        return result;
    }

    /**
     * Creates a profile that starts from the module defaults, not from the live state:
     * every module of the given kind is saved as disabled and every setting as its
     * default value. The snapshot is applied straight away, so the client really ends
     * up empty and the user can then enable what they want and use "Сохранить текущее".
     */
    public String createEmptyProfile(String name) {
        return createEmptyProfile(name, Kind.COMBAT);
    }

    /** Same as {@link #createEmptyProfile(String)} but only for one snapshot kind. */
    public String createEmptyProfile(String name, Kind kind) {
        if (CheatClient.CONFIG == null) {
            return "Configs unavailable";
        }
        Kind safeKind = kind == null ? Kind.COMBAT : kind;
        String result = CheatClient.CONFIG.createBlankProfile(name, safeKind);
        invalidate();
        if (result != null && result.startsWith("Created blank profile")) {
            return "Создан пустой профиль: " + name;
        }
        return result;
    }

    /** Renames the profile file; returns a message for the toast. */
    public String renameProfile(String from, String to) {
        if (CheatClient.CONFIG == null) {
            return "Configs unavailable";
        }
        String error = CheatClient.CONFIG.renameProfile(from, to);
        invalidate();
        if (error == null) {
            return "Переименован: " + to.trim().toLowerCase(Locale.ROOT);
        }
        return error;
    }

    /** Deletes the profile file; returns a message for the toast. */
    public String deleteProfile(String name) {
        if (CheatClient.CONFIG == null) {
            return "Configs unavailable";
        }
        String result = CheatClient.CONFIG.deleteProfile(name);
        invalidate();
        if (result != null && result.startsWith("Deleted profile")) {
            return "Удалён профиль: " + name;
        }
        return result;
    }

    /** First free {@code profile_N} name for the "+ Новый" card. */
    public String nextProfileName() {
        List<String> taken = CheatClient.CONFIG == null ? List.of() : CheatClient.CONFIG.profiles();
        for (int index = 1; index <= 9999; index++) {
            String candidate = "profile_" + index;
            boolean used = false;
            for (String name : taken) {
                if (name.equalsIgnoreCase(candidate)) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                return candidate;
            }
        }
        return "profile_new";
    }

    /** Drops the cached file metadata; the next frame re-reads the profile directory. */
    public void invalidate() {
        cacheDirty = true;
        cacheAt = 0L;
        details.clear();
    }

    public static String modulesLabel(int count) {
        int mod100 = count % 100;
        int mod10 = count % 10;
        String word;
        if (mod100 >= 11 && mod100 <= 14) {
            word = "модулей";
        } else if (mod10 == 1) {
            word = "модуль";
        } else if (mod10 >= 2 && mod10 <= 4) {
            word = "модуля";
        } else {
            word = "модулей";
        }
        return count + " " + word;
    }

    private void refreshInfoCache() {
        long now = System.currentTimeMillis();
        if (!cacheDirty && now - cacheAt < CACHE_TTL_MS) {
            return;
        }
        cacheDirty = false;
        cacheAt = now;
        infos.clear();
        details.clear();
        if (CheatClient.CONFIG == null) {
            return;
        }
        for (String name : CheatClient.CONFIG.profiles()) {
            JsonObject root = readProfile(name);
            Kind kind = kindOf(root);
            infos.add(new ProfileInfo(name, kind, countEnabled(root, kind), modifiedAt(name)));
        }
    }

    /** Profile kind from the file root; absent or unknown means {@link Kind#COMBAT}. */
    public static Kind kindOf(JsonObject root) {
        if (root != null && root.has("kind") && root.get("kind").isJsonPrimitive()) {
            return Kind.fromJson(root.get("kind").getAsString());
        }
        return Kind.COMBAT;
    }

    private ProfileDetail buildDetail(String name) {
        JsonObject root = readProfile(name);
        Kind kind = kindOf(root);
        List<ProfileModule> modules = new ArrayList<>();
        JsonObject snapshots = snapshotModules(root);
        if (snapshots == null) {
            return new ProfileDetail(0, modules);
        }
        for (Map.Entry<String, JsonElement> entry : snapshots.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            Module module = findModule(entry.getKey());
            if (module != null && !kind.includes(module)) {
                continue;
            }
            JsonObject moduleJson = entry.getValue().getAsJsonObject();
            if (!enabled(moduleJson)) {
                continue;
            }
            JsonObject settingsJson = moduleJson.has("settings") && moduleJson.get("settings").isJsonObject()
                    ? moduleJson.getAsJsonObject("settings") : null;
            modules.add(new ProfileModule(entry.getKey(), keySettings(entry.getKey(), settingsJson)));
        }
        modules.sort(Comparator.comparing(ProfileModule::name, String.CASE_INSENSITIVE_ORDER));
        return new ProfileDetail(modules.size(), modules);
    }

    /**
     * HUD placement and scale, or up to three other settings. The live module definitions
     * provide the order and labels; a snapshot of an unknown module falls back to
     * the raw JSON keys.
     */
    private static List<ProfileSetting> keySettings(String moduleName, JsonObject settingsJson) {
        List<ProfileSetting> settings = new ArrayList<>();
        if (settingsJson == null) {
            return settings;
        }
        Module module = findModule(moduleName);
        if (module != null && settingsJson.has("Offset X") && settingsJson.has("Offset Y")
                && com.he.cheatclient.module.ModuleManager.isHudElement(module)) {
            for (String key : List.of("Offset X", "Offset Y", "HUD Anchor", "Layout")) {
                if (!settingsJson.has(key) || !settingsJson.get(key).isJsonPrimitive()) continue;
                String value = formatValue(settingsJson.get(key));
                if (!key.equals("HUD Anchor") || !value.equals("Legacy"))
                    settings.add(new ProfileSetting(key, value));
            }
            for (String key : List.of("Panel Zoom", "Scale", "Widget Scale")) {
                if (!settingsJson.has(key) || !settingsJson.get(key).isJsonPrimitive()) continue;
                settings.add(new ProfileSetting(key, formatValue(settingsJson.get(key))));
                break;
            }
            return settings;
        }
        if (module != null) {
            for (Setting<?> setting : module.settings.all()) {
                if (settings.size() >= 3) {
                    break;
                }
                if (setting instanceof KeybindSetting || !setting.visible()) {
                    continue;
                }
                JsonElement value = settingsJson.get(setting.name);
                if (value == null) {
                    continue;
                }
                settings.add(new ProfileSetting(setting.name, formatValue(value)));
            }
        }
        if (settings.isEmpty()) {
            for (Map.Entry<String, JsonElement> entry : settingsJson.entrySet()) {
                if (settings.size() >= 3) {
                    break;
                }
                if (entry.getKey().equalsIgnoreCase("Bind")) {
                    continue;
                }
                settings.add(new ProfileSetting(entry.getKey(), formatValue(entry.getValue())));
            }
        }
        return settings;
    }

    private static Module findModule(String name) {
        if (CheatClient.MODULES == null) {
            return null;
        }
        for (Module module : CheatClient.MODULES.all()) {
            if (module.name.equalsIgnoreCase(name)) {
                return module;
            }
        }
        return null;
    }

    private static int countEnabled(JsonObject root, Kind kind) {
        JsonObject snapshots = snapshotModules(root);
        if (snapshots == null) {
            return 0;
        }
        int count = 0;
        for (Map.Entry<String, JsonElement> entry : snapshots.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            Module module = findModule(entry.getKey());
            if (module != null && !kind.includes(module)) {
                continue;
            }
            if (enabled(entry.getValue().getAsJsonObject())) {
                count++;
            }
        }
        return count;
    }

    private static boolean enabled(JsonObject moduleJson) {
        JsonElement value = moduleJson.get("enabled");
        return value != null && value.isJsonPrimitive() && value.getAsBoolean();
    }

    private static JsonObject snapshotModules(JsonObject root) {
        if (root == null || !root.has("modules") || !root.get("modules").isJsonObject()) {
            return null;
        }
        return root.getAsJsonObject("modules");
    }

    private static JsonObject readProfile(String name) {
        try {
            Path file = profileDir().resolve(name + ".json");
            if (!Files.isRegularFile(file)) {
                return null;
            }
            return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        } catch (Exception exception) {
            return null;
        }
    }

    private static long modifiedAt(String name) {
        try {
            Path file = profileDir().resolve(name + ".json");
            return Files.isRegularFile(file) ? Files.getLastModifiedTime(file).toMillis() : 0L;
        } catch (Exception exception) {
            return 0L;
        }
    }

    private static Path profileDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("cheatclient").resolve("profiles");
    }

    private static String formatValue(JsonElement value) {
        if (value == null || value.isJsonNull()) {
            return "—";
        }
        if (value.isJsonObject()) {
            return "…";
        }
        if (value.isJsonArray()) {
            return value.getAsJsonArray().size() + " зап.";
        }
        var primitive = value.getAsJsonPrimitive();
        if (primitive.isBoolean()) {
            return primitive.getAsBoolean() ? "вкл" : "выкл";
        }
        if (primitive.isNumber()) {
            double number = primitive.getAsDouble();
            if (Math.abs(number - Math.rint(number)) < 1e-6) {
                return String.valueOf((long) Math.rint(number));
            }
            String text = String.format(Locale.ROOT, "%.2f", number);
            while (text.endsWith("0")) {
                text = text.substring(0, text.length() - 1);
            }
            if (text.endsWith(".")) {
                text = text.substring(0, text.length() - 1);
            }
            return text;
        }
        String text = primitive.getAsString();
        if (text.length() > 18) {
            text = text.substring(0, 17) + "…";
        }
        return text;
    }
}
