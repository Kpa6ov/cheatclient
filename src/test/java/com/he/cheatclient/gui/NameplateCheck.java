package com.he.cheatclient.gui;

import com.he.cheatclient.gui.Nameplate.Data;
import com.he.cheatclient.gui.Nameplate.Layout;
import com.he.cheatclient.gui.Nameplate.Part;
import com.he.cheatclient.gui.Nameplate.Run;
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.setting.Setting;

/** Uses the actual bundled font and production layout. No world, input or network required. */
public final class NameplateCheck {
    private NameplateCheck() {}

    public static void main(String[] args) {
        settings();
        labels();
        Theme.Preset original = Theme.preset;
        int accent = Theme.accentOverride;
        float old = UiFont.scale();
        try {
            UiFont.setScale(0.58f);
            Data reference = new Data("Tulipeni", "VIP", 31, 20f, 3.7, false);
            Layout full = Nameplate.layout(null, reference, 82, 1, 320);
            assert full.height() == 17 && Math.abs(full.width() - 165.53) <= 3 : full;
            assert full.background() == 0xD1080A11;
            assert full.runs().size() == 9;
            assert text(full, Part.PING).equals("31 мс");
            assert text(full, Part.DISTANCE).equals("3,7 м");
            assert text(full, Part.HEART_ICON).equals("♥");
            assert text(full, Part.HEALTH).equals("20");
            assert text(full, Part.PREFIX).equals("VIP");
            assert text(full, Part.NAME).equals("Tulipeni");
            assert Nameplate.layout(null, reference, 0, 1, 320).background() >>> 24 == 0;
            assert Nameplate.layout(null, reference, 120, 1, 320).background() >>> 24 == 255;
            for (var preset : Theme.Preset.values()) {
                Theme.setPreset(preset);
                assert Part.NAME.color(false) == Theme.TEXT;
                assert Part.NAME.color(true) == Theme.ACCENT;
                assert Part.PREFIX.color(false) == Theme.ACCENT;
                assert Part.HEART_ICON.color(false) == 0xFFFF747F;
                assert Part.SIGNAL.color(false) == Part.PING.color(false);
            }
            Theme.setAccent(0xFF123456);
            assert Part.PREFIX.color(false) == 0xFF123456 && Part.NAME.color(true) == 0xFF123456;
            int checked = matrix();
            assert UiFont.scale() == 0.58f : "leaked font scale";
            System.out.printf("NameplateCheck: %d layouts passed; reference %dx%d; fields, themes, legacy settings OK.%n",
                    checked, full.width(), full.height());
        } finally {
            Theme.setPreset(original);
            if (accent != 0) Theme.setAccent(accent);
            UiFont.setScale(old);
        }
    }

    private static void settings() {
        Nametags source = new Nametags();
        assert source.range.get() == 64 && source.health.get() && source.distance.get();
        assert source.ping.get() && source.prefix.get() && source.plateOpacity.get() == 82;
        assert !source.isEnabled() && !source.labelsPlayer(null) && source.nameplate(null) == null;
        source.plateOpacity.set(-5d);
        assert source.plateOpacity.get() == 0;
        source.plateOpacity.set(150d);
        assert source.plateOpacity.get() == 100;
        source.plateOpacity.set(47d);
        source.range.set(80d);
        source.health.set(false);
        source.distance.set(false);
        source.ping.set(false);
        source.prefix.set(false);
        Nametags copy = new Nametags();
        for (Setting<?> s : source.settings.all()) copy.settings.get(s.name).fromJson(s.toJson());
        assert copy.range.get() == 80 && !copy.health.get() && !copy.distance.get();
        assert !copy.ping.get() && !copy.prefix.get() && copy.plateOpacity.get() == 47;
        assert !copy.isEnabled();
        Nametags legacy = new Nametags();
        for (String key : new String[]{"Range", "Health", "Distance"}) {
            legacy.settings.get(key).fromJson(source.settings.get(key).toJson());
        }
        assert legacy.range.get() == 80 && !legacy.health.get() && !legacy.distance.get();
        assert legacy.ping.get() && legacy.prefix.get() && legacy.plateOpacity.get() == 82;
    }

