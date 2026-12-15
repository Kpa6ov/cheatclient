package com.he.cheatclient.config;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.ItemPanel;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.render.PlayerESP;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class OverheadProfileCheck {
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private record Setup(PlayerESP gear, Nametags names, ConfigManager config) {
        static Setup open(Path dir) {
            var manager = new ModuleManager();
            var gear = new PlayerESP();
            var names = new Nametags();
            manager.all().addAll(List.of(gear, names));
            CheatClient.MODULES = manager;
            var config = new ConfigManager(dir);
            config.load();
            return new Setup(gear, names, config);
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("overhead-profile-check-");
        Path config = dir.resolve("cheatclient.json");
        Path group = dir.resolve("cheatclient");
        Path profiles = group.resolve("profiles");
        Path oldGear = profiles.resolve("old_gear.json");
        Path oldNames = profiles.resolve("old_names.json");
        Path emptyGear = profiles.resolve("empty_gear.json");
        Path mixedLegacy = profiles.resolve("mixed_legacy.json");
        try {
            var base = Setup.open(dir);
            var kind = ItemPanel.Kind.ARMOR;
            require(base.gear.itemFilter(kind).get().equals(ItemPanel.defaults(kind)), "new default");
            require(!base.gear.isEnabled() && !base.names.isEnabled(), "no enable on load");
            Files.createDirectories(profiles);
            Files.writeString(oldGear, """
                    {"modules":{"PlayerESP":{"enabled":false,"settings":{"ItemPanel":false}}}}
                    """);
            Files.writeString(oldNames, """
                    {"kind":"hud","modules":{"Nametags":{"enabled":false,"settings":{"Distance":false}}}}
                    """);
            Files.writeString(emptyGear, """
                    {"modules":{"PlayerESP":{"enabled":false,"settings":{"ItemFilterArmor":[],"ItemHudScale":145}}}}
                    """);
            base.gear.itemArmor.set(false);
            base.names.plateOpacity.set(10d);
            base.names.ping.set(false);
            require(base.config.loadProfile("empty_gear").startsWith("Loaded"), "read empty");
            require(base.gear.itemFilter(kind).get().isEmpty(), "empty means no labels");
            require(base.gear.itemHudScale.get() == 145d && base.gear.itemArmor.get(), "missing appearance defaults");
            require(base.names.plateOpacity.get() == 10d && !base.names.ping.get(), "other kind unchanged");
            base.config.save();
            var restarted = Setup.open(dir);
            require(restarted.gear.itemFilter(kind).get().isEmpty(), "empty survives file restart");
            require(restarted.gear.itemHudScale.get() == 145d && restarted.names.plateOpacity.get() == 10d, "scale/alpha persist");
            require(restarted.config.loadProfile("old_gear").startsWith("Loaded"), "read old gear");
            require(restarted.gear.itemFilter(kind).get().equals(ItemPanel.defaults(kind)), "absent filter means defaults");
            require(restarted.gear.itemHudScale.get() == 100d && !restarted.gear.panel.get(), "old panel flag survives");
            require(restarted.config.loadProfile("old_names").startsWith("Loaded"), "read old names");
            require(restarted.names.plateOpacity.get() == 82d && restarted.names.ping.get()
                    && !restarted.names.distance.get() && !restarted.gear.panel.get(), "preserve old flags and other profile half");
            require(!restarted.gear.isEnabled() && !restarted.names.isEnabled(), "layers remained disabled");
            Files.writeString(mixedLegacy, """
                    {"modules":{"PlayerESP":{"enabled":false,"settings":{
                      "ItemFilterSword":["minecraft:sharpness","minecraft:power","fixture:unknown"],
                      "ItemFilterBow":["minecraft:punch"],"ItemFilterArmor":[]
                    }}}}
                    """);
            require(restarted.config.loadProfile("mixed_legacy").startsWith("Loaded"), "read old mixed selections");
            var sword = ItemPanel.Kind.SWORD;
            var bow = ItemPanel.Kind.BOW;
            var persistedSword = List.of("minecraft:sharpness", "minecraft:power", "fixture:unknown");
            require(ItemPanel.available(sword).contains("minecraft:sharpness")
                    && !ItemPanel.available(sword).contains("minecraft:power")
                    && !ItemPanel.available(sword).contains("fixture:unknown"), "incompatible IDs are not offered");
            require(restarted.gear.itemFilter(sword).get().equals(persistedSword), "reading must not rewrite profile");
            restarted.config.save();
            var migrated = Setup.open(dir);
            require(migrated.gear.itemFilter(sword).get().equals(persistedSword), "hidden IDs survive restart");
            require(migrated.gear.itemFilter(bow).get().equals(List.of("minecraft:punch"))
                    && migrated.gear.itemFilter(kind).get().isEmpty(), "other categories unchanged");
            System.out.println("OverheadProfileCheck PASS: defaults, old keys, profile split and mixed saved IDs round trip");
        } finally {
            CheatClient.MODULES = null;
            for (Path p : List.of(config, oldGear, oldNames, emptyGear, mixedLegacy, profiles, group, dir)) Files.deleteIfExists(p);
        }
    }
}
