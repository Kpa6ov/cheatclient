package com.he.cheatclient.util.update;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

public final class UpdateTransactionCheck {
    private static final String OLD = "1.0.92";
    private static final String NEXT = "1.0.103";
    private static final String TARGET = "Имя 1.0.1 ! & (50%) [safe].jar";
    private static final String CURRENT = "1.0.95";
    private static final String UPDATE = "1.0.96";
    private static final String STALE_NAME = "cheatclient-1.0.91.jar";
    private static final String NEW_NAME = "cheatclient-1.0.96.jar";
    private static final String CLASS = "com/he/cheatclient/CheatClient.class";

    private UpdateTransactionCheck() {}

    private static String metadata(String version) {
        return "{\"schemaVersion\":1,\"id\":\"cheatclient\",\"version\":\"" + version + "\","
                + "\"description\":\"A \\\"test\\\" & пример\",\"entrypoints\":{\"client\":[\"com.he.cheatclient.CheatClient\"]},"
                + "\"custom\":[false, true, null, -1.5e+4, {\"id\":\"other\"}]}";
    }

    private static byte[] jar(String json, boolean withClient) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes)) {
            JarEntry entry = new JarEntry("fabric.mod.json");
            entry.setTime(0);
            out.putNextEntry(entry);
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            if (withClient) {
                entry = new JarEntry(CLASS);
                entry.setTime(0);
                out.putNextEntry(entry);
                try (var in = UpdateTransactionCheck.class.getResourceAsStream("/" + CLASS)) {
                    if (in == null) throw new IOException("Missing compiled client fixture");
                    in.transferTo(out);
                }
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @FunctionalInterface
    private interface Operation {
        void run() throws Exception;
    }

    private static void reject(String name, Operation operation) throws Exception {
        try {
            operation.run();
        } catch (IOException expected) {
            System.out.println("Reject " + name + ": " + (expected instanceof java.nio.file.FileSystemException
                    ? UpdateTransaction.reason(expected) : expected.getMessage()));
            return;
        }
        throw new AssertionError("Unexpected success: " + name);
    }

    private static void malformed(Path game) throws Exception {
        Path file = game.resolve("candidate.part");
        String json = metadata(NEXT);
        for (String invalid : new String[] {
                json.replace("\"cheatclient\"", "\"other\""),
                json.replace(NEXT, OLD),
                json.replace("\"id\":\"cheatclient\"", "\"id\":\"other\",\"i\\u0064\":\"cheatclient\""),
                json.replace("\"id\":\"cheatclient\",", ""),
                json.replace("\"schemaVersion\":1", "\"schemaVersion\":100"),
                json.replace("\"schemaVersion\":1", "\"schemaVersion\":\"1\""),
                json.replace("false", "invalid"),
                json + "x"
        }) {
            byte[] data = jar(invalid, true);
            Files.write(file, data);
            reject("metadata", () -> UpdateTransaction.verifyJar(file, "cheatclient", NEXT, hash(data)));
        }
        byte[] empty = jar(json, false);
        Files.write(file, empty);
        reject("missing client", () -> UpdateTransaction.verifyJar(file, "cheatclient", NEXT, hash(empty)));
        byte[] data = jar(json, true);
        Files.write(file, data);
        reject("empty digest", () -> UpdateTransaction.verifyJar(file, "cheatclient", NEXT, ""));
        reject("wrong digest", () -> UpdateTransaction.verifyJar(file, "cheatclient", NEXT, "0".repeat(64)));
        // Damage a central directory CRC, then supply the hash of the damaged archive itself.
        for (int i = data.length - 46; i >= 0; i--) {
            if (data[i] == 80 && data[i + 1] == 75 && data[i + 2] == 1 && data[i + 3] == 2) {
                data[i + 16] ^= 1;
                break;
            }
        }
        Files.write(file, data);
        reject("corrupt central CRC", () -> UpdateTransaction.verifyJar(file, "cheatclient", NEXT, hash(data)));
    }

    private static void exercise(Path game) throws Exception {
        byte[] old = jar(metadata(OLD), true);
        byte[] next = jar(metadata(NEXT), true);
        String oldSha = hash(old);
        String newSha = hash(next);
        Path mods = Files.createDirectories(game.resolve("mods"));
        Path work = Files.createDirectories(game.resolve(".cheatclient-update"));
        Path target = Files.write(mods.resolve(TARGET), old);
        Path foreign = Files.write(mods.resolve("unrelated.jar"), new byte[]{1, 2, 3});
        Path stage = Files.write(work.resolve("stage-" + UUID.randomUUID() + ".part"), next);
        Path backup = UpdateTransaction.backupPath(game, oldSha);

        malformed(game);
        reject("foreign profile", () -> UpdateTransaction.checkTarget(game.getParent(), target));
        reject("foreign target", () -> UpdateTransaction.install(game, foreign, stage, OLD, oldSha, NEXT, newSha));
        reject("unowned stage", () -> UpdateTransaction.install(game, target, foreign, OLD, oldSha, NEXT, newSha));
        reject("tampered prepared JAR", () -> UpdateTransaction.install(game, target, stage, OLD, oldSha, NEXT, newSha,
                step -> {
                    if (step.equals("backup")) Files.write(stage, old);
                }));
        assert UpdateTransaction.installed(game, target, OLD, oldSha);
        assert !backup.startsWith(mods) && UpdateTransaction.sha256(backup).equals(oldSha);
        Files.write(stage, next);
        byte[] different = jar(metadata("1.0.200"), true);
        reject("external replacement", () -> UpdateTransaction.install(game, target, stage, OLD, oldSha, NEXT, newSha,
                step -> {
                    if (step.equals("backup")) Files.write(target, different);
                }));
        assert UpdateTransaction.sha256(target).equals(hash(different));
        Files.write(target, old);
        reject("post-swap check", () -> UpdateTransaction.install(game, target, stage, OLD, oldSha, NEXT, newSha,
                step -> {
                    if (step.equals("swapped")) {
                        assert UpdateTransaction.sha256(target).equals(newSha);
                        throw new IOException("Injected post-swap verification failure");
                    }
                }));
        assert UpdateTransaction.installed(game, target, OLD, oldSha);
        assert UpdateTransaction.sha256(backup).equals(oldSha);
        System.out.println("Rollback verified old=" + oldSha + " backup=" + UpdateTransaction.sha256(backup));

        Files.write(stage, next);
        // Stop only our own fixture VM. No shutdown hook, finally or code after the checkpoint can help.
        copyFixture(game, UpdateTransactionCheck.class);
        copyFixture(game, UpdateTransaction.class);
        for (String point : new String[]{"backup", "swapped"}) {
            interrupt(game, stage, point, oldSha, newSha);
            boolean changed = point.equals("swapped");
            assert UpdateTransaction.installed(game, target, NEXT, newSha) == changed;
            assert UpdateTransaction.installed(game, target, OLD, oldSha) != changed;
            assert Files.exists(stage) != changed;
            assert UpdateTransaction.sha256(backup).equals(oldSha);
            System.out.println("Fresh read after halt at " + point + ": target=" + UpdateTransaction.sha256(target));
        }
        Files.write(stage, next);
        reject("replay", () -> UpdateTransaction.install(game, target, stage, OLD, oldSha, NEXT, newSha));
        Files.write(stage, old);
        reject("downgrade", () -> UpdateTransaction.install(game, target, stage, NEXT, newSha, OLD, oldSha));
        assert UpdateTransaction.sha256(target).equals(newSha);
        Files.write(stage, next);
        Files.write(target, old);
        UpdateTransaction.install(game, target, stage, OLD, oldSha, NEXT, newSha);
        assert UpdateTransaction.installed(game, target, NEXT, newSha);
        assert !Files.exists(stage) && Files.readAllBytes(foreign).length == 3;
        try (var all = Files.list(mods)) {
            assert all.count() == 2;
        }
        try (var all = Files.list(work)) {
            assert all.count() == 1;
        }
        System.out.println("Success with mismatched filename, no duplicate JAR or pending copy; new=" + newSha);
    }

    private static void copyFixture(Path dir, Class<?> type) throws IOException {
        String resource = type.getName().replace('.', '/') + ".class";
        Path copy = dir.resolve("fixture").resolve(resource);
        Files.createDirectories(copy.getParent());
        try (var in = type.getResourceAsStream("/" + resource)) {
            if (in == null) throw new IOException("Missing class " + resource);
            Files.copy(in, copy);
        }
        for (Class<?> nested : type.getDeclaredClasses()) copyFixture(dir, nested);
    }

    private record Plan(String scenario, Path game, Path original, Path destination, Path stage, Path backup,
                        String oldSha, String newSha, String peerSha) {
        void install(UpdateTransaction.Checkpoint checkpoint) throws IOException {
            UpdateTransaction.install(game, original, destination, stage, CURRENT, oldSha, UPDATE, newSha, checkpoint);
        }

        Path rollback() {
            return UpdateJob.rollback(stage.getParent(), UUID.fromString(stage.getFileName().toString().substring(6, 42)));
        }

        void expect(String code, UpdateTransaction.Checkpoint checkpoint) throws Exception {
            try {
                install(checkpoint);
                throw new AssertionError("Unexpected success: " + game.getFileName());
            } catch (IOException failure) {
                assert UpdateTransaction.reason(failure).equals(code) : failure;
                System.out.println(scenario + ": " + code);
            }
        }

        void unchangedPeers() throws IOException {
            Path mods = original.getParent();
            assert UpdateTransaction.sha256(mods.resolve("retired.jar.disabled")).equals(oldSha);
            assert UpdateTransaction.sha256(mods.resolve("peer.jar")).equals(peerSha);
        }

        void only(Path expected, boolean updated) throws IOException {
            unchangedPeers();
            try (var files = Files.list(original.getParent())) {
                var active = files.map(file -> file.getFileName().toString())
                        .filter(name -> !name.equals("peer.jar") && !name.endsWith(".disabled")).toList();
                assert active.size() == 1 && active.getFirst().equals(expected.getFileName().toString()) : active;
            }
            assert UpdateTransaction.installed(game, expected, updated ? UPDATE : CURRENT, updated ? newSha : oldSha);
            assert UpdateTransaction.sha256(backup).equals(oldSha);
            System.out.printf("Verified %s: %s sha256=%s backup=%s%n",
                    scenario, expected.getFileName(),
                    UpdateTransaction.sha256(expected), UpdateTransaction.sha256(backup));
        }
    }

    private static Plan plan(Path root, String scenario, String originalName) throws Exception {
        Path game = Files.createDirectory(root.resolve("Игры + тест " + scenario));
        Path mods = Files.createDirectory(game.resolve("mods"));
        Path work = Files.createDirectory(game.resolve(".cheatclient-update"));
        byte[] old = jar(metadata(CURRENT), true);
        byte[] next = jar(metadata(UPDATE), true);
        Path installed = Files.write(mods.resolve(originalName), old);
        Files.write(mods.resolve("retired.jar.disabled"), old);
        // Fabric accepts unrelated custom/description duplicates; a nested id must not match.
        byte[] peer = jar("{\"schemaVersion\":0,\"id\":\"anothermod\",\"version\":\"foo+dev\","
                + "\"name\":\"A\",\"name\":\"B\",\"custom\":{\"id\":\"cheatclient\",\"x\":1,\"x\":2}}", false);
        Files.write(mods.resolve("peer.jar"), peer);
        Path stage = Files.write(work.resolve("stage-" + UUID.randomUUID() + ".part"), next);
        return new Plan(scenario, game, installed, mods.resolve(NEW_NAME), stage,
                UpdateTransaction.backupPath(game, hash(old)), hash(old), hash(next), hash(peer));
    }

    private static void rename(Path root) throws Exception {
        for (String name : new String[]{STALE_NAME, "cheatclient-1.0.95.jar", NEW_NAME, "CHEATCLIENT-1.0.96.JAR"}) {
            Plan success = plan(root, "success-" + (name.startsWith("C") ? "capital" : name), name);
            assert UpdateTransaction.destination(success.original, UPDATE).toString().equals(success.destination.toString());
            success.install(step -> {});
            success.only(success.destination, true);
            assert Files.notExists(success.stage);
            reject("renamed replay", () -> success.install(step -> {}));
        }
        reject("untrusted filename", () -> UpdateTransaction.destination(root, "../../elsewhere"));
        Plan alias = plan(root, "comparison", STALE_NAME);
        reject("wrong destination", () -> UpdateTransaction.install(alias.game, alias.original,
                alias.original.resolveSibling("unknown.jar"), alias.stage, CURRENT, alias.oldSha, UPDATE, alias.newSha));
        assert Files.notExists(alias.backup);
        Files.writeString(alias.rollback(), "do not replace");
        alias.expect("unsafe-target", step -> {});
        assert Files.readString(alias.rollback()).equals("do not replace") && Files.notExists(alias.backup);
        for (String name : new String[]{"preexisting", "case variant", "after backup"}) {
            Plan conflict = plan(root, name, STALE_NAME);
            Path foreign = name.equals("case variant") ? conflict.original.resolveSibling("CHEATCLIENT-1.0.96.JAR")
                    : conflict.destination;
            if (!name.equals("after backup")) Files.writeString(foreign, "preserve");
            conflict.expect("destination-conflict", step -> {
                if (step.equals("backup")) Files.writeString(foreign, "preserve");
            });
            assert Files.readString(foreign).equals("preserve");
            assert UpdateTransaction.sha256(conflict.original).equals(conflict.oldSha);
            conflict.unchangedPeers();
        }
        Plan duplicate = plan(root, "arbitrary name", STALE_NAME);
        Path copy = duplicate.original.resolveSibling("второй экземпляр.JAR");
        Files.write(copy, jar("{\"schemaVersion\":0,\"i\\u0064\":\"cheatclient\",\"version\":\"dev\"}", false));
        String copySha = UpdateTransaction.sha256(copy);
        duplicate.expect("duplicate-mod", step -> {});
        assert UpdateTransaction.sha256(duplicate.original).equals(duplicate.oldSha);
        assert UpdateTransaction.sha256(copy).equals(copySha);
        assert Files.notExists(duplicate.backup);
        for (String failureAt : new String[]{"renamed", "swapped", "same-name swapped", "case-only swapped"}) {
            String original = failureAt.startsWith("same") ? NEW_NAME :
                    failureAt.startsWith("case") ? "CHEATCLIENT-1.0.96.JAR" : STALE_NAME;
            Plan failed = plan(root, "rollback-" + failureAt, original);
            failed.expect("rollback-restored", step -> {
                if (failureAt.endsWith(step)) throw new IOException("Injected fault");
            });
            failed.only(failed.original, false);
            assert Files.readString(failed.rollback()).equals("rollback\n");
        }
        Plan blocked = plan(root, "occupied during rollback", STALE_NAME);
        blocked.expect("rollback-manual", step -> {
            if (step.equals("swapped")) {
                Files.writeString(blocked.original, "do not replace");
                throw new IOException("Forced post-swap failure");
            }
        });
        assert Files.readString(blocked.original).equals("do not replace");
        assert UpdateTransaction.sha256(blocked.destination).equals(blocked.oldSha);
        assert UpdateTransaction.sha256(blocked.backup).equals(blocked.oldSha);
        Plan replacement = plan(root, "external replacement", STALE_NAME);
        replacement.expect("rollback-manual", step -> {
            if (step.equals("renamed")) Files.writeString(replacement.destination, "other file");
        });
        assert Files.readString(replacement.destination).equals("other file");
        assert UpdateTransaction.sha256(replacement.backup).equals(replacement.oldSha);
        assert Files.notExists(replacement.original);

        Plan linked = plan(root, "hard link after rename", STALE_NAME);
        try {
            Files.createLink(root.resolve("hardlink-capability"), linked.original);
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException unsupported) {
            System.out.println("Hard-link fixture unavailable on this volume");
            return;
        }
        linked.expect("rollback-manual", step -> {
            if (step.equals("renamed")) Files.createLink(linked.original, linked.destination);
        });
        // A newly occupied name is never ours to remove. A no-op move is not a successful rollback.
        assert Files.isSameFile(linked.original, linked.destination);
        assert UpdateTransaction.sha256(linked.original).equals(linked.oldSha);
        assert UpdateTransaction.sha256(linked.backup).equals(linked.oldSha);
    }

    private static void crashRename(Path root) throws Exception {
        for (String point : new String[]{"backup", "renamed", "swapped", "rollback", "restored"}) {
            Plan p = plan(root, "halt-" + point, STALE_NAME);
            copyFixture(p.game, UpdateTransactionCheck.class);
            copyFixture(p.game, UpdateTransaction.class);
            copyFixture(p.game, UpdateJob.class);
            interrupt(p.game, p.stage, "rename-" + point, p.oldSha, p.newSha);
            p.only(point.equals("backup") ? p.original : p.destination,
                    point.equals("swapped") || point.equals("rollback"));
            if (point.equals("rollback") || point.equals("restored")) {
                assert Files.readString(p.rollback()).equals("rollback\n");
            } else assert Files.notExists(p.rollback());
        }
    }

    private static void interrupt(Path game, Path stage, String point, String oldSha, String newSha) throws Exception {
        String exe = File.separatorChar == '\\' ? "javaw.exe" : "java";
        // javaw.exe may decode absolute arguments with the Windows ANSI code page. Keep them ASCII.
        Process child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", exe).toString(),
                "-ea", "-cp", "fixture", UpdateTransactionCheck.class.getName(), point, stage.getFileName().toString(),
                oldSha, newSha).directory(game.toFile()).redirectErrorStream(true)
                .redirectOutput(game.resolve("child.log").toFile()).start();
        if (!child.waitFor(20, TimeUnit.SECONDS) || child.exitValue() != 42) {
            throw new AssertionError("Interrupted fixture failed at " + point + ": " + new String(Files.readAllBytes(game.resolve("child.log")), StandardCharsets.UTF_8));
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 4) {
            Path game = Path.of("").toAbsolutePath().normalize();
            if (!game.getParent().getFileName().toString().startsWith("cheatclient-transaction-")) {
                throw new AssertionError("Not an isolated transaction fixture");
            }
            Path stage = game.resolve(".cheatclient-update").resolve(args[1]);
            if (args[0].startsWith("rename-")) {
                Path original = game.resolve("mods").resolve(STALE_NAME);
                String stop = args[0].substring("rename-".length());
                UpdateTransaction.install(game, original, original.resolveSibling(NEW_NAME), stage, CURRENT, args[2],
                        UPDATE, args[3], step -> {
                            if (step.equals(stop)) Runtime.getRuntime().halt(42);
                            if (step.equals("swapped") && (stop.equals("rollback") || stop.equals("restored")))
                                throw new IOException("Exercise recovery");
                        });
                throw new AssertionError("Rename checkpoint not reached");
            }
            UpdateTransaction.install(game, game.resolve("mods").resolve(TARGET), stage, OLD, args[2],
                    NEXT, args[3], step -> {
                        if (step.equals(args[0])) Runtime.getRuntime().halt(42);
                    });
            throw new AssertionError("Checkpoint not reached");
        }
        if (!UpdateTransactionCheck.class.desiredAssertionStatus()) throw new AssertionError("Run with -ea");
        Path root = Files.createTempDirectory("cheatclient-transaction-").toAbsolutePath().normalize();
        try {
            exercise(root.resolve("Игры & [A+B] %q% ! (π)"));
            rename(root);
            crashRename(root);
            System.out.println("UpdateTransactionCheck passed");
        } finally {
            try (var all = Files.walk(root)) {
                for (Path file : all.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }
}
