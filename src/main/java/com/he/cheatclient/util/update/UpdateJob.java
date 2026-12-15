package com.he.cheatclient.util.update;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StreamCorruptedException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Properties;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.*;

/** Profile-local bookkeeping. Status files can describe a result but can never initiate an install. */
record UpdateJob(Path dir, UUID id, String target, String oldVersion, String oldSha,
                 String newVersion, String newSha, Owner parent) {
    static final String DIRECTORY = ".cheatclient-update";
    static final String PENDING = "pending.properties";
    static final String RESULT = "result.properties";
    static final String LOG = "update.log";
    enum Status { PENDING, INSTALLED, FAILED }
    record State(UpdateJob job, Status status, Owner helper) {}

    /** A Windows PID alone can identify an unrelated process after a quick restart. */
    record Owner(long pid, long started) {
        static Owner of(ProcessHandle handle) throws IOException {
            return new Owner(handle.pid(), handle.info().startInstant()
                    .orElseThrow(() -> new IOException("Cannot identify JVM")).toEpochMilli());
        }

        static Owner parse(String raw) {
            String[] parts = raw.split(":", -1);
            if (parts.length != 2) throw new IllegalArgumentException("Invalid process identity");
            Owner owner = new Owner(Long.parseLong(parts[0]), Long.parseLong(parts[1]));
            if (owner.pid <= 0 || owner.started <= 0) throw new IllegalArgumentException("Invalid process");
            return owner;
        }

        String encoded() { return pid + ":" + started; }

        boolean alive() {
            return ProcessHandle.of(pid).filter(ProcessHandle::isAlive)
                    .map(p -> p.info().startInstant().map(i -> i.toEpochMilli() == started).orElse(true))
                    .orElse(false);
        }
    }

    UpdateJob {
        if (target.isBlank() || target.contains("/") || target.contains("\\") || target.contains(":")
                || !target.toLowerCase(java.util.Locale.ROOT).endsWith(".jar")
                || target.chars().anyMatch(Character::isISOControl)
                || !oldVersion.matches("[0-9]{1,9}(\\.[0-9]{1,9}){1,5}")
                || !newVersion.matches("[0-9]{1,9}(\\.[0-9]{1,9}){1,5}")
                || !oldSha.matches("[a-fA-F0-9]{64}") || !newSha.matches("[a-fA-F0-9]{64}")) {
            throw new IllegalArgumentException("Invalid update descriptor");
        }
    }

    Path game() { return dir.getParent(); }
    Path installed() { return game().resolve("mods").resolve(target); }
    Path staged() { return dir.resolve("stage-" + id + ".part"); }
    Path helper() { return dir.resolve("helper-" + id + ".jar"); }
    static Path owner(Path dir, UUID id) { return dir.resolve("stage-" + id + ".owner"); }

    // Bind the child's arguments to the originating JVM's immutable job, not just a writable file.
    String proof() {
        String data = String.join("\n", dir.toString(), id.toString(), target, oldVersion,
                oldSha, newVersion, newSha, parent.encoded());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static Path directory(Path game, boolean create) throws IOException {
        Path dir = game.toRealPath().resolve(DIRECTORY);
        if (create && Files.notExists(dir, NOFOLLOW_LINKS)) {
            try {
                Files.createDirectory(dir);
            } catch (java.nio.file.FileAlreadyExistsException race) {
                // Another instance may have created it. Check it as strictly as an existing directory.
            }
        }
        BasicFileAttributes attrs = Files.readAttributes(dir, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!attrs.isDirectory() || attrs.isOther() || attrs.isSymbolicLink() || !dir.toRealPath().equals(dir))
            throw new IOException("Unsafe update directory");
        return dir;
    }

    // The persistent file is not a sentinel: the OS releases its lock even on a crash.
    static FileChannel tryLock(Path dir) throws IOException {
        FileChannel channel = FileChannel.open(dir.resolve("update.lock"), CREATE, WRITE, NOFOLLOW_LINKS);
        try {
            if (channel.tryLock() != null) return channel;
        } catch (OverlappingFileLockException busy) {
            // Another thread in this JVM already holds the lock.
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
        channel.close();
        return null;
    }

    static void log(Path dir, String message) {
        try {
            String line = Instant.now() + " " + message.replace('\r', ' ').replace('\n', ' ') + "\n";
            Files.writeString(dir.resolve(LOG), line, CREATE, APPEND, NOFOLLOW_LINKS);
        } catch (IOException | RuntimeException ignored) {
            // Nothing about logging can turn a committed update into a rollback.
        }
    }

    void save(Status status, Owner helper) throws IOException {
        Properties p = new Properties();
        p.setProperty("id", id.toString());
        p.setProperty("target", target);
        p.setProperty("oldVersion", oldVersion);
        p.setProperty("oldSha", oldSha);
        p.setProperty("newVersion", newVersion);
        p.setProperty("newSha", newSha);
        p.setProperty("parent", parent.encoded());
        p.setProperty("status", status.name());
        if (helper != null) p.setProperty("helper", helper.encoded());
        Path tmp = Files.createTempFile(dir, "status-", ".tmp");
        try {
            try (FileChannel out = FileChannel.open(tmp, WRITE, NOFOLLOW_LINKS)) {
                p.store(java.nio.channels.Channels.newOutputStream(out), "cheatclient updater");
                out.force(true);
            }
            Files.move(tmp, dir.resolve(status == Status.PENDING ? PENDING : RESULT), ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static State read(Path dir, String name) throws IOException {
        byte[] bytes;
        try (var in = Files.newInputStream(dir.resolve(name), NOFOLLOW_LINKS)) {
            bytes = in.readNBytes(16_385);
        }
        if (bytes.length > 16_384) throw new StreamCorruptedException("Oversized update status");
        try {
            Properties p = new Properties();
            p.load(new ByteArrayInputStream(bytes));
            var job = new UpdateJob(dir, UUID.fromString(p.getProperty("id")), p.getProperty("target"),
                    p.getProperty("oldVersion"), p.getProperty("oldSha"), p.getProperty("newVersion"),
                    p.getProperty("newSha"), Owner.parse(p.getProperty("parent")));
            Status status = Status.valueOf(p.getProperty("status"));
            if ((status == Status.PENDING) != name.equals(PENDING))
                throw new StreamCorruptedException("Inconsistent status");
            return new State(job, status, p.containsKey("helper") ? Owner.parse(p.getProperty("helper")) : null);
        } catch (IllegalArgumentException | NullPointerException malformed) {
            throw new StreamCorruptedException("Invalid update status");
        }
    }

    void finish(Status status) throws IOException {
        save(status, null);
        Files.deleteIfExists(dir.resolve(PENDING));
        if (status == Status.FAILED) Files.deleteIfExists(staged());
    }
}
