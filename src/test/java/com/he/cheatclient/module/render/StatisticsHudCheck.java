package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.config.ConfigManager;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.gui.statistics.CenterData.Counts;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.statistics.Statistics;
import com.he.cheatclient.statistics.Statistics.Summary;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;

import static com.he.cheatclient.module.render.StatisticsHudLayout.*;

/** Runs headless with the real profile serializer and Inter metrics, without starting collection. */
public final class StatisticsHudCheck {
    private static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    private static final int ALL = (1 << FIELDS.length) - 1;
    private static final Summary REFERENCE = new Summary(
            new Counts(1247,384,186,58,900,37,1000,264,100,21,5,96,0,0,
                    1600,213,1042,318,200,0,0,0,0,37), 12, 326 * 3_600_000L + 14 * 60_000L, true);
    private static final Summary EMPTY = new Summary(
            new Counts(0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0), 0, 0, true);
    private static final long BIG = Long.MAX_VALUE;
    private static final Summary WIDE = new Summary(
            new Counts(BIG,1,BIG,BIG,BIG,BIG,BIG,5e18,BIG,0,0,BIG,BIG,BIG,BIG,BIG,
                    BIG,BIG,BIG,0,0,0,0,BIG), BIG, BIG, true);

    public static void main(String[] args) throws Exception {
        require(!Statistics.summary(false).available(), "headless collector unexpectedly active");
        values(REFERENCE, "1 247","384","3,25","186","12","76,23%","37","326 ч 14 мин","96",
                "85,2%","≈ 2,64 м","1 042","318");
        values(EMPTY,"0","0","—","0","0","—","0","0 ч 0 мин","0","—","—","0","0");
        var missing = new Summary(new Counts(-1,-1,-1,-1,-1,-1,-1,Double.NaN,-1,Double.NaN,-1,-1,-1,-1,
                -1,-1,-1,-1,-1,Double.NaN,-1,-1,-1,-1),-1,-1,true);
        for (Field f : FIELDS) {
            require(f.value(missing).equals("—"), "unknown " + f);
            require(f.value(new Summary(REFERENCE.counts(), 15, 0, false)).equals("—"), "unavailable " + f);
        }
        require(Field.WIN_RATE.value(WIDE).equals("50,00%") && Field.ACCURACY.value(WIDE).equals("50,0%"),
                "denominator overflow");
        require(Field.KD.value(WIDE).equals("9223372036854775807,00"), "large K/D rounded through double");
        require(Field.KILLS.value(WIDE).equals("9 223 372 036 854 775 807"), "lost digits");
        var classic = measure(REFERENCE,CLASSIC,31,980,600,1);
        require(classic.width() == 188 && classic.height() == 184, "classic CSS dimensions " + classic);
        require(measure(REFERENCE,MINIMAL,31,980,600,1).height() == 114, "minimal");
        require(measure(REFERENCE,HORIZONTAL,31,980,600,1).height() == 43, "horizontal");
        require(measure(REFERENCE,HORIZONTAL,ALL,980,600,1).height() == 78, "wrapped");
        require(measure(REFERENCE,CLASSIC,0,980,600,1).cells().size() == 1, "invalid saved mask");
        int cases = 0;
        for (int mode = 0; mode < 3; mode++) {
            for (int mask = 1; mask <= ALL; mask++) {
                check(REFERENCE, mode, mask, 980, 600, 1);
                cases++;
            }
            for (int mask : new int[]{1, 31, 128, 4096, ALL}) {
                for (int[] screen : new int[][]{{320,240},{632,341},{980,600},{960,540},{640,360},{480,270}}) {
                    for (float scale : new float[]{.5f,.6f,.75f,1,1.25f,1.6f,2}) {
                        for (var input : new Summary[]{EMPTY, REFERENCE, WIDE, missing}) {
                            check(input, mode, mask, screen[0], screen[1], scale);
                            cases++;
                        }
                    }
                }
            }
        }
        profile();
        require(!Statistics.summary(false).available(), "settings started collector");
        System.out.println("StatisticsHudCheck PASS: geometry=" + cases
                + " (8191 masks x 3 + viewport/scale extremes), 13 fields, unknown/empty/large values, profiles.");
    }

    private static void values(Summary sample, String... expected) {
        String[] actual = Arrays.stream(FIELDS).map(f -> f.value(sample)).toArray(String[]::new);
        require(Arrays.equals(expected, actual), Arrays.toString(actual));
    }

