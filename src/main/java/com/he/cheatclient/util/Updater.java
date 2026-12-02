package com.he.cheatclient.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.CheatClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.Consumer;

/**
 * Self-update: reads a small manifest, downloads the matching jar and swaps it on
 * exit. The jar cannot be replaced while the game runs, so a one-shot script waits
 * for this process to disappear and then moves the file into place.
 */
public final class Updater {
    /** Public manifest; must be reachable without a token. */
    public static final String DEFAULT_MANIFEST =
            "https://raw.githubusercontent.com/Kpa6ov/cheatclient/main/dist/latest.json";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static volatile String latestVersion = "";
    private static volatile String latestUrl = "";
    private static volatile String latestSha = "";
    private static final java.util.List<String> latestChanges = new java.util.ArrayList<>();
    private static final java.util.List<String> pendingChanges = new java.util.ArrayList<>();
    private static volatile Path staged;
    private static volatile boolean running;

    private Updater() {
    }

    public static String currentVersion() {
        return FabricLoader.getInstance().getModContainer(CheatClient.MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.0");
    }

    public static String latestVersion() {
        return latestVersion;
    }

    /** Everything that changed between this build and the newest one. */
    public static java.util.List<String> pendingChanges() {
        synchronized (pendingChanges) {
            return java.util.List.copyOf(pendingChanges);
        }
    }

    /** Change lines for the latest build, as published in the manifest. */
    public static java.util.List<String> latestChanges() {
        synchronized (latestChanges) {
            return java.util.List.copyOf(latestChanges);
        }
    }

    public static boolean staged() {
        return staged != null && Files.exists(staged);
    }

    /** Fetches the manifest off the render thread; reports through the callback. */
    public static void check(String manifestUrl, Consumer<String> report) {
        if (running) {
            return;
        }
        running = true;
        Thread thread = new Thread(() -> {
            try {
                String body = get(manifestUrl);
                JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                String version = root.has("version") ? root.get("version").getAsString() : "";
                String url = root.has("url") ? root.get("url").getAsString() : "";
                String sha = root.has("sha256") ? root.get("sha256").getAsString() : "";
                if (version.isEmpty() || url.isEmpty()) {
                    report.accept("Автообновление: манифест пустой");
                    return;
                }
                latestVersion = version;
                latestUrl = url;
                latestSha = sha;
                synchronized (latestChanges) {
                    latestChanges.clear();
                    if (root.has("changes") && root.get("changes").isJsonArray()) {
                        root.getAsJsonArray("changes").forEach(element ->
                                latestChanges.add(element.getAsString()));
                    } else if (root.has("notes")) {
                        for (String line : root.get("notes").getAsString().split("\\n")) {
                            if (!line.isBlank()) {
                                latestChanges.add(line.trim());
                            }
                        }
                    }
                }
                loadHistory(manifestUrl);
                if (!isNewer(version, currentVersion())) {
                    report.accept("Обновлений нет: " + currentVersion());
                    return;
                }
                report.accept("Доступно обновление " + version
                        + " (сейчас " + currentVersion() + "). Введи -update install");
            } catch (Exception exception) {
                CheatClient.LOGGER.warn("Update check failed", exception);
                report.accept("Не удалось проверить обновление: " + exception.getMessage());
            } finally {
                running = false;
            }
        }, "cheatclient-update-check");
        thread.setDaemon(true);
        thread.start();
    }

    /** Downloads and verifies the new jar; returns a human-readable result. */
    public static String download() {
        if (latestUrl.isEmpty()) {
            return "Сначала -update";
        }
        try {
            Path dir = FabricLoader.getInstance().getGameDir().resolve("mods").resolve(".cheatclient");
            Files.createDirectories(dir);
            Path target = dir.resolve("cheatclient-" + latestVersion + ".jar");
            byte[] data = HTTP.send(HttpRequest.newBuilder(URI.create(latestUrl))
                            .timeout(Duration.ofSeconds(60)).build(),
                    HttpResponse.BodyHandlers.ofByteArray()).body();
            if (data.length < 1024) {
                return "Скачался пустой файл";
            }
            if (!latestSha.isEmpty()) {
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
                if (!hash.equalsIgnoreCase(latestSha)) {
                    return "Хеш не совпал — скачивание отменено";
                }
            }
            if (data[0] != 'P' || data[1] != 'K') {
                return "Файл не похож на jar";
            }
            Files.write(target, data);
            staged = target;
            return "Скачано " + latestVersion + ", установится после выхода из игры";
        } catch (Exception exception) {
            CheatClient.LOGGER.warn("Update download failed", exception);
            return "Ошибка скачивания: " + exception.getMessage();
        }
    }

    /**
     * Writes and starts a script that waits for this process to end, then replaces
     * the mod jar. Called on shutdown.
     */
    public static void applyOnExit() {
        Path stagedJar = staged;
        if (stagedJar == null || !Files.exists(stagedJar)) {
            return;
        }
        Path installed = installedJar();
        if (installed == null) {
            return;
        }
        try {
            Path script = stagedJar.getParent().resolve("swap.cmd");
            long pid = ProcessHandle.current().pid();
            // `start "path"` reads the quoted path as a window title and runs nothing,
            // so the empty title argument is required. The log keeps a record when the
            // move fails, otherwise the script deletes itself and nothing is left.
            String text = String.join("\r\n",
                    "@echo off",
                    "set log=%~dp0swap.log",
                    ":wait",
                    "timeout /t 1 /nobreak >nul",
                    "tasklist /FI \"PID eq " + pid + "\" 2>nul | find \"" + pid + "\" >nul && goto wait",
                    "echo %DATE% %TIME% moving >>\"%log%\"",
                    "move /Y \"" + stagedJar + "\" \"" + installed + "\" >>\"%log%\" 2>&1",
                    "if errorlevel 1 (echo failed >>\"%log%\" & exit /b 1)",
                    "echo ok >>\"%log%\"",
                    "del \"%~f0\"");
            Files.writeString(script, text);
            new ProcessBuilder("cmd", "/c", "start", "", "/min", script.toString())
                    .directory(script.getParent().toFile())
                    .start();
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Update swap failed", exception);
        }
    }


    /** Collects every changelog entry newer than this build, oldest last. */
    private static void loadHistory(String manifestUrl) {
        String url = manifestUrl.replace("latest.json", "changelog.json");
        if (url.equals(manifestUrl)) {
            return;
        }
        synchronized (pendingChanges) {
            pendingChanges.clear();
            try {
                String body = get(url);
                if (!body.startsWith("[")) {
                    return;
                }
                var array = JsonParser.parseString(body).getAsJsonArray();
                String current = currentVersion();
                for (var element : array) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject entry = element.getAsJsonObject();
                    String version = entry.has("version") ? entry.get("version").getAsString() : "";
                    if (version.isEmpty() || !isNewer(version, current)) {
                        continue;
                    }
                    if (entry.has("changes") && entry.get("changes").isJsonArray()) {
                        for (var change : entry.getAsJsonArray("changes")) {
                            pendingChanges.add(version + ": " + change.getAsString());
                        }
                    }
                }
            } catch (Exception exception) {
                CheatClient.LOGGER.warn("Update changelog failed", exception);
            }
        }
    }
    private static Path installedJar() {
        return FabricLoader.getInstance().getModContainer(CheatClient.MOD_ID)
                .flatMap(container -> container.getOrigin().getPaths().stream().findFirst())
                .orElse(null);
    }

    private static String get(String url) throws IOException, InterruptedException {
        HttpResponse<String> response = HTTP.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "cheatclient-updater")
                .build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }
        // PowerShell's Set-Content happily prepends a UTF-8 BOM, and Gson refuses it.
        return response.body().replace("\uFEFF", "").trim();
    }

    /** Numeric semver compare; "1.0.10" is newer than "1.0.9". */
    static boolean isNewer(String candidate, String current) {
        String[] a = candidate.replaceAll("[^0-9.]", "").split("\\.");
        String[] b = current.replaceAll("[^0-9.]", "").split("\\.");
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            int left = i < a.length && !a[i].isEmpty() ? Integer.parseInt(a[i]) : 0;
            int right = i < b.length && !b[i].isEmpty() ? Integer.parseInt(b[i]) : 0;
            if (left != right) {
                return left > right;
            }
        }
        return false;
    }
}
