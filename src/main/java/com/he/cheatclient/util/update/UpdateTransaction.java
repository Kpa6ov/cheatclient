package com.he.cheatclient.util.update;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.READ;
import static java.nio.file.StandardOpenOption.WRITE;

/** Shared by the game and the stand-alone installer. No game classes, downloader or class loading from the candidate. */
public final class UpdateTransaction {
    private static final String MOD = "cheatclient";
    private static final String DIRECTORY = ".cheatclient-update";
    private static final String METADATA = "fabric.mod.json";
    private static final String ENTRY = "com/he/cheatclient/CheatClient.class";
    private static final long MAX_JAR = 64L << 20;
    private static final long MAX_EXPANDED = 256L << 20;
    private static final int MAX_METADATA = 256 << 10;
    private static final Pattern SHA = Pattern.compile("[0-9a-fA-F]{64}");
    private static final Pattern VERSION = Pattern.compile("[0-9]{1,9}(?:\\.[0-9]{1,9}){1,5}");
    private static final Pattern STAGE = Pattern.compile("stage-[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}\\.part");

    private UpdateTransaction() {}

    private static void require(boolean valid, String reason) throws IOException {
        if (!valid) throw new IOException(reason);
    }

    private static void directory(Path path) throws IOException {
        BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        // A Windows junction can be both a directory and an "other" reparse point.
        require(a.isDirectory() && !a.isOther() && !a.isSymbolicLink(), "Unsafe update directory");
    }

    private static void regular(Path path) throws IOException {
        BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        require(a.isRegularFile() && !a.isOther() && !a.isSymbolicLink(), "Unsafe update file");
        require(a.size() > 0 && a.size() <= MAX_JAR, "Invalid JAR size");
    }

    public static void checkTarget(Path gameDir, Path installed) throws IOException {
        Path game = gameDir.toAbsolutePath().normalize();
        Path jar = installed.toAbsolutePath().normalize();
        Path mods = game.resolve("mods");
        require(mods.equals(jar.getParent()) && jar.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"),
                "Target is not a direct mod of this profile");
        directory(game);
        directory(mods);
        regular(jar);
    }

    public static Path backupPath(Path gameDir, String oldSha) throws IOException {
        require(oldSha != null && SHA.matcher(oldSha).matches(), "Invalid backup digest");
        return gameDir.toAbsolutePath().normalize().resolve(DIRECTORY)
                .resolve("backup-" + oldSha.toLowerCase(Locale.ROOT) + ".bak");
    }

