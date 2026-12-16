package com.he.cheatclient.gui;

import com.he.cheatclient.gui.crosshair.CrosshairSettings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.he.cheatclient.gui.CrosshairEditorLayout.*;

/** Pure bounds/field matrix. Rendering and actual screen input are separate Fabric checks. */
public final class CrosshairEditorLayoutCheck {
    private static int layouts, states, hitBoxes, sliders;
    private static final Set<List<Row>> variants = new HashSet<>();

    public static void main(String[] args) {
        verifyFields();
        int phases = verifyPixelPhase();
        for (int[] size : new int[][]{{980,600}, {1264,681}, {1920,1080}, {1380,820}, {1279,719}, {981,601}}) {
            for (int scale = 1; scale <= 4; scale++) {
                int w = Math.ceilDiv(size[0], scale), h = Math.ceilDiv(size[1], scale);
                for (float ui : new float[]{.8f, 1, 1.3f}) {
                    verify(w, h, ui);
                }
            }
        }
        verify(320, 240, 1);
        CrosshairEditorLayout l = new CrosshairEditorLayout(1380, 820, 1, rows(CrosshairSettings.defaults(), 0));
        require(l.panel.y() == 24 && l.stage.x() == 338 && l.stage.y() == 152, "reference origin");
        for (int i = 0; i < 3; i++) {
            var fields = rows(i == 0 ? CrosshairSettings.defaults().with("shape", 8) : CrosshairSettings.defaults(), i);
            var desktop = new CrosshairEditorLayout(1380, 820, 1, fields);
            require(desktop.stage.h() == 344 && desktop.stage.y() == 210 && desktop.shapes.h() == 520, "short grid");
            require(desktop.dialog.equals(l.dialog), "modal moves with stage");
        }
        require(l.panel.x() == 85 && l.stage.w() == 612 && l.stage.h() == 461, "reference stage");
        require(l.shapes.w() == 224 && l.settings.w() == 316 && l.center.w() == 642, "reference columns");
        System.out.printf("CrosshairEditorLayoutCheck PASS: %d layouts, %d setting states, %d unique field layouts, "
                + "%d hit boxes, %d slider probes, %d preview pixel phases%n",
                layouts, states, variants.size(), hitBoxes, sliders, phases);
    }

    private static int verifyPixelPhase() {
        int checks = 0;
        // Physical 980x600 at scale 1 formerly rendered on a different pixel phase.
        require(previewCenter(453.5, 1, 980, 1) == 454, "reported preview x");
        require(previewCenter(283.5, 1, 600, 1) == 284, "reported preview y");
        require(previewCenter(453.5, 1, 981, 1) == 453.5, "odd reference phase");
        require(previewCenter(162.25, 1, 0, 3) == 162.25, "missing framebuffer");
        require(previewCenter(162.25, 1, 1279, 0) == 162.25, "missing GUI scale");
        for (int pixels : new int[]{600, 601, 681, 682, 979, 980, 1080, 1081, 1264, 1265, 1920, 1921}) {
            for (int scale = 1; scale <= 8; scale++) {
                for (int half = 1; half < pixels / scale; half++) {
                    double center = half * .5;
                    double pixel = previewCenter(center, 1, pixels, scale) * scale;
                    double phase = pixel - pixels / 2.0;
                    require(Math.abs(phase - Math.rint(phase)) < 1e-10, "different device pixel phase");
                    require(Math.abs(pixel - center * scale) <= .5 + 1e-10, "not nearest pixel phase");
                    for (int zoom : new int[]{2, 4, 8})
                        require(previewCenter(center, zoom, pixels, scale) == center, "affected other zoom");
                    checks++;
                }
            }
        }
        return checks;
    }

    private static void verifyFields() {
        for (int shape = 0; shape < 9; shape++) {
            for (int mode = 0; mode < 3; mode++) {
                for (int bits = 0; bits < 32; bits++) {
                    var s = CrosshairSettings.defaults().withAll(Map.of(
                            "shape", shape, "mode", mode, "dot", (bits & 1) != 0, "outline", (bits & 2) != 0,
                            "target", (bits & 4) != 0, "friend", (bits & 8) != 0, "tint", (bits & 16) != 0));
                    boolean png = shape == 8, split = shape == 1 || shape == 5 || shape == 7;
                    boolean colored = !png || s.flag("tint");
                    for (int tab = 0; tab < 3; tab++) {
                        List<Row> rows = rows(s, tab);
                        variants.add(rows);
                        states++;
                        List<String> keys = rows.stream().map(Row::key).toList();
                        require(new HashSet<>(keys).size() == keys.size(), "duplicate key");
                        if (tab == 0) {
                            require(keys.contains("size") != png && keys.contains("gap") == split, "size or gap");
                            require(keys.contains("width") == (!png && shape != 2), "line thickness");
                            require(keys.contains("angle") == (shape < 2 || shape > 4), "rotation");
                            require(keys.contains("alpha"), "opacity");
                            require(keys.contains("ds") == (!png && shape != 2 && (shape == 4 || s.flag("dot"))), "center");
                            require(keys.contains("dot") == (!png && shape != 2 && shape != 4), "dot");
                            require(keys.contains("round") == (!png && (shape < 2 || shape > 4)), "round ends");
                            if (png) require(keys.equals(List.of("file", "scale", "keep", "x", "y", "angle", "alpha")), "PNG fields");
                        } else if (tab == 1) {
                            require(keys.contains("mode") == colored && keys.contains("tint") == png, "tint or modes");
                            require(keys.contains("color") == (colored && mode == 0), "custom color");
                            require(keys.contains("oc") == (!png && s.flag("outline")), "outline");
                            require(keys.contains("ow") == keys.contains("oc") && keys.contains("shadow"), "outline and shadow");
                        } else {
                            require(keys.contains("dynamic") == split, "motion");
                            require(keys.contains("tc") == (colored && s.flag("target")), "target");
                            require(keys.contains("fc") == (colored && s.flag("friend")), "friend");
                            require(keys.containsAll(List.of("hit", "charge", "speed", "sim", "test")), "effect tests");
                        }
                    }
                }
            }
        }
    }

