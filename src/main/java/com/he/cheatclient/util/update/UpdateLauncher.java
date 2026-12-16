package com.he.cheatclient.util.update;

import java.io.IOException;
import java.io.StreamCorruptedException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.zip.ZipFile;

import static com.he.cheatclient.util.update.UpdateJob.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE_NEW;

/** The game-side end of the updater. No commands, scripts, shell or PATH lookups. */
public final class UpdateLauncher {
    private static final String EMBEDDED = "cheatclient-update-helper.jar";
    private static final String LOG_HINT = DIRECTORY + "/" + LOG;

    private UpdateLauncher() {}

    public static Path logPath(Path gameDir) {
        return gameDir.resolve(DIRECTORY).resolve(LOG);
    }

    /** Only static diagnostics, safe versions, status codes and exception types. No URLs or traces. */
    public static void appendLog(Path gameDir, String safeMessage) {
        try {
            log(directory(gameDir, true), safeMessage);
        } catch (IOException | RuntimeException ignored) {
            // Reporting a failure must never interfere with a game tick.
        }
    }

    /** A separate reservation prevents cleanup of a second instance's in-flight download. */
    public static Path createStage(Path gameDir) throws IOException {
        Path dir = directory(gameDir, true);
        try (var lock = claim(dir)) {
            if (lock == null || hasJob(dir)) throw new IOException("Update in progress");
            UUID id = UUID.randomUUID();
            Files.writeString(owner(dir, id), Owner.of(ProcessHandle.current()).encoded(), CREATE_NEW);
            return Files.createFile(dir.resolve("stage-" + id + ".part"));
        }
    }

    public static void discardStage(Path gameDir, Path staged) {
        try {
            Path dir = directory(gameDir, false);
            UUID id = stageId(dir, staged);
            try (var lock = tryLock(dir)) {
                if (lock != null && !hasJob(dir) && reservation(dir, id).equals(Owner.of(ProcessHandle.current())))
                    cleanup(dir, id);
            }
        } catch (IOException | RuntimeException ignored) {
            // An unclaimed stage can be removed after the owning JVM stops.
        }
    }