    public static String sha256(Path path) throws IOException {
        regular(path);
        try (InputStream input = Files.newInputStream(path, READ, NOFOLLOW_LINKS)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32768];
            long size = 0;
            for (int n; (n = input.read(buffer)) != -1;) {
                require((size += n) <= MAX_JAR, "JAR too large");
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** The digest is mandatory. Read every entry, not just the PK header and the JSON. */
    public static void verifyJar(Path path, String modId, String version, String hash) throws IOException {
        require(version != null && VERSION.matcher(version).matches(), "Invalid release version");
        require(hash != null && SHA.matcher(hash).matches() && hash.equalsIgnoreCase(sha256(path)), "JAR SHA-256 mismatch");
        try (ZipFile jar = new ZipFile(path.toFile());
             ZipInputStream stream = new ZipInputStream(Files.newInputStream(path, READ, NOFOLLOW_LINKS))) {
            require(jar.size() > 0 && jar.size() <= 8192, "Invalid archive entry count");
            Set<String> names = new HashSet<>();
            byte[] buffer = new byte[32768];
            long remaining = MAX_EXPANDED;
            for (ZipEntry local; (local = stream.getNextEntry()) != null;) {
                String name = local.getName();
                ZipEntry entry = jar.getEntry(name);
                require(entry != null && name.equals(entry.getName()) && names.add(name), "Ambiguous archive entry");
                long size = entry.getSize();
                require(size >= 0 && size <= remaining, "Invalid expanded size");
                remaining -= size;
                boolean metadata = METADATA.equals(name);
                require(!metadata || size <= MAX_METADATA, "Metadata too large");
                // ZipInputStream checks the local header, data descriptor and CRC. Compare the central directory too.
                CRC32 crc = new CRC32();
                ByteArrayOutputStream json = metadata ? new ByteArrayOutputStream() : null;
                long count = 0;
                for (int n; (n = stream.read(buffer)) != -1;) {
                    require((count += n) <= size, "Expanded entry size mismatch");
                    crc.update(buffer, 0, n);
                    if (metadata) json.write(buffer, 0, n);
                }
                require(count == size && crc.getValue() == entry.getCrc()
                        && local.getMethod() == entry.getMethod() && local.getCompressedSize() == entry.getCompressedSize(),
                        "Archive directory mismatch");
                if (metadata) new Metadata(json.toByteArray()).check(modId, version);
                // Open by central offset as the class loader will, catching broken offsets or swapped entries.
                try (InputStream data = jar.getInputStream(entry)) {
                    crc.reset();
                    count = 0;
                    for (int n; (n = data.read(buffer)) != -1;) {
                        require((count += n) <= size, "Invalid central entry size");
                        crc.update(buffer, 0, n);
                    }
                    require(count == size && crc.getValue() == entry.getCrc(), "Archive CRC mismatch");
                }
            }
            require(names.size() == jar.size() && names.contains(METADATA) && names.contains(ENTRY),
                    "Missing client or metadata");
            try (InputStream client = jar.getInputStream(jar.getEntry(ENTRY))) {
                byte[] header = client.readNBytes(8);
                require(header.length == 8 && jar.getEntry(ENTRY).getSize() > 24
                        && ByteBuffer.wrap(header).getInt() == 0xcafebabe, "Invalid client class");
            }
        } catch (IllegalArgumentException corrupt) {
            throw new IOException("Malformed JAR", corrupt);
        }
    }

    /** Classify an interrupted transaction by the actual bytes, never by the launch of the helper. */
    public static boolean installed(Path gameDir, Path installed, String version, String hash) throws IOException {
        try {
            checkTarget(gameDir, installed);
            if (!sha256(installed).equalsIgnoreCase(hash)) return false;
            verifyJar(installed, MOD, version, hash);
            return true;
        } catch (NoSuchFileException absent) {
            return false;
        }
    }

    private static boolean newer(String version, String old) {
        String[] a = version.split("\\.");
        String[] b = old.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int left = i < a.length ? Integer.parseInt(a[i]) : 0;
            int right = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (left != right) return left > right;
        }
        return false;
    }

    public static void install(Path gameDir, Path installed, Path staged, String oldVersion, String oldSha,
                               String newVersion, String newSha) throws IOException {
        install(gameDir, installed, staged, oldVersion, oldSha, newVersion, newSha, step -> {});
    }

    // Package-private seam for crash/failure tests. There are deliberately no environment or JVM fault flags.
    interface Checkpoint {
        void reached(String step) throws IOException;
    }

    /** Caller holds the profile lock. A timeout/retry may repeat only a pre-commit sharing violation. */
    static void install(Path gameDir, Path installed, Path staged, String oldVersion, String oldSha,
                        String newVersion, String newSha, Checkpoint probe) throws IOException {
        Path game = gameDir.toAbsolutePath().normalize();
        Path target = installed.toAbsolutePath().normalize();
        Path source = staged.toAbsolutePath().normalize();
        Path work = game.resolve(DIRECTORY);
        Path backup = backupPath(game, oldSha);
        checkTarget(game, target);
        directory(work);
        require(work.equals(source.getParent()) && STAGE.matcher(source.getFileName().toString()).matches(),
                "Unowned stage");
        verifyJar(target, MOD, oldVersion, oldSha);
        verifyJar(source, MOD, newVersion, newSha);
        require(newer(newVersion, oldVersion), "Not a newer release");

        // A previous attempt can leave a valid copy. Never replace an unrelated file at the backup path.
        if (Files.notExists(backup, NOFOLLOW_LINKS)) {
            copyVerified(work, target, backup, oldVersion, oldSha, null);
        }
        verifyJar(backup, MOD, oldVersion, oldSha);
        require(!Files.isSameFile(backup, target), "Backup aliases installed file");
        probe.reached("backup");
        directory(work);
        regular(source);
        boolean moved = false;
        try (FileChannel channel = FileChannel.open(source, READ, WRITE, NOFOLLOW_LINKS);
             FileLock guard = channel.tryLock(0, Long.MAX_VALUE, true)) {
            if (guard == null) throw new FileSystemException("Stage is locked");
            channel.force(true);
            verifyJar(source, MOD, newVersion, newSha);
            require(sha256(backup).equalsIgnoreCase(oldSha), "Backup changed");
            checkTarget(game, target);
            // Keeping the target handle open would itself block MoveFileEx on Windows.
            require(sha256(target).equalsIgnoreCase(oldSha), "Installed file changed");
            try {
                Files.move(source, target, ATOMIC_MOVE, REPLACE_EXISTING);
                moved = true;
            } catch (AtomicMoveNotSupportedException unsupported) {
                throw new IOException("No safe atomic replacement on this volume", unsupported);
            }
            probe.reached("swapped");
            verifyJar(target, MOD, newVersion, newSha);
        } catch (IOException | RuntimeException error) {
            if (!moved) throw error;
            // Do not surface a post-commit exception as a retriable pre-commit sharing violation.
            try {
                restore(game, target, backup, oldVersion, oldSha, newSha);
            } catch (IOException | RuntimeException recovery) {
                error.addSuppressed(recovery);
                throw new IOException("Update failed; verified backup retained for recovery", error);
            }
            throw new IOException("Update failed; previous JAR restored", error);
        }
    }

    private static void restore(Path game, Path target, Path backup, String oldVersion, String oldSha,
                                String newSha) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                directory(backup.getParent());
                verifyJar(backup, MOD, oldVersion, oldSha);
                directory(game);
                directory(target.getParent());
                if (Files.notExists(target, NOFOLLOW_LINKS)) {
                    copyVerified(backup.getParent(), backup, target, oldVersion, oldSha, null);
                } else {
                    checkTarget(game, target);
                    String actual = sha256(target);
                    if (actual.equalsIgnoreCase(oldSha)) return;
                    require(actual.equalsIgnoreCase(newSha), "Another writer changed the installed JAR");
                    copyVerified(backup.getParent(), backup, target, oldVersion, oldSha, newSha);
                }
                verifyJar(target, MOD, oldVersion, oldSha);
                return;
            } catch (FileSystemException locked) {
                if (attempt == 7) throw locked;
                try {
                    Thread.sleep(125);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Recovery interrupted", interrupted);
                }
            }
        }
    }

    /** Copy and flush off the scan path first. A crash at any step leaves the old or the complete new JAR. */
    private static void copyVerified(Path work, Path from, Path to, String version, String hash, String replaceSha)
            throws IOException {
        Path temp = Files.createTempFile(work, "copy-", ".tmp");
        boolean published = false;
        try {
            try (InputStream in = Files.newInputStream(from, READ, NOFOLLOW_LINKS);
                 FileChannel out = FileChannel.open(temp, WRITE, NOFOLLOW_LINKS)) {
                byte[] bytes = new byte[32768];
                long total = 0;
                for (int n; (n = in.read(bytes)) != -1;) {
                    require((total += n) <= MAX_JAR, "Copy too large");
                    ByteBuffer chunk = ByteBuffer.wrap(bytes, 0, n);
                    while (chunk.hasRemaining()) out.write(chunk);
                }
                out.force(true);
            }
            verifyJar(temp, MOD, version, hash);
            directory(work);
            directory(to.getParent());
            if (replaceSha != null) {
                require(sha256(to).equalsIgnoreCase(replaceSha), "Target changed during recovery");
                Files.move(temp, to, ATOMIC_MOVE, REPLACE_EXISTING);
            } else {
                Files.move(temp, to);
            }
            published = true;
        } finally {
            if (!published) Files.deleteIfExists(temp);
        }
    }

    /** Minimal strict JSON reader: only top-level string id/version matter. The helper has no Gson classpath. */
    private static final class Metadata {
        private static final Pattern LITERAL = Pattern.compile("true|false|null|-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");
        private final String json;
        private int pos;
        private String id;
        private String version;
        private boolean schemaOne;

        Metadata(byte[] bytes) throws IOException {
            json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (json.startsWith("\ufeff")) pos++;
        }

        void check(String expectedId, String expectedVersion) throws IOException {
            object(0);
            skip();
            require(schemaOne, "Missing or unsupported Fabric metadata schema");
            require(pos == json.length() && expectedId != null && expectedId.equals(id) && expectedVersion.equals(version),
                    "Unexpected fabric.mod.json id/version");
        }

        private void object(int depth) throws IOException {
            require(take('{'), "Expected JSON object");
            if (take('}')) return;
            Set<String> keys = new HashSet<>();
            do {
                String key = string();
                require(keys.add(key) && take(':'), "Invalid or duplicate JSON key");
                if (depth == 0 && key.equals("id")) id = string();
                else if (depth == 0 && key.equals("version")) version = string();
                else if (depth == 0 && key.equals("schemaVersion")) schemaOne = take('1');
                else value(depth + 1);
            } while (take(','));
            require(take('}'), "Unterminated JSON object");
        }

        private void value(int depth) throws IOException {
            skip();
            require(depth <= 32 && pos < json.length(), "Invalid JSON depth or value");
            switch (json.charAt(pos)) {
                case '{' -> object(depth);
                case '"' -> string();
                case '[' -> {
                    pos++;
                    if (take(']')) return;
                    do {
                        value(depth + 1);
                    } while (take(','));
                    require(take(']'), "Unterminated JSON array");
                }
                default -> {
                    var matcher = LITERAL.matcher(json).region(pos, json.length());
                    require(matcher.lookingAt(), "Invalid JSON literal");
                    pos = matcher.end();
                }
            }
        }

        private String string() throws IOException {
            require(take('"'), "Expected JSON string");
            StringBuilder result = new StringBuilder();
            while (pos < json.length()) {
                char c = json.charAt(pos++);
                if (c == '"') return result.toString();
                require(c >= ' ', "Control character in JSON");
                if (c == '\\') {
                    require(pos < json.length(), "Truncated JSON escape");
                    char code = json.charAt(pos++);
                    if (code == 'u') {
                        require(pos + 4 <= json.length(), "Truncated Unicode escape");
                        int unicode = 0;
                        for (int i = 0; i < 4; i++) {
                            char ch = json.charAt(pos++);
                            int hex = Character.digit(ch, 16);
                            require(ch < 128 && hex >= 0, "Invalid Unicode escape");
                            unicode = unicode * 16 + hex;
                        }
                        c = (char) unicode;
                    } else {
                        int index = "\"\\/bfnrt".indexOf(code);
                        require(index >= 0, "Invalid JSON escape");
                        c = "\"\\/\b\f\n\r\t".charAt(index);
                    }
                }
                result.append(c);
            }
            throw new IOException("Unterminated JSON string");
        }

        private boolean take(char ch) {
            skip();
            if (pos == json.length() || json.charAt(pos) != ch) return false;
            pos++;
            return true;
        }

        private void skip() {
            while (pos < json.length() && " \r\n\t".indexOf(json.charAt(pos)) >= 0) pos++;
        }
    }
}
