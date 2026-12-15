package com.he.cheatclient.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.CheatClient;
import com.he.cheatclient.config.ProfileService.Kind;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.misc.Panic;
import com.he.cheatclient.module.render.HudWidget;
import com.he.cheatclient.setting.BoolSetting;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Isolated JavaExec. Production key routing, module transitions and JSON, no live game or input. */
public final class PanicCheck {
    private static final int KEY = GLFW.GLFW_KEY_P;

    private static final class Probe extends Module {
        final BoolSetting flag = add(new BoolSetting("Test", false));
        int starts, stops;
        Runnable onStop;

        Probe(String name) { super(name, "", Category.MISC); }
        @Override public void onEnable() { starts++; }
        @Override public void onDisable() {
            stops++;
            if (onStop != null) onStop.run();
        }

        void counts(int on, int off) {
            require(starts == on && stops == off,
                    name + " callbacks " + starts + "/" + stops + ", wanted " + on + "/" + off);
        }
    }

    private static final class Widget extends HudWidget {
        int starts;
        Widget() { super("Widget", ""); }
        @Override public int widgetWidth() { return 1; }
        @Override public void renderWidget(DrawContext context, boolean preview) {}
        @Override public void onEnable() { starts++; }
    }

    private final ModuleManager manager = new ModuleManager();
    private final Probe a = new Probe("A"), b = new Probe("B"), c = new Probe("C");
    private final Widget widget = new Widget();
    private final Panic panic = new Panic();
    private final ConfigManager config;