    private static void verify(int w, int h, float scale) {
        layouts++;
        for (List<Row> rows : variants) verify(new CrosshairEditorLayout(w, h, scale, rows), w, h, rows);
    }

    private static void verify(CrosshairEditorLayout l, int w, int h, List<Row> rows) {
        Box window = new Box(0, 0, w, h);
        contained(window, l.panel, l.big);
        contained(l.panel, l.shapes, l.center, l.settings, l.reset, l.save, l.accent, l.presets(true),
                l.presets(false), l.dialog, l.chooser, l.menu(132));
        disjoint(l.shapes, l.center, l.settings, l.reset, l.save, l.accent, l.presets(true));
        disjoint(l.accent, l.action(0, true), l.action(1, true), l.action(2, true));
        disjoint(l.accent, l.action(0, false), l.action(1, false));
        contained(l.dialog, l.field, l.cancel, l.submit);
        disjoint(l.field, l.cancel, l.submit);
        contained(l.chooser, l.hex, l.apply, l.dismiss, l.channel(0), l.channel(1), l.channel(2));
        disjoint(l.hex, l.apply, l.dismiss, l.channel(0), l.channel(1), l.channel(2));
        for (int i = 0; i < MENU_ROWS; i++) {
            contained(l.menu(132), l.menuRow(i));
            if (i > 0) disjoint(l.menuRow(i-1), l.menuRow(i));
        }
        List<Box> buttons = new ArrayList<>();
        buttons.add(l.upload);
        for (int i = 0; i < 8; i++) buttons.add(l.shape(i));
        contained(l.shapes, buttons.toArray(Box[]::new));
        disjoint(buttons.toArray(Box[]::new));
        buttons.clear();
        buttons.add(l.stage);
        buttons.add(l.backgroundName());
        for (int i = 0; i < 6; i++) buttons.add(l.world(i));
        contained(l.center, buttons.toArray(Box[]::new));
        disjoint(buttons.toArray(Box[]::new));
        for (Box view : List.of(l.stage, l.big)) {
            contained(view, l.expand(view), l.zoomBar(view));
            disjoint(l.expand(view), l.zoomBar(view));
            Box[] zooms = {l.zoom(view,0), l.zoom(view,1), l.zoom(view,2), l.zoom(view,3)};
            contained(l.zoomBar(view), zooms);
            disjoint(zooms);
        }
        segments(l, l.tabs);
        {
            Box prior = l.tabs;
            for (Row row : rows) {
                Box b = row.box(l);
                if (row.kind() == Kind.RULE) continue;
                contained(l.settings, b);
                require(b.y() >= prior.bottom(), "row order");
                prior = b;
                if (row.kind() == Kind.SIMULATION || row.kind() == Kind.MODES) segments(l, b);
                if (row.kind() == Kind.RANGE) {
                    Box track = row.track(l);
                    contained(b, track);
                    require(row.valueAt(l, -1000) == row.min() && row.valueAt(l, 3000) == row.max(), "drag endpoints");
                    double keyboard = row.min();
                    int steps = (int) Math.round((row.max() - row.min()) / row.step());
                    for (int j = 0; j < steps; j++) keyboard = row.stepFrom(keyboard, 1);
                    require(keyboard == row.max() && row.stepFrom(keyboard, 1) == row.max(), "keyboard maximum");
                    for (int j = 0; j < steps; j++) keyboard = row.stepFrom(keyboard, -1);
                    require(keyboard == row.min() && row.stepFrom(keyboard, -1) == row.min(), "keyboard minimum");
                    double previous = Double.NEGATIVE_INFINITY;
                    for (int x = track.x(); x < track.right(); x++) {
                        double v = row.valueAt(l, x);
                        double ticks = (v - row.min()) / row.step();
                        require(v >= row.min() && v <= row.max() && v >= previous, "drag monotonicity");
                        require(Math.abs(ticks - Math.rint(ticks)) < 1e-8, "tick alignment");
                        previous = v;
                        sliders++;
                    }
                }
            }
        }
    }

    private static void segments(CrosshairEditorLayout l, Box group) {
        Box[] boxes = {l.segment(group,0), l.segment(group,1), l.segment(group,2)};
        contained(group, boxes);
        disjoint(boxes);
    }

    private static void disjoint(Box... boxes) {
        for (int i = 0; i < boxes.length; i++) {
            for (int j = 0; j < i; j++) {
                Box a = boxes[i], b = boxes[j];
                if (a.x() < b.right() && a.right() > b.x() && a.y() < b.bottom() && a.bottom() > b.y())
                    throw new AssertionError("Overlap " + a + " " + b);
            }
        }
    }

    private static void contained(Box parent, Box... boxes) {
        for (Box b : boxes) {
            if (!(parent.contains(b.x(), b.y()) && parent.contains(b.right() - .01, b.bottom() - .01)))
                throw new AssertionError("Outside " + parent + " " + b);
            require(b.contains(b.cx(), b.cy()) && b.contains(b.x(), b.y()), "empty hit target");
            require(!b.contains(b.right(), b.cy()) && !b.contains(b.cx(), b.bottom()), "shared hit edge");
            hitBoxes++;
        }
    }

    private static void require(boolean ok, String context) {
        if (!ok) throw new AssertionError(context);
    }
}
