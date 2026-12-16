package com.he.cheatclient.gui.crosshair;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.render.Crosshair;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.util.Map;

/** Headless checks of production masks and frame policies. No simulated click is a confirmed hit. */
public final class CrosshairCheck {
    private static final CrosshairSettings BASE = CrosshairSettings.defaults();
    private static final int ACCENT = 0xff27cfee;

    private static void require(boolean value, String test) {
        if (!value) throw new AssertionError(test);
    }

    private static CrosshairFrame frame(boolean target, boolean friend, double motion, double hit, double time) {
        return new CrosshairFrame(ACCENT, target, friend, motion, .6, hit, time);
    }

    private static int pixel(BufferedImage image, double x, double y) {
        if (Math.abs(x) * 4 >= image.getWidth() / 2. || Math.abs(y) * 4 >= image.getHeight() / 2.) return 0;
        return image.getRGB((int) (image.getWidth() / 2. + x * 4),
                (int) (image.getHeight() / 2. + y * 4)) >>> 24;
    }

    private static void geometry() {
        CrosshairSettings noDot = BASE.with("dot", false);
        for (int shape = 0; shape < 8; shape++) {
            CrosshairSettings s = noDot.with("shape", shape);
            BufferedImage image = CrosshairMask.of(s, 0).raster(4);
            require((pixel(image, 0, 0) > 160) == (shape == 0 || shape == 2 || shape == 4), "centre " + shape);
            require((pixel(image, 0, -6) > 160) == (shape == 0 || shape == 1), "up " + shape);
            require((pixel(image, 0, 6) > 160) == (shape == 0 || shape == 1 || shape == 5), "down " + shape);
            if (shape == 2) require(pixel(image, 4, 0) > 180, "dot size means diameter");
            if (shape == 3 || shape == 4) require(pixel(image, 9, 0) > 180, "circle size means radius");
            if (shape == 6) require(pixel(image, 4.5, 4.5) > 180, "diamond");
            if (shape == 7) require(pixel(image, 13, 5) > 180 && pixel(image, -8, -13) > 180, "brackets");
            if (shape == 1 || shape == 5 || shape == 7) {
                BufferedImage outline = CrosshairMask.of(s, 1).raster(4);
                int y = shape == 7 ? 13 : 0;
                require(pixel(outline, 3.5, y) > 180, "inner cap " + shape);
                require(pixel(outline, 13.5, y) > 180, "outer cap " + shape);
                require(pixel(outline, 6, y + 1.5) > 180, "side " + shape);
                require(pixel(image, 3.5, y) == 0, "inner gap " + shape);
            }
        }
        require(pixel(CrosshairMask.of(noDot.with("round", true), 0).raster(4), 13.5, 0) > 150, "round");
        BufferedImage hit = CrosshairMask.hit().raster(4);
        require(pixel(hit, 7, 7) > 160 && pixel(hit, -8, 8) > 160 && pixel(hit, 5, 5) == 0, "diagonal flash");
    }

    private static int rasters() {
        int count = 0;
        for (int shape = 0; shape < 8; shape++) {
            for (int bits = 0; bits < 64; bits++) {
                CrosshairSettings s = BASE.withAll(Map.of("shape", shape, "size", (bits & 1) == 0 ? 1 : 40,
                        "gap", (bits & 2) == 0 ? 0 : 20, "width", (bits & 4) == 0 ? .5 : 8,
                        "round", (bits & 8) != 0, "dot", (bits & 16) != 0, "ds", 10,
                        "dynamic", (bits & 32) != 0));
                for (double border : new double[]{0, .5, 4}) {
                    CrosshairMask mask = CrosshairMask.of(s, border);
                    BufferedImage img = mask.raster(2);
                    int n = img.getWidth();
                    int sum = 0;
                    for (int y = 0; y < n; y++) {
                        for (int x = 0; x < n; x++) {
                            int a = img.getRGB(x, y) >>> 24;
                            sum += a;
                            if (a > 0 && (x == 0 || y == 0 || x == n - 1 || y == n - 1))
                                throw new AssertionError("clipped: " + mask);
                        }
                    }
                    require(sum > 0, "invisible mask");
                    count++;
                }
            }
        }
        return count;
    }

