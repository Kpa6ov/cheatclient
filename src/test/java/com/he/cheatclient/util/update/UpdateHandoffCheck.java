package com.he.cheatclient.util.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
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
        Path jar = Files.createDirectories(game.resolve("mods")).resolve("Мой мод & #; π (77).jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            zip.putNextEntry(new ZipEntry("fabric.mod.json"));
            zip.write(("{\"schemaVersion\":1,\"id\":\"cheatclient\",\"version\":\"" + NEXT + "\"}")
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