    /** Tolerate a concurrent startup sweep, but never wait here for a child or an existing job. */
    private static FileChannel claim(Path dir) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(200);
        for (;;) {
            FileChannel lock = tryLock(dir);
            if (lock != null || hasJob(dir) || System.nanoTime() >= deadline) return lock;
            try {
                Thread.sleep(10);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
    }

    /** Single shutdown handoff; one child can claim the job written under this lock. */
    public static void launch(Path gameDir, Path installed, Path staged, String oldVersion,
                              String oldSha, String newVersion, String newSha) throws IOException {
        Path dir = directory(gameDir, true);
        try (var lock = claim(dir)) {
            if (hasJob(dir)) {
                log(dir, "launch: duplicate suppressed");
                return;
            }
            UUID id = stageId(dir, staged);
            Owner parent = Owner.of(ProcessHandle.current());
            if (!reservation(dir, id).equals(parent)) throw new IOException("Wrong stage owner");
            UpdateJob job = new UpdateJob(dir, id, installed.getFileName().toString(),
                    oldVersion, oldSha, newVersion, newSha, parent, true);
            if (lock == null) {
                // We cannot write the shared job. Leave a diagnostic in our own reservation instead.
                log(dir, "launch: profile lock timeout id=" + id + job.names());
                Files.writeString(owner(dir, id), "\n" + newVersion, APPEND, NOFOLLOW_LINKS);
                throw new IOException("Update lock timeout");
            }
            String phase = "prepare";
            try {
                job.save(Status.PENDING, null);
                UpdateTransaction.checkPlan(gameDir, installed, job.destinationPath());
                if (!job.installed().equals(installed.toRealPath())
                        || !oldSha.equalsIgnoreCase(UpdateTransaction.sha256(installed)))
                    throw new IOException("Installed JAR changed");
                phase = "Java executable";
                Path java = executable();
                phase = "extract";
                extract(job);
                ProcessBuilder builder = new ProcessBuilder(java.toString(), "-jar",
                        job.helper().getFileName().toString(), job.id().toString(), job.proof())
                        .directory(dir.toFile())
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD);
                // Do not reapply launcher agents, argument files, class paths or JVM options.
                for (String key : new String[]{"JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "CLASSPATH"})
                    builder.environment().remove(key);
                phase = "start";
                Process child = builder.start();
                child.getOutputStream().close();
                Owner helper = Owner.of(child.toHandle());
                job.save(Status.PENDING, helper);
                log(dir, "launch: helper pid=" + helper.pid() + " id=" + id
                        + " from=" + oldVersion + " to=" + newVersion + job.names());
            } catch (IOException | RuntimeException failure) {
                log(dir, "launch: " + phase + " failed " + UpdateTransaction.reason(failure)
                        + " id=" + id + job.names());
                job.finish(Status.FAILED);
                throw new IOException("Update launch failed", failure);
            }
        }
    }

    private static Path executable() throws IOException {
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
        Path bin = Path.of(System.getProperty("java.home"), "bin", windows ? "javaw.exe" : "java");
        if (!bin.isAbsolute() || !Files.isRegularFile(bin) || !Files.isExecutable(bin))
            throw new IOException("Java launcher unavailable");
        return bin;
    }

    // Read from the confirmed installed artifact, not a resource supplied by another class loader.
    private static void extract(UpdateJob job) throws IOException {
        try (ZipFile source = new ZipFile(job.installed().toFile())) {
            var entry = source.getEntry(EMBEDDED);
            if (entry == null || entry.getSize() < 1 || entry.getSize() > 2_097_152)
                throw new IOException("Missing helper");
            try (var in = source.getInputStream(entry)) {
                byte[] bytes = in.readNBytes((int) entry.getSize() + 1);
                if (bytes.length != entry.getSize()) throw new IOException("Invalid helper size");
                Files.write(job.helper(), bytes, CREATE_NEW);
            }
        }
        try (JarFile jar = new JarFile(job.helper().toFile())) {
            var manifest = jar.getManifest();
            if (manifest == null || !"com.he.cheatclient.util.update.UpdateHelper".equals(
                    manifest.getMainAttributes().getValue("Main-Class"))
                    || manifest.getMainAttributes().getValue("Class-Path") != null
                    || jar.getEntry("com/he/cheatclient/util/update/UpdateHelper.class") == null)
                throw new IOException("Invalid helper");
        }
        if (!job.oldSha().equalsIgnoreCase(UpdateTransaction.sha256(job.installed())))
            throw new IOException("Installed JAR changed");
    }

    /** Call on the startup worker, not a render thread. A rapid restart can overlap the helper. */
    public static Optional<String> consumeResult(Path gameDir, String loadedVersion, Path loadedJar) {
        if (Files.notExists(gameDir.resolve(DIRECTORY), NOFOLLOW_LINKS)) return Optional.empty();
        try {
            Path dir = directory(gameDir, false);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            do {
                try (var lock = tryLock(dir)) {
                    if (lock != null) {
                        if (!hasJob(dir)) return prune(dir);
                        State state = readStatus(dir, RESULT);
                        if (state == null) state = readStatus(dir, PENDING);
                        if (state == null) {
                            prune(dir);
                            return Optional.of("Повреждён отчёт обновления. Журнал: " + LOG_HINT);
                        }
                        if (state.status() != Status.PENDING || state.helper() == null || !state.helper().alive()) {
                            if (deferToNextRun(state, loadedVersion, loadedJar)) return Optional.empty();
                            return Optional.of(consume(state, loadedVersion, loadedJar));
                        }
                    }
                }
                Thread.sleep(100);
            } while (System.nanoTime() < deadline);
            log(dir, "startup: helper still active, keeping result");
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            appendLog(gameDir, "startup: " + failure.getClass().getSimpleName());
        }
        return Optional.empty();
    }

    /** Quarantine malformed records only, never a transient read/sharing error or a link. */
    private static State readStatus(Path dir, String name) throws IOException {
        Path path = dir.resolve(name);
        if (Files.notExists(path, NOFOLLOW_LINKS)) return null;
        try {
            return read(dir, name);
        } catch (StreamCorruptedException invalid) {
            if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) throw invalid;
            Files.move(path, dir.resolve("invalid-" + UUID.randomUUID() + ".bak"));
            log(dir, "startup: quarantined " + name);
            return null;
        }
    }

    private static boolean deferToNextRun(State state, String version, Path loadedJar) throws IOException {
        UpdateJob job = state.job();
        if (state.status() == Status.FAILED || job.rollbackStarted()
                || !job.oldVersion().equals(version) || loadedJar == null)
            return false;
        // A restart may race either half of the rename. Its original path can already be gone:
        // use it only to defer a notification, never as evidence of a successful installation.
        Path origin = loadedJar.toAbsolutePath().normalize();
        if (!origin.equals(job.installed()) && !origin.equals(job.destinationPath())) return false;
        if (state.status() == Status.INSTALLED) {
            long commit = Files.getLastModifiedTime(job.dir().resolve(RESULT), NOFOLLOW_LINKS).toMillis();
            if (Owner.of(ProcessHandle.current()).started() > commit) return false;
        }
        try {
            return UpdateTransaction.installed(job.game(), job.destinationPath(), job.newVersion(), job.newSha());
        } catch (IOException cannotConfirm) {
            return false;
        }
    }

    private static boolean loaded(UpdateJob job, Path origin, String version, String sha) throws IOException {
        // Check the actual Fabric origin before resolving any links. A symlink pointing at the
        // right JAR or a different copy with matching bytes is not the expected loaded mod.
        UpdateTransaction.checkTarget(job.game(), origin);
        return origin.toRealPath().equals(job.destinationPath())
                && UpdateTransaction.installed(job.game(), job.destinationPath(), version, sha);
    }

    private static String consume(State state, String loadedVersion, Path loadedJar) throws IOException {
        UpdateJob job = state.job();
        Path dir = job.dir();
        // A dead helper may have committed the move but not its result. Conversely, after
        // only the first rename the original bytes are runnable under the new filename.
        boolean verified = false, interruptedRename = false;
        try {
            if (loadedJar != null && state.status() != Status.FAILED && !job.rollbackStarted()
                    && job.newVersion().equals(loadedVersion))
                verified = loaded(job, loadedJar, job.newVersion(), job.newSha());
            if (loadedJar != null && !job.installed().equals(job.destinationPath())
                    && job.oldVersion().equals(loadedVersion) && Files.notExists(job.installed(), NOFOLLOW_LINKS))
                interruptedRename = loaded(job, loadedJar, job.oldVersion(), job.oldSha());
        } catch (IOException invalid) {
            log(dir, "startup: cannot confirm installed JAR " + UpdateTransaction.reason(invalid) + job.names());
        }

        // A status file alone never authorizes moving a mod on startup. Keep the backup and
        // record the original name even when a hard stop prevented the helper's rollback.
        if (job.rollbackStarted()) {
            verified = false; // A hard stop during recovery may leave the candidate at destination.
            log(dir, "startup: rollback requested; no success confirmed, verify backup-"
                    + job.oldSha().toLowerCase(Locale.ROOT) + ".bak before recovery" + job.names());
        }
        if (interruptedRename)
            log(dir, "startup: interrupted rename; original bytes at destination, rollback not completed;"
                    + " close game, verify old SHA, restore source name only if free; backup=backup-"
                    + job.oldSha().toLowerCase(Locale.ROOT) + ".bak" + job.names());
        // V2 pending alone cannot distinguish a committed move from a crash as rollback
        // was beginning (even writing its intent marker could have failed on a full disk).
        boolean incomplete = verified && job.versioned() && state.status() == Status.PENDING;
        boolean confirmed = verified && !incomplete;
        if (incomplete)
            log(dir, "startup: loaded JAR verified, missing final receipt; retain backup-"
                    + job.oldSha().toLowerCase(Locale.ROOT) + ".bak" + job.names());
        Files.deleteIfExists(dir.resolve(PENDING));
        Files.deleteIfExists(dir.resolve(RESULT));
        log(dir, "startup: " + state.status() + " confirmed=" + confirmed + " id=" + job.id() + job.names());
        cleanup(dir, job.id(), job);
        prune(dir);
        if (interruptedRename)
            return "Обновление прервано: прежняя версия под новым именем. Повтори установку. Журнал: " + LOG_HINT;
        if (incomplete)
            return "Загружена версия " + job.newVersion() + ", но установка не подтверждена. Журнал: " + LOG_HINT;
        return confirmed ? "Обновление установлено: " + job.newVersion()
                : "Обновление " + job.newVersion() + " не подтверждено. Журнал: " + LOG_HINT;
    }

    private static boolean hasJob(Path dir) {
        return !Files.notExists(dir.resolve(PENDING), NOFOLLOW_LINKS)
                || !Files.notExists(dir.resolve(RESULT), NOFOLLOW_LINKS);
    }

    private static UUID stageId(Path dir, Path file) throws IOException {
        String name = file.getFileName().toString();
        if (!dir.equals(file.toAbsolutePath().normalize().getParent()) || !name.matches("stage-[a-f0-9-]{36}\\.part"))
            throw new IOException("Invalid update stage");
        return UUID.fromString(name.substring(6, 42));
    }

    private static Owner reservation(Path dir, UUID id) throws IOException {
        try (var in = Files.newInputStream(owner(dir, id), NOFOLLOW_LINKS)) {
            return Owner.parse(new String(in.readNBytes(64), StandardCharsets.US_ASCII));
        }
    }

    private static Optional<String> prune(Path dir) {
        Optional<String> failure = Optional.empty();
        try (var files = Files.newDirectoryStream(dir, "stage-*.owner")) {
            for (Path marker : files) {
                try {
                    String name = marker.getFileName().toString();
                    if (!name.matches("stage-[a-f0-9-]{36}\\.owner")) continue;
                    UUID id = UUID.fromString(name.substring(6, 42));
                    try (var in = Files.newInputStream(marker, NOFOLLOW_LINKS)) {
                        String[] lines = new String(in.readNBytes(128), StandardCharsets.US_ASCII).split("\n", -1);
                        if (Owner.parse(lines[0]).alive()) continue;
                        if (lines.length == 2 && lines[1].matches("[0-9]{1,9}(\\.[0-9]{1,9}){1,5}"))
                            failure = Optional.of("Не удалось установить " + lines[1] + ". Журнал: " + LOG_HINT);
                        cleanup(dir, id);
                    }
                } catch (IOException | RuntimeException ignored) {
                    // Unknown files are not ours to delete.
                }
            }
        } catch (IOException | RuntimeException ignored) {
            log(dir, "startup: deferred cleanup");
        }
        return failure;
    }

    private static void cleanup(Path dir, UUID id) {
        cleanup(dir, id, null);
    }

    private static void cleanup(Path dir, UUID id, UpdateJob job) {
        try {
            if (job == null) {
                Files.deleteIfExists(dir.resolve("stage-" + id + ".part"));
            } else {
                job.discardVerifiedStage();
                // Detach a suspicious stage even if cleanup of the private helper must wait:
                // otherwise a later orphan sweep would delete it without a digest check.
                if (!Files.notExists(job.staged(), NOFOLLOW_LINKS)) Files.deleteIfExists(owner(dir, id));
            }
            Files.deleteIfExists(dir.resolve("helper-" + id + ".jar"));
            Files.deleteIfExists(owner(dir, id));
        } catch (IOException ignored) {
            // A just-finished javaw may still hold its private JAR. Keep the reservation for next time.
            log(dir, "startup: deferred cleanup id=" + id);
        }
    }
}
