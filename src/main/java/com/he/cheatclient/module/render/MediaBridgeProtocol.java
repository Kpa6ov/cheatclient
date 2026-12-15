package com.he.cheatclient.module.render;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

/** Per-helper mailbox. No Windows, Minecraft or audio dependencies. */
final class MediaBridgeProtocol {
    static final int QUEUE_LIMIT = 16;
    static final long COMMAND_TIMEOUT_MS = 5000L;
    private static final Pattern SHA = Pattern.compile("[0-9A-Fa-f]{64}");
    private static final Pattern OWN_FILE = Pattern.compile(
            "media\\.ps1|(?:media\\.txt|media-cover\\.png)(?:\\.tmp)?|[0-9]{16}\\.cmd(?:\\.tmp)?");

    private final Path directory;
    private long sequence;

    MediaBridgeProtocol(Path directory) {
        this.directory = directory;
    }

    Path scriptFile() { return directory.resolve("media.ps1"); }
    Path stateFile() { return directory.resolve("media.txt"); }
    Path coverFile() { return directory.resolve("media-cover.png"); }

    /** Source and track are monotonic within a helper run. A negative ack is a refused seek. */
    record Sample(String title, String artist, String status, double position, double duration,
                  long track, String sha, long seekAck, long source) {
        boolean sameTrack(Sample other) {
            return other != null && source == other.source && track == other.track
                    && title.equals(other.title) && artist.equals(other.artist);
        }

        boolean awaiting(long request) {
            return request > 0 && Math.abs(seekAck) < request;
        }

        boolean refused(long request, long elapsedMs) {
            return request > 0 && (seekAck == -request
                    || (awaiting(request) && elapsedMs >= COMMAND_TIMEOUT_MS));
        }
    }

    /** The helper atomically replaces complete UTF-8 snapshots, including a literal "none\n". */
    Sample read() throws IOException {
        String text = Files.readString(stateFile(), StandardCharsets.UTF_8);
        if (text.equals("none\n")) return null;
        String[] f = text.split("\n", -1);
        if (f.length != 9 || f[0].isBlank() || !(f[2].equals("playing") || f[2].equals("paused"))
                || (!f[6].isEmpty() && !SHA.matcher(f[6]).matches())) {
            throw new IOException("Incomplete media sample");
        }
        try {
            double pos = Double.parseDouble(f[3]), duration = Double.parseDouble(f[4]);
            long track = Long.parseLong(f[5]), source = Long.parseLong(f[8]);
            if (source < 1 || track < 1 || !Double.isFinite(pos) || !Double.isFinite(duration)
                    || duration < 0) throw new IOException("Invalid media timeline or generation");
            return new Sample(f[0], f[1], f[2], Math.clamp(pos, 0, duration), duration,
                    track, f[6], Long.parseLong(f[7]), source);
        } catch (NumberFormatException e) {
            throw new IOException("Invalid media sample", e);
        }
    }

    /** Check exactly the bytes to be decoded. File stamps cannot establish cover ownership. */
    byte[] confirmedCover(String sha) throws IOException {
        if (sha.isEmpty()) return null;
        byte[] bytes = Files.readAllBytes(coverFile());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest).equalsIgnoreCase(sha) ? bytes : null;
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Single writer (client thread), single reader (helper). Never overwrite a pending click. */
    long enqueue(long source, long track, String action) throws IOException {
        if (source <= 0 || track <= 0) return 0;
        try (var queue = Files.newDirectoryStream(directory, "*.cmd")) {
            int count = 0;
            for (Path ignored : queue) if (++count >= QUEUE_LIMIT) return 0;
        }
        long id = ++sequence;
        String name = String.format(Locale.ROOT, "%016d.cmd", id);
        Path staging = directory.resolve(name + ".tmp");
        try {
            Files.writeString(staging, source + " " + track + " " + action, StandardCharsets.US_ASCII);
            Files.move(staging, directory.resolve(name), StandardCopyOption.ATOMIC_MOVE);
            return id;
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    /** Only our own protocol files, only after the process has terminated. */
    void close() {
        try {
            try (var files = Files.newDirectoryStream(directory)) {
                for (Path file : files) {
                    if (OWN_FILE.matcher(file.getFileName().toString()).matches()) Files.deleteIfExists(file);
                }
            }
            Files.deleteIfExists(directory);
        } catch (IOException ignored) {
            // A locked file must not prevent client shutdown.
        }
    }
}
