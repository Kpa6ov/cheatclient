package com.he.cheatclient.gui;

import com.he.cheatclient.gui.ItemPanel.Kind;
import com.he.cheatclient.gui.OverheadEditorLayout.Box;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;

import java.util.ArrayList;
import java.util.List;

/** No client, player, render system, disk config or input events needed. */
public final class OverheadEditorCheck {
    private OverheadEditorCheck() {}

    public static void main(String[] args) {
        int count = 0;
        for (int[] screen : new int[][] {{980,600}, {1264,681}, {1920,1080}, {440,840}, {640,640}}) {
            for (int scale = 1; scale <= 4; scale++) {
                for (float zoom : new float[]{.8f, 1, 1.3f}) {
                    int w = Math.ceilDiv(screen[0], scale), h = Math.ceilDiv(screen[1], scale);
                    for (float open : new float[]{0, .65f, 1}) {
                        var layout = new OverheadEditorLayout(w, h, zoom, open);
                        assert layout.stacked == (screen[0] <= 640);
                        bounds(layout, w, h);
                        rows(layout);
                        sliders(layout);
                        count++;
                    }
                }
            }
        }
        filters();
        preview();
        System.out.println("OverheadEditorCheck OK: " + count + " layouts; controls, scrolling, 70..150/0..100, "
                + "5 categories, empty selection, legacy profile, hidden and duplicate IDs");
    }

    private static void bounds(OverheadEditorLayout l, int w, int h) {
        Box p = l.panel;
        assert p.x() >= 0 && p.y() >= 0 && p.right() <= w && p.bottom() <= h;
        assert l.stacked ? l.defaults.y() > l.opacity.bottom() : l.defaults.x() >= l.scene.right();
        var boxes = new ArrayList<>(List.of(l.done, l.scene, l.high, l.names, l.style, l.armor,
                l.offhand, l.enchants, l.ping, l.prefix, l.scale, l.opacity, l.defaults, l.list, l.clear));
        for (int i = 0; i < 4; i++) boxes.add(l.weapon(i));
        for (int i = 0; i < 5; i++) boxes.add(l.tab(i));
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                assert l.selects(i, l.tab(j).cx(), l.tab(j).cy()) == (i == j);
                if (j > 0) assert l.selects(i, l.weapon(j - 1).cx(), l.weapon(j - 1).cy()) == (i == j);
            }
        }
        for (Box b : boxes) {
            assert p.contains(b.x(), b.y()) && p.contains(b.right() - 1, b.bottom() - 1);
            assert b.contains(b.cx(), b.cy()) && !b.contains(b.right(), b.cy());
            for (Box other : boxes) if (b != other) {
                assert b.right() <= other.x() || b.x() >= other.right()
                        || b.bottom() <= other.y() || b.y() >= other.bottom() : b + " vs " + other;
            }
        }
    }

    private static void rows(OverheadEditorLayout l) {
        int size = 118, end = l.limit(size);
        assert l.limit(0) == 0 && l.limit(l.rows - 1) == 0;
        assert l.limit(l.rows) == 0 && l.row(l.rows - 1, 0).bottom() == l.list.bottom();
        assert l.row(size - 1, end).bottom() == l.list.bottom();
        assert l.hit(0, 0, l.list.cx(), l.list.y()) == -1;
        assert l.hit(1, 0, l.list.cx(), l.row(1, 0).cy()) == -1;
        assert l.hit(size, 0, l.list.cx(), l.list.y()) == 0;
        assert l.hit(size, end, l.list.cx(), l.list.bottom() - 1) == size - 1;
        for (int y : new int[]{0, 3, end / 2, end - 1, end}) {
            assert l.hit(size, y, l.list.cx(), l.list.bottom()) == -1;
            assert l.hit(size, y, l.list.cx(), l.list.y() - 1) == -1;
            assert l.hit(size, y, l.list.right() - 1, l.list.y()) == -1;
            for (int py = l.list.y(); py < l.list.bottom(); py++) {
                int i = l.hit(size, y, l.list.cx(), py);
                assert i >= 0 && i < size;
                assert l.row(i, y).contains(l.list.cx(), py);
                if (i > 0) assert l.row(i - 1, y).bottom() == l.row(i, y).y();
            }
        }
    }

    private static void sliders(OverheadEditorLayout l) {
        var scale = new NumberSetting("HUD", 100, 70, 150, 5);
        var alpha = new NumberSetting("Plate", 82, 0, 100, 1);
        for (int i = 0; i <= 100; i++) {
            OverheadEditorLayout.drag(scale, l.scale, l.scale.x() + i / 100d * (l.scale.w() - 1));
            OverheadEditorLayout.drag(alpha, l.opacity, l.opacity.x() + i / 100d * (l.opacity.w() - 1));
            assert scale.get() == 70d + 5d * Math.round(i * .16);
            assert alpha.get() == i;
        }
        OverheadEditorLayout.drag(scale, l.scale, -1000);
        OverheadEditorLayout.drag(alpha, l.opacity, 10000);
        assert scale.get() == 70 && alpha.get() == 100;
    }

    private static void filters() {
        String missing = "test_pack:previously_available";
        for (Kind kind : Kind.values()) {
            List<String> available = ItemPanel.available(kind);
            List<String> defaults = ItemPanel.defaults(kind);
            assert OverheadEditorLayout.selected(available, defaults).equals(defaults) : kind;
            String incompatible = kind == Kind.ARMOR ? "minecraft:power" : "minecraft:protection";
            String id = defaults.getFirst();
            var old = List.of(incompatible, id, missing, id);
            var filter = new StringListSetting(kind.name(), defaults);
            filter.fromJson(new StringListSetting("Legacy", old).toJson());
            assert OverheadEditorLayout.selected(available, filter.get()).equals(List.of(id)) : kind;
            assert OverheadEditorLayout.selected(List.of(), filter.get()).isEmpty();
            assert filter.get().equals(old);

            OverheadEditorLayout.toggle(filter, id);
            assert OverheadEditorLayout.selected(available, filter.get()).isEmpty();
            assert filter.get().equals(List.of(incompatible, missing));
            String optional = available.stream().filter(s -> !defaults.contains(s)).findFirst().orElseThrow();
            OverheadEditorLayout.toggle(filter, optional);
            var reopened = new StringListSetting(kind.name(), defaults);
            reopened.fromJson(filter.toJson());
            assert reopened.get().equals(List.of(incompatible, missing, optional));
            assert OverheadEditorLayout.selected(available, reopened.get()).equals(List.of(optional));
            // The same profile in a world that supports the previously unavailable enchantment.
            assert OverheadEditorLayout.selected(List.of(optional, missing), reopened.get())
                    .equals(List.of(optional, missing));

            reopened.set(List.of());
            filter.fromJson(reopened.toJson());
            assert filter.get().isEmpty() && OverheadEditorLayout.selected(available, filter.get()).isEmpty();
            filter.set(defaults);
            assert filter.get().equals(defaults) && reopened.get().isEmpty();
        }
    }

    private static void preview() {
        var preview = new OverheadPreview();
        for (Kind kind : Kind.values()) {
            if (kind == Kind.ARMOR) continue;
            preview.select(kind);
            assert preview.weapon() == kind;
            preview.select(Kind.ARMOR);
            assert preview.weapon() == kind;
        }
    }
}
