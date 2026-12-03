package com.he.cheatclient.module.misc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.CheatClient;
import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.ModeSetting;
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
 * Selector for {@link com.he.cheatclient.config.ConfigManager} snapshots. The
 * ClickGUI draws a grid of profile cards (see {@code ClickGuiScreen}); the
 * ModeSetting is hidden from the settings panel and only keeps the active
 * profile persisted in the config, while the two keybinds cycle profiles
 * without opening the GUI.
 */
public class Profiles extends Module {
    public static Profiles INSTANCE;

    private static final long CACHE_TTL_MS = 1000L;
    private static final String NONE = "None";

    /** Hidden persistence channel for the active profile. */
    private final ModeSetting profile = add(new ModeSetting("Profile", NONE, NONE));
    private final KeybindSetting next = add(new KeybindSetting("Next", GLFW.GLFW_KEY_RIGHT_BRACKET));
    private final KeybindSetting previous = add(new KeybindSetting("Previous", GLFW.GLFW_KEY_LEFT_BRACKET));
    private final BoolSetting autoLoad = add(new BoolSetting("AutoLoad", true));
    private final BoolSetting announce = add(new BoolSetting("Announce", true));

    private final List<ProfileInfo> infos = new ArrayList<>();
    private final Map<String, ProfileDetail> details = new HashMap<>();
    private boolean cacheDirty = true;
    private long cacheAt;

    public Profiles() {
        super("Profiles", "Named hvh configs with per-server auto-load", Category.MISC);
        INSTANCE = this;
        setEnabled(true);
    }

    /** One card: the profile name and how many modules its snapshot enables. */
    public record ProfileInfo(String name, int enabledModules) {
    }

    /** One "label: value" line in the profile preview. */
    public record ProfileSetting(String label, String value) {
    }

    /** One enabled module of a snapshot with up to three key settings. */
    public record ProfileModule(String name, List<ProfileSetting> settings) {
    }

    /** Preview contents of one profile snapshot. */
    public record ProfileDetail(int enabledModules, List<ProfileModule> modules) {
    }

    @Override
    public void onTick() {
        String selected = profile.get();
        if (selected == null || selected.isEmpty() || NONE.equalsIgnoreCase(selected)) {
            if (!CheatClient.CONFIG.activeProfile().isEmpty()) {
                CheatClient.CONFIG.clearActive();
            }
            return;
        }
        if (!selected.equalsIgnoreCase(CheatClient.CONFIG.activeProfile())) {
            if (!CheatClient.CONFIG.hasProfile(selected)) {
                // The file was removed outside the game; reset instead of retrying every tick.
                setActive(NONE);
                if (announce.get()) {
                    ChatCommands.reply("Profile " + selected + " is missing");
                }
                return;
            }
            String result = CheatClient.CONFIG.loadProfile(selected);
            invalidate();
            if (announce.get()) {
                ChatCommands.reply(result);
            }
        }
    }

    /** Keybinds are global: they work even when the ClickGUI is closed. */
    public static boolean handleKey(int key) {
        Profiles profiles = INSTANCE;
        if (profiles == null || !profiles.isEnabled()) {
            return false;
        }
        if (profiles.next.isBound() && key == profiles.next.get()) {
            ChatCommands.reply(CheatClient.CONFIG.cycleProfile(1));
            profiles.invalidate();
            return true;
        }
        if (profiles.previous.isBound() && key == profiles.previous.get()) {
            ChatCommands.reply(CheatClient.CONFIG.cycleProfile(-1));
            profiles.invalidate();
            return true;
        }
        return false;
    }

    /**
     * Rebuilds the hidden selector's mode list from the files on disk. The
     * ClickGUI card grid reads the same directory and refreshes its own cache.
     */
    public void refreshModes() {
        invalidate();
        if (CheatClient.CONFIG == null) {
            return;
        }
        List<String> names = new ArrayList<>();
        names.add(NONE);
        names.addAll(CheatClient.CONFIG.profiles());
        profile.setModes(names.toArray(new String[0]));
    }

    public void setActive(String name) {
        String value = name == null || name.isBlank() ? NONE : name;
        if (NONE.equalsIgnoreCase(value)) {
            value = NONE;
        }
        boolean known = false;
        for (String mode : profile.modes()) {
            if (mode.equals(value)) {
                known = true;
                break;
            }
        }
        if (!known) {
            refreshModes();
        }
        profile.set(value);
        invalidate();
    }

    public String selected() {
        String value = profile.get();
        return value == null || value.isEmpty() ? NONE : value;
    }

    public boolean autoLoad() {
        return autoLoad.get();
    }

    public void setAutoLoad(boolean value) {
        autoLoad.set(value);
    }

    public boolean announce() {
        return announce.get();
    }

    /** Drops the cached file metadata; the next frame re-reads the profile directory. */
    public void invalidate() {
        cacheDirty = true;
        cacheAt = 0L;
        details.clear();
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
            infos.add(new ProfileInfo(name, countEnabled(readProfile(name))));
        }
    }

    private ProfileDetail buildDetail(String name) {
        JsonObject root = readProfile(name);
        List<ProfileModule> modules = new ArrayList<>();
        JsonObject snapshots = snapshotModules(root);
        if (snapshots == null) {
            return new ProfileDetail(0, modules);
        }
        for (Map.Entry<String, JsonElement> entry : snapshots.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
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
     * Up to three named settings from the snapshot. The live module definitions
     * provide the order and labels; a snapshot of an unknown module falls back to
     * the raw JSON keys.
     */
    private static List<ProfileSetting> keySettings(String moduleName, JsonObject settingsJson) {
        List<ProfileSetting> settings = new ArrayList<>();
        if (settingsJson == null) {
            return settings;
        }
        Module module = findModule(moduleName);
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

    private static int countEnabled(JsonObject root) {
        JsonObject snapshots = snapshotModules(root);
        if (snapshots == null) {
            return 0;
        }
        int count = 0;
        for (Map.Entry<String, JsonElement> entry : snapshots.entrySet()) {
            if (entry.getValue().isJsonObject() && enabled(entry.getValue().getAsJsonObject())) {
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