    private static void check(Summary sample, int mode, int mask, int width, int height, float scale) {
        Plan p = measure(sample,mode,mask,width,height,scale);
        require(p.cells().size() == Integer.bitCount(mask), "hidden row");
        require(p.fit() > 0 && p.fit() <= 1 && Math.round(p.widgetWidth()*scale) <= width
                && Math.round(p.widgetHeight()*scale) <= height, "screen overflow");
        UiFont label = labelFont(mode);
        int bits = 0, lastX = 0, lastY = -100;
        for (Cell c : p.cells()) {
            bits |= 1 << c.field().ordinal();
            int rightLabel = c.labelX() + label.width(null,c.field().label);
            int rightValue = c.valueX() + VALUE.width(null,c.value());
            require(Math.max(rightLabel,rightValue) < p.width(), "truncated text");
            require(c.labelY() >= label.capHeight() && c.valueY()+VALUE.descent() <= p.height(), "vertical overflow");
            if (mode != MINIMAL) {
                require(c.iconX() >= 0 && c.iconX()+ICON < c.labelX()
                        && c.iconY() >= 0 && c.iconY()+ICON < p.height(), "icon collision");
            }
            if (mode == HORIZONTAL) {
                require(c.labelY() == lastY ? c.iconX() > lastX : c.labelY() >= lastY + 35, "wrap");
                require(c.valueY() - VALUE.capHeight() > c.labelY() + label.descent(), "stacked text");
            } else {
                require(rightLabel + 21 <= c.valueX() && c.valueY() == c.labelY()
                        && c.labelY() >= lastY + 20, "row collision or bad baseline");
            }
            lastX = Math.max(rightLabel,rightValue);
            lastY = c.labelY();
        }
        require(bits == mask, "changed mask");
    }

    private static void profile() throws Exception {
        Path dir = Files.createTempDirectory("statistics-hud-");
        var previous = CheatClient.MODULES;
        try {
            var ctor = ConfigManager.class.getDeclaredConstructor(Path.class);
            ctor.setAccessible(true);
            var hud = new StatisticsHud();
            require(hud.mask() == 31 && !hud.isEnabled() && !hud.currentOnly.get()
                    && hud.bind.get() == GLFW.GLFW_KEY_UNKNOWN && hud.centerKey.get() == GLFW.GLFW_KEY_UNKNOWN,
                    "initial state");
            require(ModuleManager.isHudElement(hud) && ModuleManager.isHudElement(new HudStats()), "HUD grouping");
            CheatClient.MODULES = new ModuleManager();
            CheatClient.MODULES.all().add(hud);
            var config = ctor.newInstance(dir);
            config.load();
            for (int i = 0; i < 5; i++) hud.rows[i].toggle();
            require(hud.mask() == 16, "last visible field");
            for (var row : hud.rows) row.fromJson(new com.google.gson.JsonPrimitive(false));
            require(hud.mask() == 1 && hud.rows[0].get() && hud.rows[0].toJson().getAsBoolean(),
                    "empty profile: HUD shows Kills but editor and saved settings are empty");
            hud.rows[8].fromJson(new com.google.gson.JsonPrimitive(true));
            require(hud.mask() == (1 << 8), "late selected row in sparse profile");
            for (var option : hud.rows) {
                require(StatisticsHud.hint(option.name) != null, "missing hint");
                option.set(true);
            }
            hud.layout.set("Horizontal");
            hud.currentOnly.set(true);
            hud.setScale(1.37f);
            hud.appearance.opacity.set(63d);
            hud.setOffset(-29,-14);
            ((ModeSetting)hud.settings.get("HUD Anchor")).set("Bottom Right");
            hud.centerKey.set(GLFW.GLFW_KEY_U);
            hud.setEnabled(true);
            Path file = dir.resolve("cheatclient/profiles/hud09.json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{\"kind\":\"hud\",\"modules\":{}}");
            require(config.saveProfile("hud09").startsWith("Saved profile"), "save HUD profile");
            hud.layout.cycle();
            hud.setEnabled(false);
            hud.rows[8].toggle();
            hud.currentOnly.toggle();
            hud.setScale(.55f);
            hud.setOffset(1,2);
            hud.appearance.opacity.set(99d);
            hud.centerKey.set(GLFW.GLFW_KEY_UNKNOWN);
            require(config.loadProfile("hud09").startsWith("Loaded profile"), "restore HUD profile");
            restored(hud);
            config.save();
            CheatClient.MODULES = new ModuleManager();
            var fresh = new StatisticsHud();
            CheatClient.MODULES.all().add(fresh);
            ctor.newInstance(dir).load();
            restored(fresh);
        } finally {
            CheatClient.MODULES = previous;
            try (var files = Files.walk(dir)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }

    private static void restored(StatisticsHud hud) {
        require(hud.isEnabled() && hud.mask() == ALL && hud.layout.is("Horizontal") && hud.currentOnly.get()
                && Math.abs(hud.scale()-1.37f) < .001f && hud.appearance.opacity.get() == 63d
                && hud.offsetX() == -29 && hud.offsetY() == -14
                && hud.settings.get("HUD Anchor").get().equals("Bottom Right")
                && hud.centerKey.get() == GLFW.GLFW_KEY_U, "settings not restored");
    }
}
