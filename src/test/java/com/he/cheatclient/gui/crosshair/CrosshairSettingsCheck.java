package com.he.cheatclient.gui.crosshair;

import java.util.Map;

public final class CrosshairSettingsCheck {
    public static void main(String[] args) {
        var base = CrosshairSettings.defaults();
        check(base.values().size() == 30, "schema");
        check(base.integer("shape") == 1 && base.number("width") == 2 && base.flag("outline"), "reference defaults");
        check(base.color("oc") == 0xff10121e && base.color("tc") == 0xffff7979 && base.color("fc") == 0xff63ffa6,
                "reference RGB");
        double edges = base.withAll(Map.of("x", -64, "y", 64, "width", .5, "shape", 8, "angle", 360)).number("width");
        check(edges == .5, "fractional setting");
        check(base.integer("shape") == 1 && base.with("size", 9.0) == base, "immutable and canonical");
        var copy = base.withAll(Map.of("color", "#7dBA93", "speed", 3, "file", "прицел.png", "alpha", 0));
        check(copy.color("color") == 0xff7dba93 && copy.text("color").equals("#7dba93"), "normalized RGB");
        check(copy.integer("alpha") == 0 && copy.text("file").equals("прицел.png"), "edge and Unicode");
        Map<String, Object> invalid = Map.ofEntries(
                Map.entry("shape", 1.5), Map.entry("mode", 3), Map.entry("alpha", -1),
                Map.entry("oc", "rgb(0,0,0)"), Map.entry("file", "../not-a-filename.png"),
                Map.entry("png", "https://example.invalid/a.png"), Map.entry("x", -65), Map.entry("gap", 21),
                Map.entry("speed", Double.NaN), Map.entry("width", "2"), Map.entry("dot", "true"),
                Map.entry("y", Double.POSITIVE_INFINITY), Map.entry("unknown", 1));
        invalid.forEach((key, value) -> {
            try {
                base.with(key, value);
                throw new AssertionError("accepted " + key);
            } catch (IllegalArgumentException expected) { }
        });
        try {
            base.values().put("shape", 8);
            throw new AssertionError("mutable view");
        } catch (UnsupportedOperationException expected) { }
        System.out.println("CrosshairSettingsCheck PASS: 30 fields, reference defaults, all invalid inputs rejected");
    }

    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }
}