    private static int centers() {
        int count = 0;
        for (int n = 239; n <= 2560; n++) {
            for (int scale = 1; scale <= 4; scale++) {
                double c = CrosshairEffects.center(n, scale);
                require(Math.abs((float) c * scale - n * .5) < .001, "projection drift");
                for (int zoom : new int[]{1, 2, 4, 8}) {
                    for (double size : new double[]{1, 9, 10, 65}) {
                        double midpoint = (c - size * zoom / 2 + c + size * zoom / 2) / 2;
                        require(Math.abs(midpoint * scale - n * .5) < .001, "odd centre");
                        count++;
                    }
                }
            }
        }
        return count;
    }

    private static void visualStates() {
        for (int flags = 0; flags < 16; flags++) {
            boolean target = (flags & 1) != 0, friend = (flags & 2) != 0;
            CrosshairSettings s = BASE.withAll(Map.of("target", (flags & 4) != 0, "friend", (flags & 8) != 0));
            int wanted = friend && s.flag("friend") ? 0xff63ffa6
                    : target && s.flag("target") ? 0xffff7979 : 0xffffffff;
            require(CrosshairEffects.color(s, frame(target, friend, 0, -1, 0)) == wanted, "priority " + flags);
        }
        CrosshairFrame idle = frame(false, false, 0, -1, 0);
        require(CrosshairEffects.color(BASE.with("mode", 1), idle) == ACCENT, "theme");
        require(CrosshairEffects.color(BASE.with("mode", 2), idle) == 0xfffb5b5b, "HSL red");
        require(CrosshairEffects.color(BASE.with("mode", 2), frame(false, false, 0, -1, 120 / .044))
                == 0xff5bfb5b, "HSL green");
        CrosshairSettings moving = BASE.with("dynamic", true);
        for (int shape = 0; shape < 9; shape++) {
            boolean gap = shape == 1 || shape == 5 || shape == 7;
            CrosshairSettings s = moving.with("shape", shape);
            require(CrosshairEffects.gap(s, idle) == (gap ? 4 : 0), "idle " + shape);
            require(CrosshairEffects.gap(s, frame(false, false, 1, -1, 0)) == (gap ? 8 : 0), "motion " + shape);
        }
        CrosshairEffects e = new CrosshairEffects();
        Object player = new Object();
        double v = e.movement(player, 0, 1, 1);
        for (int i = 1; i < 80; i++) {
            double next = e.movement(player, i < 40 ? .2 : 0, 1, 1 + i * 16_000_000L);
            require(i < 40 ? next > v && next <= 1 : next < v && next >= 0, "smooth");
            v = next;
        }
        require(v < .001, "return at rest");
        CrosshairSpacing spacing = new CrosshairSpacing();
        spacing.begin(BASE, null, idle, 320, 120, 240);
        require(spacing.vanilla(312, 129, 4) == 6, "vanilla cooldown clears default lower arm");
        require(spacing.vanilla(312, 129, 4) == 6, "progress and background agree");
        require(spacing.pill(290, 142, 60, 17) == 0, "preserve FullCharge");
        spacing.begin(BASE.with("alpha", 0), null, idle, 320, 120, 240);
        require(spacing.vanilla(312, 129, 7) == 0, "transparent body");
        spacing.begin(BASE.with("shape", 2), null, idle, 320, 120, 240);
        require(spacing.vanilla(312, 129, 7) == 0, "small dot");
        spacing.begin(BASE.with("shape", 3).with("size", 40), null, idle, 320, 120, 240);
        require(spacing.vanilla(312, 129, 7) == 0, "inside a hollow circle");
        CrosshairSettings large = BASE.withAll(Map.of("size", 40, "gap", 20));
        spacing.begin(large, null, idle, 320, 120, 240);
        require(spacing.vanilla(312, 129, 4) == 0, "cooldown fits the wide gap");
        require(spacing.pill(290, 142, 60, 17) == 40, "pill below lower arm");
        spacing.begin(large.with("charge", true), null, idle, 320, 120, 240);
        require(spacing.pill(290, 142, 60, 17) == 45, "no ring overlap");
        spacing.begin(BASE.with("charge", true), null, idle, 320, 120, 240);
        require(spacing.vanilla(312, 129, 7) == 11, "ready signal below ring");
        require(spacing.pill(290, 142, 60, 17) == 6, "pill below ready signal");
        spacing.begin(BASE.with("shape", 8).with("charge", true), null, idle, 320, 120, 240);
        require(spacing.vanilla(312, 129, 7) == 11, "missing PNG keeps the ring");
        spacing.begin(large.with("charge", true), null, idle, 320, 50, 100);
        require(spacing.pill(290, 72, 60, 17) <= 11, "keep pill visible");
    }

