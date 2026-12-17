package com.he.cheatclient.config;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.statistics.CenterData;
import com.he.cheatclient.gui.statistics.StatisticsCenterEntry;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.render.HudStats;
import com.he.cheatclient.module.render.StatisticsHud;
import com.he.cheatclient.module.render.FightTracker;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import org.lwjgl.glfw.GLFW;

public final class StatisticsSettingsCheck {
    private record Widgets(StatisticsHud stats,FightTracker fight,HudStats old) {}
    private static Widgets fresh() {
        var m=new ModuleManager();
        CheatClient.MODULES=m;
        var widgets=new Widgets(new StatisticsHud(),new FightTracker(),new HudStats());
        m.all().add(widgets.old());
        m.all().add(widgets.stats());
        m.all().add(widgets.fight());
        return widgets;
    }
    private static void must(boolean condition,String name) {
        if(!condition)throw new AssertionError(name);
    }
    public static void main(String[] args) throws Exception {
        Path sandbox=Files.createTempDirectory("statistics-settings-check-").toAbsolutePath().normalize();
        try {
            Files.writeString(sandbox.resolve("cheatclient.json"), """
                {"hudDefaultsOff":true,"modules":{"HudStats":{"enabled":false,"settings":{"Armor":false}}}}
                """);
            var first=fresh();
            var config=new ConfigManager(sandbox);
            config.load();
            must(!first.stats().isEnabled()&&!first.fight().isEnabled(),"default disabled");
            must(!first.stats().centerKey.isBound()&&!first.stats().bind.isBound()&&!first.fight().recordBind.isBound(),"default unbound");
            must(StatisticsCenterEntry.binding(first.old())==null&&StatisticsCenterEntry.binding(first.stats())==first.stats().centerKey,"separate HUD module");
            must(!StatisticsCenterEntry.validKey(GLFW.GLFW_KEY_ESCAPE)&&!StatisticsCenterEntry.validKey(GLFW.GLFW_KEY_RIGHT_SHIFT)
                &&!StatisticsCenterEntry.validKey(0)&&StatisticsCenterEntry.validKey(GLFW.GLFW_KEY_F10),"reserved and unknown keys");
            must(config.createBlankProfile("Statistics-QA",ProfileService.Kind.HUD).startsWith("Created"),"create HUD profile");
            first.stats().layout.set("Horizontal");
            first.stats().currentOnly.set(true);
            first.stats().centerKey.set(GLFW.GLFW_KEY_F10);
            first.stats().setOffset(7,-11);
            first.stats().setScale(1.25f);
            first.fight().layout.set("Detailed");
            first.fight().recordBind.set(GLFW.GLFW_KEY_F8);
            var custom=new CenterData.Settings(2,67,true,false);
            first.fight().centerSettings(custom);
            Theme.setAccent(0xffa388fc);
            must(config.saveProfile("Statistics-QA").startsWith("Saved"),"save HUD profile");
            config.save();
            var restarted=fresh();
            var next=new ConfigManager(sandbox);
            next.load();
            must(!restarted.stats().isEnabled()&&!restarted.fight().isEnabled(),"restart still disabled");
            must(restarted.stats().centerKey.get()==GLFW.GLFW_KEY_F10&&restarted.fight().recordBind.get()==GLFW.GLFW_KEY_F8,"distinct shortcuts");
            must(restarted.fight().centerSettings().equals(custom),"shared settings persist");
            must(restarted.stats().layout.is("Horizontal")&&restarted.stats().currentOnly.get()&&restarted.stats().offsetX()==7
                &&restarted.stats().offsetY()==-11&&restarted.stats().scale()==1.25f,"HUD settings persist");
            restarted.fight().centerSettings(CenterData.Settings.defaults());
            must(Theme.ACCENT==0xffa388fc&&restarted.fight().layout.is("Detailed")
                &&restarted.fight().recordBind.get()==GLFW.GLFW_KEY_F8,"reset is limited to statistics center settings");
            restarted.stats().layout.set("Classic");
            next.loadProfile("Statistics-QA");
            must(restarted.stats().layout.is("Horizontal")&&restarted.fight().centerSettings().equals(custom),"HUD profile round trip");
            System.out.println("StatisticsSettingsCheck PASS: legacy config, disabled/unbound defaults, distinct shortcuts, HUD layout and profile, tracker reset isolation");
        } finally {
            CheatClient.MODULES=null;
            if (sandbox.getFileName().toString().startsWith("statistics-settings-check-")) {
                try(var entries=Files.walk(sandbox)) {
                    for (Path path:entries.sorted(Comparator.reverseOrder()).toList()) {
                        if (!path.normalize().startsWith(sandbox)) throw new IllegalStateException("profile outside sandbox");
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }
}
