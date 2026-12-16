package com.he.cheatclient.util.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.Properties;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.he.cheatclient.util.update.UpdateJob.*;

/** Profile handoff regressions. No real launcher, game, network or published artifact is required. */
public final class UpdateHandoffCheck {
    private static final String OLD = "2.0.1";
    private static final String NEXT = "2.0.2";
    private static final String BAD_HASH = "0".repeat(64);

    private static Path fixture(Path game) throws IOException {
        return fixture(game, "Мой мод & #; π (77).jar", "cheatclient", NEXT);
    }

    private static Path fixture(Path game, String name, String modId, String version) throws IOException {
        Path jar = Files.createDirectories(game.resolve("mods")).resolve(name);
        try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            zip.putNextEntry(new ZipEntry("fabric.mod.json"));
            zip.write(("{\"schemaVersion\":1,\"id\":\"" + modId + "\",\"version\":\"" + version + "\"}")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            String entry = "com/he/cheatclient/CheatClient.class";
            zip.putNextEntry(new ZipEntry(entry));
            try (var in = UpdateHandoffCheck.class.getResourceAsStream("/" + entry)) {
                if (in == null) throw new IOException("Missing compiled fixture");
                in.transferTo(zip);
            }
            zip.closeEntry();
        }
        return jar;
    }

    private static void corrupt(Path game, Path dir, Path jar, String name) throws Exception {
        String original = "truncated-" + name;
        Files.writeString(dir.resolve(name), original);
        String notice = UpdateLauncher.consumeResult(game, OLD, jar).orElseThrow();
        assert notice.contains(LOG) && Files.notExists(dir.resolve(name));
        assert UpdateLauncher.consumeResult(game, OLD, jar).isEmpty();
        boolean preserved = false;
        try (var quarantined = Files.newDirectoryStream(dir, "invalid-*.bak")) {
            for (Path file : quarantined) preserved |= Files.readString(file).equals(original);
        }
        assert preserved : "Malformed record must be preserved, not executed or deleted";
        Path stage = UpdateLauncher.createStage(game);
        UpdateLauncher.discardStage(game, stage);
        assert Files.notExists(stage);
    }

