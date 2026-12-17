package com.he.cheatclient.config;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.extras.AutoArmor;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Exercises the real profile/global loaders, including switching away from an explicit opt-out. */
public final class AutoArmorCheck {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private record Setup(ConfigManager config, AutoArmor armor, BoolSetting keep, NumberSetting delay) {
        static Setup open(Path dir) {
            var armor = new AutoArmor();
            var manager = new ModuleManager();
            manager.all().add(armor);
            CheatClient.MODULES = manager;
            var config = new ConfigManager(dir);
            config.load();
            return new Setup(config, armor, (BoolSetting) armor.settings.get("Keep Elytra"),
                    (NumberSetting) armor.settings.get("Delay"));
        }

        void load(String profile) {
            require(config.loadProfile(profile).equals("Loaded profile " + profile), "load " + profile);
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("autoarmor-check-");
        Path group = dir.resolve("cheatclient");
        Path profiles = group.resolve("profiles");
        Path legacy = profiles.resolve("legacy.json"), noModule = profiles.resolve("empty.json");
        Path hud = profiles.resolve("hud.json"), explicit = profiles.resolve("explicit.json");
        try {
            var state = Setup.open(dir);
            require(state.keep.get() && !state.armor.isEnabled(), "fresh defaults");
            Files.createDirectories(profiles);
            String legacyJson = """
                    {"modules":{"AutoArmor":{"enabled":false,"settings":{"Delay":730}}}}
                    """;
            Files.writeString(legacy, legacyJson);
            Files.writeString(noModule, "{\"kind\":\"combat\",\"modules\":{}}");
            Files.writeString(hud, "{\"kind\":\"hud\",\"modules\":{}}");
            state.keep.set(false);
            state.config.saveProfile("explicit");
            state.load("hud");
            require(!state.keep.get(), "HUD snapshot does not change AutoArmor");
            state.load("legacy");
            require(state.keep.get() && state.delay.get() == 730d, "missing key uses true, keeps old delay");
            require(Files.readString(legacy).equals(legacyJson), "legacy profile not rewritten");
            state.load("explicit");
            require(!state.keep.get(), "explicit opt-out remains false");
            state.load("empty");
            require(state.keep.get(), "missing module also resets the safety setting");
            state.load("explicit");
            state.config.save();
            var restarted = Setup.open(dir);
            require(!restarted.keep.get() && !restarted.armor.isEnabled(), "cold restore false");
            restarted.load("legacy");
            restarted.config.save();
            require(Setup.open(dir).keep.get(), "cold restore true");
            System.out.println("AutoArmorCheck PASS: defaults, explicit opt-out, legacy/absent module, HUD isolation and cold restore");
        } finally {
            CheatClient.MODULES = null;
            for (Path path : List.of(legacy, noModule, hud, explicit, profiles, group,
                    dir.resolve("cheatclient.json"), dir)) Files.deleteIfExists(path);
        }
    }
}