    private static void labels() {
        assert Nameplate.tabPrefix("Ник", "§6[Гость] §rНИК ★").equals("[Гость]");
        assert Nameplate.tabPrefix("Nick", "Nick | Admin").isEmpty();
        assert Nameplate.tabPrefix("Nick", "Account Alias").isEmpty();
        assert Nameplate.tabPrefix("Nick", "[A] Nickname").isEmpty();
        assert Nameplate.tabPrefix("Bob", "Bobcat Bob").equals("Bobcat");
        Data noFields = new Data("Игрок", "Игрок", -1, Float.NaN, Double.POSITIVE_INFINITY, false);
        assert noFields.prefix().isEmpty() && noFields.ping() == null;
        assert Nameplate.layout(null, noFields, 82, 1, 400).runs().size() == 1;
        Data extra = new Data("Игрок", "§a[Мастер]\nИгрок", 0, 19.5f + 4f, 0d, true);
        Layout measured = Nameplate.layout(null, extra, 82, 1, 400);
        assert text(measured, Part.PREFIX).equals("[Мастер]");
        assert text(measured, Part.PING).equals("0 мс");
        assert text(measured, Part.HEALTH).equals("23,5");
        assert text(measured, Part.DISTANCE).equals("0,0 м");
        assert measured.friend();
        assert Nameplate.layout(null, null, 82, 1, 400).height() == 0;
        assert Nameplate.layout(null, noFields, 82, 1, 0).width() == 0;
        assert Nameplate.layout(null, new Data("", "", 10, 4f, 3d, false), 82, 1, 400).width() == 0;
    }

    private static String text(Layout row, Part part) {
        return row.runs().stream().filter(run -> run.part() == part).findFirst().orElseThrow().text();
    }

    private static int matrix() {
        int count = 0;
        for (int pct = 25; pct <= 150; pct += 5) {
            float scale = pct / 100f;
            for (int mask = 0; mask < 32; mask++) {
                Data data = new Data((mask & 16) == 0 ? "Тест_игрок" : "ШирокоеИмя".repeat(4),
                        (mask & 1) != 0 ? "Модератор⚒\uD83C\uDF1F".repeat(6) : null,
                        (mask & 2) != 0 ? 123 : null, (mask & 4) != 0 ? 25.7f : null,
                        (mask & 8) != 0 ? 101.25 : null, false);
                for (int width : new int[]{1, 11, 23, 33, 52, 69, 97, 112, 145, 165, 211, 320, 632, 960, 980}) {
                    Layout layout = Nameplate.layout(null, data, 82, scale, width);
                    assert layout.width() <= width && layout.width() >= 0 : layout;
                    if (layout.width() == 0) {
                        assert width < 52 && layout.height() == 0 && layout.runs().isEmpty();
                        count++;
                        continue;
                    }
                    assert layout.height() == Math.round(17 * scale);
                    int cursor = Math.round(5 * scale);
                    int dividers = 0;
                    boolean hasName = false, latency = false, stats = false, lastDivider = false;
                    for (Run run : layout.runs()) {
                        assert run.width() > 0 && run.x() >= cursor : layout;
                        assert run.x() + run.width() <= width - Math.round(5 * scale);
                        assert run.text().codePoints().noneMatch(c -> c >= 0xD800 && c <= 0xDFFF);
                        if (run.part() == Part.DIVIDER) {
                            assert !lastDivider && (latency || hasName);
                            dividers++;
                        }
                        if (run.part() == Part.PREFIX) assert run.text().endsWith("…");
                        if (run.part() == Part.NAME) hasName = true;
                        if (run.part() == Part.PING) latency = true;
                        if (run.part() == Part.HEALTH || run.part() == Part.DISTANCE) stats = true;
                        lastDivider = run.part() == Part.DIVIDER;
                        cursor = run.x() + run.width();
                    }
                    assert cursor + Math.round(5 * scale) == layout.width();
                    assert hasName && !lastDivider && dividers == (latency ? 1 : 0) + (stats ? 1 : 0);
                    count++;
                }
            }
        }
        return count;
    }
}