    private static void briefContention(Path game, Path dir, Path jar, String sha) throws Exception {
        Path stage = UpdateLauncher.createStage(game);
        // A short startup sweep used to make the shutdown handler silently discard its only job.
        var held = tryLock(dir);
        assert held != null;
        Thread release = Thread.ofPlatform().start(() -> {
            try (held) {
                Thread.sleep(40);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        try {
            // A deliberately wrong old hash guarantees a recorded failure before starting any child.
            UpdateLauncher.launch(game, jar, stage, OLD, BAD_HASH, NEXT, sha);
            throw new AssertionError("Transient contention silently dropped the update");
        } catch (IOException expected) {
            assert read(dir, RESULT).status() == Status.FAILED;
        } finally {
            release.join();
        }
        assert UpdateLauncher.consumeResult(game, OLD, jar).orElseThrow().contains(LOG);
        assert UpdateLauncher.consumeResult(game, OLD, jar).isEmpty();
    }

    private static void restart(Path game, Path dir, Path jar, String sha) throws Exception {
        Owner vm = Owner.of(ProcessHandle.current());
        UpdateJob job = new UpdateJob(dir, UUID.randomUUID(), jar.getFileName().toString(), OLD, BAD_HASH, NEXT, sha, vm);
        job.save(Status.INSTALLED, null);
        Files.setLastModifiedTime(dir.resolve(RESULT), FileTime.fromMillis(vm.started() + 2000));
        assert UpdateLauncher.consumeResult(game, OLD, jar).isEmpty() : "Old JVM saw premature success";
        assert Files.exists(dir.resolve(RESULT)) : "A very fast restart consumed the new version's result";
        assert UpdateLauncher.consumeResult(game, NEXT, jar).orElseThrow().contains("установлено");
        assert UpdateLauncher.consumeResult(game, NEXT, jar).isEmpty();

        job.save(Status.PENDING, null);
        assert UpdateLauncher.consumeResult(game, NEXT, jar).orElseThrow().contains("установлено")
                : "Interrupted after the atomic move";
        job.save(Status.INSTALLED, null);
        Files.setLastModifiedTime(dir.resolve(RESULT), FileTime.fromMillis(vm.started() - 2000));
        assert UpdateLauncher.consumeResult(game, OLD, jar).orElseThrow().contains(LOG)
                : "The loaded version, not just the disk, must match";
        new UpdateJob(dir, UUID.randomUUID(), job.target(), OLD, sha, NEXT, BAD_HASH, vm).save(Status.INSTALLED, null);
        assert UpdateLauncher.consumeResult(game, NEXT, jar).orElseThrow().contains(LOG)
                : "A matching version without the expected hash is not success";
    }

    private static Properties properties(Path marker) throws IOException {
        Properties p = new Properties();
        try (var in = Files.newInputStream(marker)) { p.load(in); }
        return p;
    }

    private static void rejectedMarker(UpdateJob job, String field, String value) throws Exception {
        job.save(Status.INSTALLED, null);
        Path marker = job.dir().resolve(RESULT);
        Properties p = properties(marker);
        if (value == null) p.remove(field); else p.setProperty(field, value);
        try (var out = Files.newOutputStream(marker)) { p.store(out, "modified fixture"); }
        assert UpdateLauncher.consumeResult(job.game(), job.newVersion(), job.destinationPath())
                .orElseThrow().contains("Повреждён");
        assert UpdateLauncher.consumeResult(job.game(), job.newVersion(), job.destinationPath()).isEmpty();
    }

    private static void renamed(Path game) throws Exception {
        Files.createDirectory(game);
        String old = "1.0.95", next = "1.0.96";
        String stale = "cheatclient-1.0.91.jar", wanted = "cheatclient-1.0.96.jar";
        Path source = fixture(game, stale, "cheatclient", old);
        Path destination = source.resolveSibling(wanted);
        String oldSha = UpdateTransaction.sha256(source);
        Path dir = directory(game, true);
        Owner vm = Owner.of(ProcessHandle.current());
        Path candidate = fixture(game.resolve("candidate"), wanted, "cheatclient", next);
        String newSha = UpdateTransaction.sha256(candidate);
        UpdateJob job = new UpdateJob(dir, UUID.randomUUID(), stale, old, oldSha, next, newSha, vm, true);
        UpdateJob legacy = new UpdateJob(dir, job.id(), stale, old, oldSha, next, newSha, vm);
        assert !job.proof().equals(legacy.proof());
        assert job.installed().equals(source) && job.destinationPath().equals(destination);
        assert legacy.destinationPath().equals(source);
        assert UpdateLauncher.consumeResult(game, old, source).isEmpty();
        assert Files.exists(source) && Files.notExists(destination) : "Startup alone must never rename the mod";

        // A halt before the no-clobber rename leaves the original intact; never claim an install.
        job.save(Status.PENDING, null);
        assert read(dir, PENDING).job().equals(job);
        assert UpdateLauncher.consumeResult(game, old, source).orElseThrow().contains(LOG);
        assert Files.exists(source) && Files.notExists(destination);

        // A halt just after rename leaves a runnable old JAR. A marker must never be treated
        // as authority to move this already-loaded file on the next startup.
        Path backup = Files.copy(source, UpdateTransaction.backupPath(game, oldSha));
        Files.move(source, destination);
        job.save(Status.PENDING, null);
        String interrupted = UpdateLauncher.consumeResult(game, old, destination).orElseThrow();
        assert interrupted.contains("прервано") && !interrupted.contains("установлено");
        assert UpdateLauncher.consumeResult(game, old, destination).isEmpty();
        assert Files.notExists(source) && UpdateTransaction.sha256(destination).equals(oldSha);
        assert UpdateTransaction.sha256(backup).equals(oldSha);
        assert Files.readString(dir.resolve(LOG)).contains("backup-" + oldSha + ".bak");

        // A successful swap, including one where the helper died just before reporting success.
        Files.copy(candidate, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        for (Status status : new Status[]{Status.PENDING, Status.INSTALLED}) {
            job.save(status, null);
            Path path = dir.resolve(status == Status.PENDING ? PENDING : RESULT);
            Properties p = properties(path);
            assert "2".equals(p.getProperty("format")) && stale.equals(p.getProperty("target"));
            assert wanted.equals(p.getProperty("destination"));
            assert UpdateLauncher.consumeResult(game, old, source).isEmpty() && Files.exists(path)
                    : "A quick restart must not dereference the removed origin";
            String outcome = UpdateLauncher.consumeResult(game, next, destination).orElseThrow();
            if (status == Status.PENDING) {
                assert outcome.contains("Загружена версия") && outcome.contains(LOG) && !outcome.contains("установлено")
                        : "A v2 pending file alone cannot prove there was no failed rollback";
            } else assert outcome.contains("установлено");
            assert UpdateLauncher.consumeResult(game, next, destination).isEmpty();
        }

        // Even valid new bytes do not prove success after rollback started. Both marker
        // types are consumed once; a later job with a different UUID must not be affected.
        for (Status status : new Status[]{Status.PENDING, Status.INSTALLED}) {
            UpdateJob reverting = new UpdateJob(dir, UUID.randomUUID(), stale, old, oldSha, next, newSha, vm, true);
            reverting.save(status, null);
            Path flag = Files.writeString(rollback(dir, reverting.id()), "rollback\n");
            String outcome = UpdateLauncher.consumeResult(game, next, destination).orElseThrow();
            assert outcome.contains(LOG) && !outcome.contains("установлено") && !outcome.contains("Загружена версия");
            assert UpdateLauncher.consumeResult(game, next, destination).isEmpty();
            assert Files.exists(flag) && UpdateTransaction.sha256(backup).equals(oldSha);
            assert UpdateTransaction.sha256(destination).equals(newSha);
        }

        // A replaced .part is no longer ours to remove; a stale owner must not let prune delete it.
        UpdateJob replaced = new UpdateJob(dir, UUID.randomUUID(), stale, old, oldSha, next, newSha, vm, true);
        Files.writeString(owner(dir, replaced.id()), "999999999:1");
        Files.writeString(replaced.staged(), "foreign data");
        replaced.finish(Status.FAILED);
        assert Files.readString(replaced.staged()).equals("foreign data");
        assert UpdateLauncher.consumeResult(game, next, destination).orElseThrow().contains(LOG);
        assert UpdateLauncher.consumeResult(game, next, destination).isEmpty();
        assert Files.readString(replaced.staged()).equals("foreign data") && Files.notExists(owner(dir, replaced.id()));
        job.save(Status.INSTALLED, null);
        assert UpdateLauncher.consumeResult(game, next, candidate).orElseThrow().contains(LOG)
                : "Identical bytes loaded from a different profile";
        job.save(Status.INSTALLED, null);
        Files.setLastModifiedTime(dir.resolve(RESULT), FileTime.fromMillis(vm.started() - 2000));
        assert UpdateLauncher.consumeResult(game, old, source).orElseThrow().contains(LOG)
                : "A later launch with the wrong metadata must not report success";
        Path duplicate = Files.copy(destination, source);
        job.save(Status.INSTALLED, null);
        assert UpdateLauncher.consumeResult(game, next, destination).orElseThrow().contains(LOG)
                : "A second active mod is not a successful migration";
        assert UpdateTransaction.sha256(duplicate).equals(newSha);
        Files.delete(destination);
        job.save(Status.INSTALLED, null);
        assert UpdateLauncher.consumeResult(game, next, source).orElseThrow().contains(LOG)
                : "New bytes under the old name do not confirm a v2 installation";

        // Old helper leaves updated bytes at stale name; pending and result are accepted once.
        for (Status status : new Status[]{Status.PENDING, Status.INSTALLED}) {
            legacy.save(status, null);
            Properties p = properties(dir.resolve(status == Status.PENDING ? PENDING : RESULT));
            assert !p.containsKey("format") && !p.containsKey("destination");
            assert UpdateLauncher.consumeResult(game, next, source).orElseThrow().contains("установлено");
            assert UpdateLauncher.consumeResult(game, next, source).isEmpty();
            assert Files.exists(source) && Files.notExists(destination);
        }
        Files.move(source, destination);
        rejectedMarker(job, "format", null);
        rejectedMarker(job, "format", "3");
        rejectedMarker(job, "destination", null);
        rejectedMarker(job, "destination", stale);
        rejectedMarker(job, "destination", "../foreign.jar");
        String log = Files.readString(dir.resolve(LOG));
        assert log.contains(stale) && log.contains(wanted) && !log.contains(game.toString());
        assert UpdateTransaction.sha256(destination).equals(newSha) && Files.notExists(source);

        Path wrong = fixture(game, wanted, "othermod", next);
        UpdateJob wrongId = new UpdateJob(dir, UUID.randomUUID(), stale, old, oldSha, next,
                UpdateTransaction.sha256(wrong), vm, true);
        wrongId.save(Status.INSTALLED, null);
        assert UpdateLauncher.consumeResult(game, next, destination).orElseThrow().contains(LOG)
                : "Matching version and hash with wrong mod id";
        System.out.println("UpdateHandoffCheck: 1.0.91 filename / 1.0.95 bytes -> 1.0.96; v1/v2, simulated states "
                + "before/after rename and swap, early startup, origin, duplicate, id, rollback intent, stage "
                + "substitution, malformed markers passed");
    }

    public static void main(String[] args) throws Exception {
        Path parent = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
        Path game = Files.createTempDirectory(parent, "cheatclient-handoff-");
        try {
            Path jar = fixture(game);
            String sha = UpdateTransaction.sha256(jar);
            Path dir = directory(game, true);
            Path other = Files.writeString(dir.resolve("stage-" + UUID.randomUUID() + ".part"), "not owned");
            corrupt(game, dir, jar, PENDING);
            corrupt(game, dir, jar, RESULT);
            briefContention(game, dir, jar, sha);
            restart(game, dir, jar, sha);
            renamed(game.resolve("Профиль с пробелами и кириллицей"));
            assert Files.readString(other).equals("not owned");
            assert UpdateTransaction.sha256(jar).equals(sha);
            System.out.println("UpdateHandoffCheck: marker recovery, lock handoff, rapid restart and confirmation passed");
        } finally {
            if (!game.toRealPath().getParent().equals(parent) || !game.getFileName().toString().startsWith("cheatclient-handoff-"))
                throw new IOException("Unexpected temporary profile path");
            try (var files = Files.walk(game)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
