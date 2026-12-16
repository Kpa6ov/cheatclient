package com.he.cheatclient.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.he.cheatclient.CheatClient;
import com.he.cheatclient.util.update.UpdateLauncher;
import com.he.cheatclient.util.update.UpdateTransaction;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModOrigin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Only the lifecycle stop handler can hand a verified download to the installer. */
public final class Updater {
    public static final String DEFAULT_MANIFEST =
            "https://raw.githubusercontent.com/Kpa6ov/cheatclient/main/dist/latest.json";

    private static final Pattern VERSION = Pattern.compile("[0-9]{1,9}(\\.[0-9]{1,9}){1,5}");
    private static final int MAX_JAR = 64 * 1024 * 1024;
    private static final int MAX_JSON = 1024 * 1024;

    // Publish the manifest, its hash and both change lists together, never piecemeal.
    record Release(String source, String version, URI url, String sha, List<String> changes,
                   List<String> pending) {}
    private record Loaded(Path jar, String version) {}
    private record Prepared(Path game, Path installed, Path staged, String oldVersion,
                            String oldSha, String version, String sha) {}

    private static volatile Release latest;
    private static volatile Prepared prepared;
    private static boolean busy;
    private static boolean stopping;

    private Updater() {}

    public static String currentVersion() {
        return FabricLoader.getInstance().getModContainer(CheatClient.MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.0");
    }

    public static String latestVersion() {
        Release release = latest;
        return release == null ? "" : release.version;
    }

    public static List<String> pendingChanges() {
        Release release = latest;
        return release == null ? List.of() : release.pending;
    }

    public static List<String> latestChanges() {
        Release release = latest;
        return release == null ? List.of() : release.changes;
    }

    public static boolean staged() {
        return prepared != null;
    }

    /** A manual check never invokes the downloader, even with Auto Install enabled. */
    public static void check(String manifest, Consumer<String> report) {
        check(manifest, false, report);
    }

    public static void check(String manifest, boolean autoInstall, Consumer<String> report) {
        check(manifest, autoInstall, true, report);
    }

    public static void check(String manifest, boolean autoInstall, boolean reportIfCurrent, Consumer<String> report) {
        checkForVersion(manifest, currentVersion(), autoInstall, reportIfCurrent, report);
    }

    static void checkForVersion(String manifest, String current, boolean autoInstall,
                                boolean reportIfCurrent, Consumer<String> report) {
        submit(() -> {
            latest = null; // A failed refresh must not authorize installing a stale response.
            Release release = readRelease(manifest, current);
            latest = release;
            if (!isNewer(release.version, current)) return reportIfCurrent ? "Обновлений нет: " + current : null;
            // A profile may contain both a custom manifest AND Auto Install. Its own
            // SHA is not proof of publisher identity; only the built-in channel is automatic.
            if (autoInstall && DEFAULT_MANIFEST.equals(manifest)) return prepare(release);
            String source = DEFAULT_MANIFEST.equals(manifest) ? "" :
                    " Сторонний источник: " + URI.create(manifest).getHost() + ".";
            return "Доступно обновление " + release.version + " (сейчас " + current + ")."
                    + source + " Введи -update install";
        }, report);
    }

    /** An explicit install is bound to the exact source the player just checked. */
    public static void download(String manifest, Consumer<String> report) {
        submit(() -> {
            Release release = latest;
            if (release == null || !release.source.equals(manifest)) return "Сначала -update";
            if (!isNewer(release.version, currentVersion())) return "Обновлений нет: " + currentVersion();
            return prepare(release);
        }, report);
    }

    public static void download(Consumer<String> report) {
        Release release = latest;
        download(release == null ? DEFAULT_MANIFEST : release.source, report);
    }

    /** No state monitor is held during network, file I/O, or callbacks. */
    private static void submit(Callable<String> operation, Consumer<String> report) {
        String refusal;
        synchronized (Updater.class) {
            refusal = stopping ? "Игра закрывается" : busy ? "Проверка или загрузка уже выполняется"
                    : prepared != null ? "Обновление уже подготовлено. Закрой игру для установки" : null;
            if (refusal == null) busy = true;
        }
        if (refusal != null) {
            report.accept(refusal);
            return;
        }
        Thread.ofPlatform().daemon().name("cheatclient-update").start(() -> {
            String message;
            try {
                message = operation.call();
            } catch (Exception ex) {
                // URI, transport and JSON exceptions may contain credentials or response text.
                String detail = ex instanceof Rejected ? ex.getMessage() : ex.getClass().getSimpleName();
                UpdateLauncher.appendLog(gameDir(), "check/download failed: " + detail);
                message = "Ошибка обновления: " + detail + ". Журнал: .cheatclient-update/update.log";
            } finally {
                synchronized (Updater.class) {
                    busy = false;
                }
            }
            if (message != null) report.accept(message);
        });
    }

    private static String prepare(Release release) throws IOException {
        Path game = gameDir();
        Loaded loaded = loadedMod();
        Path installed = loaded.jar();
        String oldVersion = loaded.version();
        String oldSha;
        try {
            UpdateTransaction.checkTarget(game, installed);
            oldSha = UpdateTransaction.sha256(installed);
            UpdateTransaction.verifyJar(installed, CheatClient.MOD_ID, oldVersion, oldSha);
        } catch (IOException invalid) {
            throw new Rejected("Установленный JAR не прошёл проверку");
        }

        // Reject an ambiguous profile before downloading. The launcher and the helper
        // independently repeat this check because the user may keep playing for hours.
        Path destination = UpdateTransaction.destination(installed, release.version);
        try {
            UpdateTransaction.checkPlan(game, installed, destination);
        } catch (IOException conflict) {
            String reason = UpdateTransaction.reason(conflict);
            UpdateLauncher.appendLog(game, "prepare: " + reason + " source=[" + installed.getFileName()
                    + "] destination=[" + destination.getFileName() + "]");
            throw new Rejected(switch (reason) {
                case "destination-conflict" -> "Имя нового JAR уже занято";
                case "duplicate-mod" -> "В mods найден второй JAR cheatclient";
                default -> "Не удалось безопасно проверить папку mods";
            });
        }
        Path stage = UpdateLauncher.createStage(game);
        boolean accepted = false;
        try {
            try (OutputStream out = Files.newOutputStream(stage, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                transfer(release.url, DEFAULT_MANIFEST.equals(release.source), MAX_JAR, out);
            }
            try {
                UpdateTransaction.verifyJar(stage, CheatClient.MOD_ID, release.version, release.sha);
            } catch (IOException invalid) {
                throw new Rejected("Ошибка проверки JAR, версии мода или SHA-256");
            }
            synchronized (Updater.class) {
                if (stopping) return "Игра уже закрывается, обновление отменено";
                prepared = new Prepared(game, installed, stage, oldVersion, oldSha, release.version, release.sha);
                accepted = true;
            }
            return "Скачано и проверено: " + release.version + ". Закрой игру для установки";
        } finally {
            if (!accepted) UpdateLauncher.discardStage(game, stage);
        }
    }

    public static void applyOnExit() {
        Prepared job;
        synchronized (Updater.class) {
            if (stopping) return;
            stopping = true;
            job = prepared;
            prepared = null;
        }
        if (job == null) return;
        try {
            UpdateLauncher.launch(job.game, job.installed, job.staged,
                    job.oldVersion, job.oldSha, job.version, job.sha);
        } catch (IOException | RuntimeException ex) {
            // The launcher records a profile-local failure to show at the next startup.
            CheatClient.LOGGER.warn("Could not start updater ({})", ex.getClass().getSimpleName());
        }
    }

    /** Called once the menu can display a notification, independently of module state. */
    public static void readResult(Consumer<Optional<String>> ready) {
        Thread.ofPlatform().daemon().name("cheatclient-update-result").start(() -> {
            Optional<String> result = Optional.empty();
            try {
                Loaded loaded = loadedMod();
                result = UpdateLauncher.consumeResult(gameDir(), loaded.version(), loaded.jar());
            } catch (IOException | RuntimeException ex) {
                CheatClient.LOGGER.warn("Could not read updater result ({})", ex.getClass().getSimpleName());
            }
            ready.accept(result);
        });
    }

    private static Path gameDir() {
        return FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
    }

    private static Loaded loadedMod() throws IOException {
        var container = FabricLoader.getInstance().getModContainer(CheatClient.MOD_ID).orElseThrow();
        ModOrigin origin = container.getOrigin();
        if (!CheatClient.MOD_ID.equals(container.getMetadata().getId())
                || origin.getKind() != ModOrigin.Kind.PATH || origin.getPaths().size() != 1) {
            throw new Rejected("Не удалось определить установленный JAR");
        }
        return new Loaded(origin.getPaths().getFirst().toAbsolutePath().normalize(),
                container.getMetadata().getVersion().getFriendlyString());
    }

    static Release readRelease(String manifest, String current) throws IOException {
        URI uri = URI.create(manifest);
        boolean official = DEFAULT_MANIFEST.equals(manifest);
        JsonObject root = JsonParser.parseString(get(uri, official)).getAsJsonObject();
        String version = field(root, "version");
        if (!VERSION.matcher(version).matches()) throw new Rejected("Некорректная версия в манифесте");
        String sha = field(root, "sha256");
        if (!sha.matches("[a-fA-F0-9]{64}")) throw new Rejected("Некорректный SHA-256 в манифесте");
        URI jar = URI.create(field(root, "url"));
        validate(jar, official);
        if (!loopback(uri) && loopback(jar)) throw new Rejected("Некорректная ссылка на JAR");
        List<String> changes = changes(root);
        List<String> pending = new ArrayList<>();
        if (uri.getPath().endsWith("/latest.json")) {
            try {
                var history = JsonParser.parseString(get(uri.resolve("changelog.json"), official)).getAsJsonArray();
                for (var element : history) {
                    if (!element.isJsonObject()) continue;
                    JsonObject entry = element.getAsJsonObject();
                    String v = field(entry, "version");
                    if (isNewer(v, current) && !isNewer(v, version)) {
                        for (String line : changes(entry)) {
                            if (pending.size() >= 256) break;
                            pending.add(v + ": " + line);
                        }
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                pending.clear(); // Optional history must not invalidate an otherwise good release.
            }
        }
        return new Release(manifest, version, jar, sha.toLowerCase(Locale.ROOT), changes, List.copyOf(pending));
    }

    private static String field(JsonObject object, String key) {
        var value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    private static List<String> changes(JsonObject entry) {
        List<String> out = new ArrayList<>();
        if (entry.has("changes") && entry.get("changes").isJsonArray()) {
            for (var value : entry.getAsJsonArray("changes")) {
                if (out.size() == 256) break;
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                    addLine(out, value.getAsString());
                }
            }
        } else {
            field(entry, "notes").lines().limit(256).forEach(line -> addLine(out, line));
        }
        return List.copyOf(out);
    }

    private static void addLine(List<String> out, String text) {
        String line = text.strip().replaceAll("[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}§]", " ");
        if (!line.isBlank()) out.add(line.substring(0, Math.min(1024, line.length())));
    }

    private static String get(URI uri, boolean official) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transfer(uri, official, MAX_JSON, out);
        String body = out.toString(StandardCharsets.UTF_8);
        return body.startsWith("\uFEFF") ? body.substring(1) : body;
    }

    private static boolean loopback(URI uri) {
        String host = uri.getHost();
        return "127.0.0.1".equals(host) || "[::1]".equals(host) || "localhost".equalsIgnoreCase(host);
    }

    static void validate(URI uri, boolean official) throws IOException {
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getFragment() != null
                || (!https && !("http".equalsIgnoreCase(uri.getScheme()) && loopback(uri)))) {
            throw new Rejected("Требуется безопасная ссылка на обновление");
        }
        if (official) {
            String url = uri.normalize().toASCIIString();
            if (!(url.startsWith("https://raw.githubusercontent.com/Kpa6ov/cheatclient/main/dist/")
                    || url.startsWith("https://github.com/Kpa6ov/cheatclient/releases/download/")
                    || url.startsWith("https://release-assets.githubusercontent.com/"))) {
                throw new Rejected("Недоверенный адрес канала обновлений");
            }
        }
    }

    private static HttpURLConnection open(URI uri) throws IOException {
        return (HttpURLConnection) (loopback(uri) ? uri.toURL().openConnection(Proxy.NO_PROXY)
                : uri.toURL().openConnection());
    }

    private static void transfer(URI uri, boolean official, int limit, OutputStream out) throws IOException {
        boolean local = loopback(uri);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(limit == MAX_JAR ? 60 : 15);
        for (int attempt = 0; attempt < 5; attempt++) {
            validate(uri, official);
            if (local != loopback(uri)) throw new Rejected("Недопустимое перенаправление");
            HttpURLConnection connection = open(uri);
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(15_000);
                connection.setRequestProperty("User-Agent", "cheatclient-updater");
                int code = connection.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new Rejected("Перенаправление без адреса");
                    uri = uri.resolve(location);
                    continue;
                }
                if (code != 200) throw new Rejected("HTTP " + code);
                long length = connection.getContentLengthLong();
                if (length > limit) throw new Rejected("Ответ слишком большой");
                try (var in = connection.getInputStream()) {
                    byte[] buffer = new byte[16384];
                    int total = 0;
                    for (int n; (n = in.read(buffer)) != -1; ) {
                        if (System.nanoTime() > deadline) throw new Rejected("Истекло время загрузки");
                        total += n;
                        if (total > limit) throw new Rejected("Ответ слишком большой");
                        out.write(buffer, 0, n);
                    }
                    if (total == 0 || (length != -1 && total != length)) throw new Rejected("Ответ неполный");
                }
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new Rejected("Слишком много перенаправлений");
    }

    /** Only internally generated, safe-to-display diagnostic strings. */
    private static final class Rejected extends IOException {
        Rejected(String message) { super(message); }
    }

    static boolean isNewer(String candidate, String current) {
        if (!VERSION.matcher(candidate).matches() || !VERSION.matcher(current).matches()) return false;
        String[] a = candidate.split("\\.");
        String[] b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int left = i < a.length ? Integer.parseInt(a[i]) : 0;
            int right = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (left != right) return left > right;
        }
        return false;
    }
}