    private static void feedback() {
        CrosshairEffects e = new CrosshairEffects();
        Object local = new Object(), other = new Object(), victim = new Object();
        long t = 10_000_000_000L;
        e.confirm(local, victim, true, t);
        require(e.hitAge(local, true, t) < 0, "unsolicited server damage");
        e.attempt(local, victim, t);
        require(e.hitAge(local, true, t) < 0, "click only");
        e.confirm(local, victim, false, t);
        e.confirm(local, other, true, t);
        require(e.hitAge(local, true, t) < 0, "foreign source or different victim");
        e.confirm(local, victim, true, t + 1_000_000_001L);
        require(e.hitAge(local, true, t + 1_000_000_001L) < 0, "stale attempt");
        e.attempt(local, victim, t);
        e.confirm(local, victim, true, t + 1_000_000);
        e.confirm(local, victim, true, t + 2_000_000);
        require(e.hitAge(local, true, t + 3_000_000) == 2, "one confirmation");
        require(e.hitAge(local, false, t + 3_000_000) < 0, "disable clears pulse");
        e.attempt(local, victim, t);
        e.confirm(other, victim, true, t);
        require(e.hitAge(other, true, t) < 0, "new player");
        e.attempt(local, victim, t);
        e.reset();
        e.confirm(local, victim, true, t);
        require(e.hitAge(local, true, t) < 0, "Panic/reset");
        for (double speed : new double[]{.5, 1, 2, 3}) {
            CrosshairSettings s = BASE.with("hit", true).with("speed", speed);
            for (double age : new double[]{-1, 0, 190 / speed, 380 / speed, 800}) {
                double fade = CrosshairEffects.fade(s, frame(false, false, 0, age, 0));
                double expected = age < 0 || age >= 380 / speed ? 0 : age == 0 ? 1 : .5;
                require(Math.abs(fade - expected) < 1e-6, "fade");
            }
        }
    }

    public static void main(String[] args) {
        Crosshair module = new Crosshair();
        require(module.name.equals("Crosshair") && module.category == Category.RENDER, "metadata");
        require(!module.isEnabled() && module.bind.get() == GLFW.GLFW_KEY_UNKNOWN, "off and unbound");
        require(!module.draw(null) && !module.replacesCharge(), "disabled");
        module.setEnabled(true);
        require(!module.draw(null) && module.indicatorOffset(null) == 0, "no client");
        module.setEnabled(false);
        geometry();
        visualStates();
        feedback();
        System.out.println("CrosshairCheck PASS: " + rasters() + " edge rasters, " + centers()
                + " center/scale samples, 16 color priorities, motion, charge, hit identity/age/reset, module toggle");
    }
}