    private PanicCheck(Path directory) {
        CheatClient.MODULES = manager;
        // A conflict on either side of Panic catches both partial and double toggles.
        manager.all().addAll(List.of(a, c, panic, b, widget));
        a.bind.set(KEY);
        panic.bind.set(KEY);
        b.bind.set(KEY);
        config = new ConfigManager(directory);
        config.load();
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("panic-check-");
        try {
            new PanicCheck(dir).keysAndCallbacks();
            new PanicCheck(dir).freshCycles();
            restart(dir);
            profiles(dir.resolve("profiles-check"));
            legacy(dir);
            System.out.println("PanicCheck: all scenarios passed");
        } finally {
            CheatClient.MODULES = null;
            try (var files = Files.walk(dir)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private void keysAndCallbacks() {
        a.setEnabled(true);
        c.setEnabled(true);
        // Disabling A also disables C. A one-pass snapshot would forget C.
        a.onStop = () -> c.setEnabled(false);
        press();
        state(panic);
        require(manager.byCategory(Category.MISC).contains(panic), "Panic disappeared from ClickGUI");
        manager.onKey(KEY, GLFW.GLFW_REPEAT, 0);
        manager.onKey(KEY, GLFW.GLFW_RELEASE, 0);
        manager.onKey(GLFW.GLFW_KEY_UNKNOWN, GLFW.GLFW_PRESS, 0);
        panic.setEnabled(true);
        b.toggle();
        c.setEnabled(true);
        c.bind.set(GLFW.GLFW_KEY_X);
        manager.onKey(GLFW.GLFW_KEY_X, GLFW.GLFW_PRESS, 0);
        c.flag.toggle();
        state(panic);
        a.counts(1, 1);
        b.counts(0, 0);
        c.counts(1, 1);
        press();
        panic.setEnabled(false);
        state(a, c);
        a.counts(2, 1);
        b.counts(0, 0);
        c.counts(2, 1);
        require(c.flag.get() && c.bind.get() == GLFW.GLFW_KEY_X, "settings rolled back");
        System.out.println("PanicCheck: [A,C] -> [Panic] -> [A,C], callbacks A=2/1 B=0/0 C=2/1");
    }

    private void freshCycles() {
        a.setEnabled(true);
        press();
        panic.toggle(); // same entry point as ModuleCard.mouseClicked
        state(a);
        a.setEnabled(false);
        b.setEnabled(true);
        panic.toggle();
        state(panic);
        press();
        state(b);
        b.setEnabled(false);
        press();
        state(panic);
        press();
        state();
        a.counts(2, 2);
        b.counts(2, 2);
        c.counts(0, 0);
        System.out.println("PanicCheck: key/toggle mixed, fresh [A], [B], []");
    }

    private static void restart(Path dir) throws Exception {
        var before = new PanicCheck(dir);
        before.a.setEnabled(true);
        before.c.setEnabled(true);
        before.widget.setEnabled(true);
        before.press();
        before.widget.setOffset(71, -24);
        before.b.flag.toggle();
        before.panic.bind.set(GLFW.GLFW_KEY_Z);
        before.config.save();
        before.config.save();
        JsonObject saved = modules(dir.resolve("cheatclient.json"));
        require(enabled(saved, "Panic") && !enabled(saved, "A") && !enabled(saved, "C")
                && !enabled(saved, "Widget"), "paused live flags unsafe for old readers");
        var after = new PanicCheck(dir);
        after.state(after.panic);
        after.neverStarted();
        after.manager.onKey(GLFW.GLFW_KEY_Z, GLFW.GLFW_PRESS, 0);
        after.state(after.a, after.c, after.widget);
        require(after.widget.offsetX() == 71 && after.widget.offsetY() == -24 && after.b.flag.get(),
                "settings or widget position lost across restart");
        after.config.save();
        JsonObject live = modules(dir.resolve("cheatclient.json"));
        require(!live.getAsJsonObject("Panic").has("resume"), "stale snapshot after unpause");
        System.out.println("PanicCheck: paused save x2, cold load with zero starts, explicit resume + HUD offsets");
    }

    private static void profiles(Path dir) throws Exception {
        var f = new PanicCheck(dir);
        f.config.createBlankProfile("visual", Kind.HUD);
        f.b.setEnabled(true);
        f.config.saveProfile("other");
        f.b.setEnabled(false);
        f.a.setEnabled(true);
        f.c.setEnabled(true);
        f.widget.setEnabled(true);
        f.press();
        f.config.saveProfile("original");
        f.config.saveProfile("visual");
        Path profiles = dir.resolve("cheatclient/profiles");
        JsonObject saved = modules(profiles.resolve("original.json"));
        require(!saved.has("Panic") && enabled(saved, "A") && !enabled(saved, "B") && enabled(saved, "C"),
                "named profile saved pause rather than intended modules");
        require(enabled(modules(profiles.resolve("visual.json")), "Widget"), "HUD profile lost widget");
        f.config.loadProfile("other");
        Files.writeString(profiles.resolve("broken.json"), "{}");
        f.config.loadProfile("broken");
        require("other".equals(f.config.activeProfile()), "invalid profile replaced active selection");
        f.state(f.panic);
        f.b.counts(1, 1);
        f.config.save();
        var next = new PanicCheck(dir);
        next.state(next.panic);
        next.neverStarted();
        next.panic.toggle();
        next.state(next.b, next.widget);
        next.press();
        next.config.createBlankProfile("empty", Kind.HUD);
        next.state(next.panic);
        next.press();
        next.state(next.b);
        next.press();
        // Pre-split profile: ignore Panic and discard B, missing from the new profile.
        Files.writeString(profiles.resolve("old.json"), """
                {"modules":{"Panic":{"enabled":false},"A":{"enabled":true}}}
                """);
        next.config.loadProfile("old");
        next.config.loadProfile("visual");
        next.state(next.panic);
        next.press();
        next.state(next.a, next.widget);
        System.out.println("PanicCheck: profile save/swap, missing entries, blank HUD, legacy profile");
    }

    private static void legacy(Path dir) throws Exception {
        Path live = dir.resolve("cheatclient.json");
        Files.writeString(live, """
                {"modules":{"C":{"enabled":true},"A":{"enabled":true}}}
                """);
        var old = new PanicCheck(dir);
        old.state(old.a, old.c);
        for (String extra : List.of("", ",\"resume\":false", ",\"resume\":[]", ",\"resume\":[\"A\",42]")) {
            Files.writeString(live, """
                    {"modules":{"A":{"enabled":true},"Panic":{"enabled":true%s},"B":{"enabled":true}}}
                    """.formatted(extra));
            var paused = new PanicCheck(dir);
            paused.state(paused.panic);
            paused.neverStarted();
            paused.panic.toggle();
            paused.state();
            paused.neverStarted();
        }
        Files.writeString(live, """
                {"modules":{"Panic":{"enabled":true,"resume":["C","Widget","Panic","removed","C"]},
                            "C":{"enabled":false},"Widget":{"enabled":false}}}
                """);
        var migrated = new PanicCheck(dir);
        migrated.state(migrated.panic);
        migrated.neverStarted();
        migrated.panic.bind.set(GLFW.GLFW_KEY_RIGHT_SHIFT);
        migrated.manager.onKey(GLFW.GLFW_KEY_RIGHT_SHIFT, GLFW.GLFW_PRESS, 0);
        migrated.state(migrated.panic);
        migrated.panic.toggle();
        migrated.state(migrated.c);
        migrated.c.counts(1, 0);
        System.out.println("PanicCheck: one-time HUD migration, RSHIFT reservation");
        System.out.println("PanicCheck: legacy config, missing/invalid/empty snapshot, live flags ignored on pause");
    }

    private void neverStarted() {
        a.counts(0, 0);
        b.counts(0, 0);
        c.counts(0, 0);
        require(widget.starts == 0, "widget started before resume");
    }

    private void press() { manager.onKey(KEY, GLFW.GLFW_PRESS, 0); }

    private void state(Module... expected) {
        var active = manager.all().stream().filter(Module::isEnabled).toList();
        require(Set.copyOf(active).equals(Set.of(expected)),
                "unexpected active set " + active.stream().map(m -> m.name).toList());
    }

    private static JsonObject modules(Path file) throws Exception {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("modules");
    }

    private static boolean enabled(JsonObject entries, String name) {
        return entries.getAsJsonObject(name).get("enabled").getAsBoolean();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
