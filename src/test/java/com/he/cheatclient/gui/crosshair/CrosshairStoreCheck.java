package com.he.cheatclient.gui.crosshair;

import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/** Production file/codec/queue code, temporary profile and a counting surface (no GL or live game). */
public final class CrosshairStoreCheck {
    private static final CrosshairSettings DEFAULTS = CrosshairSettings.defaults();
    private static final List<String> BUILT_INS = List.of("Default", "Minimal", "Orbit", "Precision");

    public static void main(String[] args) throws Exception {
        if (!CrosshairStoreCheck.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
        Path dir = Files.createTempDirectory("crosshair-local-");
        try {
            Path file = dir.resolve("тест и пробелы").resolve("crosshair-v1.json");
            var surface = new CountingSurface();
            try (var store = new CrosshairStore(file, surface)) {
                store.start().join();
                assert !Files.exists(file) && store.current().equals(DEFAULTS);
                presets(store);
                negative(store, dir);
                lifecycle(store, surface, dir);
                // Closing an active PNG and background must release both.
            }
            assert surface.live.isEmpty() && surface.registrations == surface.releases && surface.peak <= 3;
            System.out.printf("Counting surface: %d uploads, %d releases, transient peak %d during replacement, %d alerts%n",
                    surface.registrations, surface.releases, surface.peak, surface.alerts);
            protectedProfiles(dir);
            restart(file);
            corrupt(dir);
            System.out.println("CrosshairStoreCheck PASS: temporary files, real codecs/async persistence, no GPU");
        } finally {
            try (var files = Files.walk(dir)) {
                for (Path entry : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(entry);
            }
        }
    }

    private static void presets(CrosshairStore store) {
        assert store.presets().equals(BUILT_INS);
        store.select("Minimal");
        assert store.current().equals(DEFAULTS.withAll(Map.of("shape", 2, "size", 4, "color", "#6bffcb")));
        store.select("Orbit");
        assert store.current().equals(DEFAULTS.withAll(Map.of("shape", 4, "size", 7, "width", 1, "mode", 1)));
        store.select("Precision");
        assert store.current().equals(DEFAULTS.withAll(Map.of("shape", 7, "size", 5, "gap", 3, "width", 1, "color", "#f9ec81")));
        for (String builtIn : BUILT_INS) {
            reject(() -> store.delete(builtIn));
            reject(() -> store.save(builtIn));
        }
        reject(() -> store.select("missing"));
        reject(() -> store.delete("missing"));
        for (String name : List.of("", "   ", "\u00a0", " \u200b ", "x\ny", "a".repeat(37), "  oRBIT ",
                "Default\u00a0", "\u202fPrecision", "\uFEFFMinimal", "x\u2028y")) {
            reject(() -> store.save(name));
        }
        store.save(" \u00a0  Прицел \u202f  ");
        reject(() -> store.save("пРИЦЕЛ"));
        assert "Прицел".equals(store.selected());
        String longest = "я".repeat(36);
        store.save(longest);
        store.delete("Прицел");
        assert longest.equals(store.selected());
        store.delete(longest);
        assert store.current().equals(DEFAULTS) && store.presets().equals(BUILT_INS);
        System.out.println("4 HTML presets, trim, duplicates, empty/long names, protected deletion PASS");
    }

    private static void negative(CrosshairStore store, Path dir) throws Exception {
        Path png = dir.resolve("not-an-image.png");
        Path json = dir.resolve("bad.json");
        byte[] valid = png(3, 5);
        byte[] badCrc = valid.clone();
        badCrc[30] ^= 0x40;
        for (byte[] bytes : List.of(new byte[0], new byte[100], badCrc, Arrays.copyOf(valid, valid.length - 12),
                width(valid, 2049), width(valid, Integer.MAX_VALUE), png(1, 2049))) {
            Files.write(png, bytes);
            reject(() -> store.readPng(png).join());
        }
        oversized(png, CrosshairAssets.PNG_LIMIT);
        reject(() -> store.readPng(png).join());
        oversized(png, CrosshairAssets.BACKGROUND_LIMIT);
        reject(() -> store.readBackground(png).join());
        reject(() -> store.readPng(dir).join());
        reject(() -> store.readPng(dir.resolve("missing.png")).join());
        reject(() -> store.readPng(null).join());
        reject(() -> store.writeJson(png, DEFAULTS).join());

        var invalid = List.of("{}", "{shape:1}", "{\"shape\":1} {}", "{\"shape\":1,\"shape\":2}",
                "{\"shape\":1,\"color\":\"red\"}", "{\"shape\":1,\"width\":null}",
                "{\"shape\":1,\"target\":0}", "{\"shape\":1,\"mode\":0.5}",
                "{\"shape\":1,\"color\":\"#ffffffff\"}", "{\"shape\":1,\"x\":\"3\"}",
                "{\"shape\":1,\"width\":0.49}", "{\"shape\":1,\"scale\":401}",
                "{\"shape\":1,\"alpha\":1e999}", "{\"shape\":\"8\"}", "{\"shape\":8.001}",
                "{\"shape\":1,\"file\":\"../other-profile.json\"}", "{\"shape\":8}",
                "{\"shape\":8,\"png\":\"https://invalid.invalid/x.png\"}",
                "{\"shape\":8,\"png\":\"file:///x.png\"}", "{\"shape\":8,\"png\":\"data:image/png;base64,?\"}",
                "{\"shape\":8,\"png\":\"data:image/png;base64,AA==\"}",
                "{\"shape\":8,\"png\":\"data:image/png;base64," + Base64.getEncoder().encodeToString(badCrc) + "\"}");
        for (String s : invalid) {
            Files.writeString(json, s);
            reject(() -> store.readJson(json).join());
        }
        oversized(json, CrosshairJson.EXPORT_LIMIT);
        reject(() -> store.readJson(json).join());
        Files.writeString(json, "{\"shape\":4,\"future\":{\"color\":\"ignored\"},\"tc\":\"#FA211C\"}");
        assert store.readJson(json).join().equals(DEFAULTS.withAll(Map.of("shape", 4, "tc", "#fa211c")));
        assert store.current().equals(DEFAULTS) && store.presets().equals(BUILT_INS);

        Files.write(png, png(2048, 2048));
        assert store.readPng(png).join().integer("scale") == 1;
        Files.write(png, padded(valid, CrosshairAssets.PNG_LIMIT));
        var exact = store.readPng(png).join();
        store.writeJson(json, exact).join();
        assert store.readJson(json).join().equals(exact);
        String tooLong = CrosshairAssets.PREFIX + Base64.getEncoder().encodeToString(
                padded(valid, CrosshairAssets.PNG_LIMIT + 1));
        Files.writeString(json, "{\"shape\":8,\"png\":\"" + tooLong + "\"}");
        reject(() -> store.readJson(json).join());
        System.out.printf("Invalid PNG/JSON, 2048×2048 & exact 2 MiB, oversize raw/base64/background, %d malformed JSON cases PASS%n", invalid.size());
    }

    private static void lifecycle(CrosshairStore store, CountingSurface surface, Path dir) throws Exception {
        Path png = dir.resolve("Прицел тест.png");
        Path json = dir.resolve("portable.json");
        Path jpeg = dir.resolve("photo.jpg");
        Files.write(png, png(112, 49));
        ImageIO.write(new BufferedImage(3000, 1000, BufferedImage.TYPE_INT_RGB), "jpeg", jpeg.toFile());
        reject(() -> store.readPng(jpeg).join());
        store.setCurrent(DEFAULTS.withAll(Map.of("x", -40, "y", 61, "tint", true, "keep", false)));
        CrosshairSettings a = store.readPng(png).join();
        assert a.integer("shape") == 8 && a.integer("scale") == 25 && !a.flag("tint") && !a.flag("keep");
        assert a.integer("x") == 0 && a.integer("y") == 0 && a.text("file").equals("Прицел тест.png");
        store.setCurrent(a);
        assert store.image(a) == null;
        surface.runNext();
        CrosshairImage first = store.image(a);
        assert first.width() == 112 && first.height() == 49;
        int[] pixels = surface.live.get(first.texture()).abgr();
        assert pixels[0] == 0 && pixels[1] == 0x801cc25a;
        for (int i = 1; i <= 400; i++) {
            store.setCurrent(a.with("scale", i));
            assert store.image(store.current()) == first;
        }
        CrosshairSettings tinted = a.with("tint", true);
        store.setCurrent(tinted);
        assert surface.live.isEmpty() && store.image(tinted) == null;
        surface.runNext();
        assert surface.live.get(store.image(tinted).texture()).abgr()[1] == 0x80ffffff;

        var background = store.readBackground(jpeg);
        surface.runNext();
        assert background.join().width() == 1500 && background.join().height() == 500;
        assert surface.live.size() == 2;
        reject(() -> store.readBackground(dir).join());
        assert store.background() == background.join();
        var replacement = store.readBackground(png);
        surface.runNext();
        assert replacement.join() == store.background() && !surface.live.containsKey(background.join().texture());

        // The worker has already queued the old render command. Clearing must still suppress its upload.
        var late = store.readBackground(png);
        Runnable staleBackground = surface.take();
        store.clearBackground();
        int registered = surface.registrations;
        staleBackground.run();
        assert late.isCompletedExceptionally() && surface.registrations == registered;
        assert store.background() == null && surface.live.size() == 1;
        store.reload();
        assert surface.live.isEmpty();
        assert store.image(tinted) == null;
        Runnable staleIcon = surface.take();
        Files.write(png, png(5, 7));
        CrosshairSettings b = store.readPng(png).join();
        assert b.integer("scale") == 100;
        store.setCurrent(b);
        staleIcon.run();
        assert surface.registrations == registered;
        assert store.image(b) == null;
        surface.runNext();
        assert store.image(b).width() == 5 && store.image(b).height() == 7;
        store.reload();
        assert store.image(b) == null;
        surface.runNext();
        assert store.image(b) != null && surface.live.size() == 1;

        var lost = b.with("png", "data:image/png;base64,AA==");
        store.setCurrent(lost);
        assert store.image(lost) == null;
        surface.runNext();
        for (int i = 0; i < 240; i++) assert store.image(lost) == null;
        assert surface.alerts == 1 && store.error() != null;
        reject(() -> store.save("Битый PNG"));
        store.clearError();
        assert store.error() == null;
        reject(() -> store.save("Ошибка скрыта"));
        store.setCurrent(b.with("png", ""));
        reject(() -> store.save("Пустой PNG"));
        store.select("Default");
        assert store.error() == null && surface.live.isEmpty();
        store.setCurrent(tinted.with("shape", 1));
        assert store.current().text("png").isEmpty() && store.current().text("file").isEmpty();
        store.writeJson(json, store.current()).join();
        assert !Files.readString(json).contains("base64");

        Files.delete(png);
        store.writeJson(json, tinted).join();
        assert !Files.readString(json).contains(dir.toString()) && store.readJson(json).join().equals(tinted);
        store.setCurrent(tinted);
        store.save("Мой PNG");
        assert store.image(tinted) == null;
        surface.runNext();
        assert store.image(tinted) != null;
        var lastBackground = store.readBackground(jpeg);
        surface.runNext();
        assert lastBackground.join() != null && surface.live.size() == 2;
        System.out.println("ABGR, source-in alpha, 400 scales, replacement, stale queues, reload, fallback, JPEG preview PASS");
    }

    private static void protectedProfiles(Path dir) throws Exception {
        Path config = dir.resolve("config");
        Path mod = config.resolve("cheatclient");
        Path privateStore = mod.resolve("crosshair-v1.json");
        Path profile = Files.createDirectories(mod.resolve("profiles")).resolve("Other.json");
        Path hud = Files.createDirectories(mod.resolve("hud")).resolve("Layout.json");
        try (var store = new CrosshairStore(privateStore, new CountingSurface())) {
            for (Path protectedFile : List.of(config.resolve("cheatclient.json"), privateStore, profile, hud)) {
                Files.writeString(protectedFile, "preserve");
                reject(() -> store.writeJson(protectedFile, DEFAULTS).join());
                assert Files.readString(protectedFile).equals("preserve");
            }
            if (config.getFileSystem().getSeparator().equals("\\")) {
                reject(() -> store.writeJson(mod.resolve("PROFILES/oTHER.JSON"), DEFAULTS).join());
                reject(() -> store.writeJson(config.resolve("CHEATCLIENT.JSON"), DEFAULTS).join());
                assert Files.readString(profile).equals("preserve");
                assert Files.readString(config.resolve("cheatclient.json")).equals("preserve");
            }
            reject(() -> store.writeJson(mod.resolve("profiles/absent.json"), DEFAULTS).join());
            assert !Files.exists(mod.resolve("profiles/absent.json"));
            Path normal = Files.writeString(mod.resolve("profile-export.json"), "old");
            store.writeJson(normal, DEFAULTS).join();
            assert store.readJson(normal).join().equals(DEFAULTS);
        }
        System.out.println("Export guards: global config, private store, module/HUD profiles preserved; normal JSON replace PASS");
    }

    private static void restart(Path file) throws Exception {
        var surface = new CountingSurface();
        try (var store = new CrosshairStore(file, surface)) {
            store.start().join();
            assert "Мой PNG".equals(store.selected()) && store.presets().size() == 5;
            CrosshairSettings saved = store.current();
            reject(() -> store.writeJson(file, DEFAULTS).join());
            assert store.image(saved) == null;
            surface.runNext();
            assert store.image(saved).width() == 112 && store.image(saved).height() == 49;
            store.select("Default");
            assert surface.live.isEmpty();
            store.select("Мой PNG");
            assert store.current().equals(saved);
            store.setCurrent(saved.with("angle", 123));
        }
        try (var store = new CrosshairStore(file, surface)) {
            store.start().join();
            assert store.current().integer("angle") == 123 && store.selected() == null;
            store.select("Мой PNG");
            assert store.current().integer("angle") == 0;
            store.delete("Мой PNG");
        }
        try (var store = new CrosshairStore(file, surface)) {
            store.start().join();
            assert store.presets().equals(BUILT_INS) && store.current().equals(DEFAULTS);
        }
        System.out.println("Restart ×3: portable PNG after deletion of original, selected/edited/removed presets PASS");
    }

    private static void corrupt(Path dir) throws Exception {
        Path file = dir.resolve("damaged.json");
        Files.writeString(file, "bad-json");
        try (var store = new CrosshairStore(file, new CountingSurface())) {
            store.start().join();
            assert store.error() != null && store.current().equals(DEFAULTS);
        }
        assert Files.readString(file).equals("bad-json");
        try (var store = new CrosshairStore(file, new CountingSurface())) {
            store.start().join();
            store.select("Orbit");
        }
        try (var files = Files.list(dir)) {
            var backups = files.filter(p -> p.getFileName().toString().endsWith(".bak")).toList();
            assert backups.size() == 1 && Files.readString(backups.getFirst()).equals("bad-json");
        }
        assert "Orbit".equals(CrosshairJson.load(file).selected());
        byte[] before = Files.readAllBytes(file);
        try {
            CrosshairFiles.write(file, 64, false, false, writer -> {
                writer.write("partial");
                throw new IOException("injected");
            });
            throw new AssertionError("write unexpectedly successful");
        } catch (IOException expected) {
            assert expected.getMessage().equals("injected");
        }
        assert Arrays.equals(before, Files.readAllBytes(file));
        System.out.println("Corrupt store preserved, recovery backup, injected failure before atomic move PASS");
    }

    private static void oversized(Path file, int limit) throws IOException {
        try (var out = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            out.position(limit);
            out.write(ByteBuffer.wrap(new byte[1]));
        }
    }

    private static byte[] width(byte[] png, int width) {
        byte[] copy = png.clone();
        ByteBuffer data = ByteBuffer.wrap(copy);
        data.putInt(16, width);
        CRC32 crc = new CRC32();
        crc.update(copy, 12, 17);
        data.putInt(29, (int) crc.getValue());
        return copy;
    }

    private static byte[] padded(byte[] png, int size) {
        int length = size - png.length - 12;
        ByteBuffer data = ByteBuffer.allocate(size);
        data.put(png, 0, 33);
        data.putInt(length).putInt(0x70614464); // private, ancillary paDd chunk
        data.position(data.position() + length);
        CRC32 crc = new CRC32();
        crc.update(data.array(), 37, length + 4);
        data.putInt((int) crc.getValue());
        data.put(png, 33, png.length - 33);
        return data.array();
    }

    private static byte[] png(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        if (width > 1) image.setRGB(1, 0, 0x805ac21c);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("accepted invalid request");
        } catch (IllegalArgumentException expected) {
            assert !expected.getMessage().isBlank();
        } catch (CompletionException expected) {
            assert expected.getCause() instanceof IllegalArgumentException : expected;
        }
    }

    private static final class CountingSurface implements CrosshairTextures.Surface {
        final Thread owner = Thread.currentThread();
        final BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
        final Map<Identifier, CrosshairAssets.Pixels> live = new HashMap<>();
        int registrations, releases, peak, alerts;

        @Override public void execute(Runnable task) { tasks.add(task); }

        Runnable take() throws InterruptedException {
            Runnable task = tasks.poll(10, TimeUnit.SECONDS);
            if (task == null) throw new AssertionError("missing render task");
            return task;
        }

        void runNext() throws InterruptedException { take().run(); }

        @Override public CrosshairImage upload(CrosshairAssets.Pixels pixels, boolean background) {
            assert Thread.currentThread() == owner;
            var id = Identifier.of("cheatclient", "test/" + ++registrations);
            live.put(id, pixels);
            peak = Math.max(peak, live.size());
            return new CrosshairImage(id, pixels.width(), pixels.height());
        }

        @Override public void destroy(CrosshairImage image) {
            assert Thread.currentThread() == owner;
            if (live.remove(image.texture()) == null) throw new AssertionError("duplicate destroy");
            releases++;
        }

        @Override public void alert(String message) {
            assert Thread.currentThread() == owner && !message.isBlank();
            alerts++;
        }
    }
}
