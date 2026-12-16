package com.he.cheatclient.util.update;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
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
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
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

    /** Only our fixed codes may cross into the user log; filesystem messages can contain full paths. */
    private static final class Rejected extends IOException {
        private final String code;

        Rejected(String code, String message) {
            this(code, message, null);
        }

        Rejected(String code, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
        }
    }

    public static String reason(Throwable failure) {
        if (failure instanceof Rejected rejected) return rejected.code;
        if (failure instanceof FileAlreadyExistsException) return "destination-conflict";
        if (failure instanceof NoSuchFileException) return "missing-file";
        if (failure instanceof AtomicMoveNotSupportedException) return "unsafe-target";
        if (failure instanceof FileSystemException) return "locked-or-inaccessible";
        if (failure instanceof ZipException) return "invalid-jar";
        return "failed";
    }

    private static void require(boolean valid, String reason) throws IOException {
        if (!valid) throw new Rejected("invalid-jar", reason);
    }

    private static void directory(Path path) throws IOException {
        BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        // A Windows junction can be both a directory and an "other" reparse point.
        if (!a.isDirectory() || a.isOther() || a.isSymbolicLink())
            throw new Rejected("unsafe-link", "Unsafe update directory");
    }

    private static void regular(Path path) throws IOException {
        BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!a.isRegularFile() || a.isOther() || a.isSymbolicLink())
            throw new Rejected("unsafe-link", "Unsafe update file");
        require(a.size() > 0 && a.size() <= MAX_JAR, "Invalid JAR size");
    }

    private static void directJar(Path mods, Path jar) throws IOException {
        if (!mods.equals(jar.getParent()) || !jar.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
            throw new Rejected("unsafe-target", "Target is not a direct mod of this profile");
    }

    public static void checkTarget(Path gameDir, Path installed) throws IOException {
        Path game = gameDir.toAbsolutePath().normalize();
        Path jar = installed.toAbsolutePath().normalize();
        Path mods = game.resolve("mods");
        directJar(mods, jar);
        directory(game);
        directory(mods);
        regular(jar);
    }

    public static Path destination(Path installed, String newVersion) throws IOException {
        require(newVersion != null && VERSION.matcher(newVersion).matches(), "Invalid release version");
        return installed.resolveSibling(UpdateJob.fileName(newVersion));
    }

    /** Run both before handoff and again after the parent exits. Never infer identity from a jar name. */
    public static void checkPlan(Path gameDir, Path installed, Path destination) throws IOException {
        checkTarget(gameDir, installed);
        Path mods = gameDir.toAbsolutePath().normalize().resolve("mods");
        directJar(mods, destination.toAbsolutePath().normalize());
        // Windows Path.equals and even isSameFile can collapse distinct entries differing only in case.
        // Count the exact directory entry once, not every name pointing to the same underlying file.
        String current = installed.toRealPath().getFileName().toString();
        scan(mods, current, destination.getFileName().toString());
    }

    private static void scan(Path mods, String current, String requested) throws IOException {
        boolean found = false;
        try (var files = Files.newDirectoryStream(mods)) {
            for (Path other : files) {
                String name = other.getFileName().toString();
                if (name.equals(current)) {
                    found = true;
                    continue;
                }
                if (name.equalsIgnoreCase(requested) || name.equalsIgnoreCase(current))
                    throw new Rejected("destination-conflict", "Another directory entry occupies the JAR name");
                if (!name.toLowerCase(Locale.ROOT).endsWith(".jar")) continue; // includes *.jar.disabled
                BasicFileAttributes a = Files.readAttributes(other, BasicFileAttributes.class, NOFOLLOW_LINKS);
                if (a.isSymbolicLink() || a.isOther()) throw new Rejected("unsafe-link", "Linked mod entry");
                if (a.isRegularFile() && otherClient(other))
                    throw new Rejected("duplicate-mod", "Another active JAR declares the cheatclient Fabric ID");
            }
        }
        if (current != null && !found) throw new Rejected("installed-changed", "Installed entry disappeared");
    }

    private static boolean otherClient(Path peer) throws IOException {
        ZipFile archive;
        try {
            archive = new ZipFile(peer.toFile());
        } catch (ZipException notAnArchive) {
            // A non-ZIP .jar cannot be a loadable Fabric mod. Do not repair or remove it.
            return false;
        }
        try (archive) {
            ZipEntry entry = archive.getEntry(METADATA);
            if (entry == null) return false;
            require(entry.getSize() >= 0 && entry.getSize() <= MAX_METADATA, "Peer metadata too large");
            try (InputStream in = archive.getInputStream(entry)) {
                byte[] bytes = in.readNBytes(MAX_METADATA + 1);
                require(bytes.length == entry.getSize(), "Invalid peer metadata");
                return MOD.equals(new Metadata(bytes).modId());
            }
        } catch (IllegalArgumentException malformed) {
            throw new Rejected("invalid-jar", "Cannot read peer mod metadata");
        }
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
            checkPlan(gameDir, installed, installed);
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

    public static void install(Path gameDir, Path installed, Path destination, Path staged, String oldVersion,
                               String oldSha, String newVersion, String newSha) throws IOException {
        install(gameDir, installed, destination, staged, oldVersion, oldSha, newVersion, newSha, step -> {});
    }

    // The helper rechecks claim ownership at commit boundaries. Tests can also model crashes and failures;
    // there are deliberately no environment or JVM fault flags.
    interface Checkpoint {
        void reached(String step) throws IOException;
    }

    /** A descriptor from the previous installer can only request replacement in place. */
    static void install(Path gameDir, Path installed, Path staged, String oldVersion, String oldSha,
                        String newVersion, String newSha, Checkpoint probe) throws IOException {
        apply(gameDir, installed, false, staged, oldVersion, oldSha, newVersion, newSha, probe);
    }

    static void install(Path gameDir, Path installed, Path requested, Path staged, String oldVersion, String oldSha,
                        String newVersion, String newSha, Checkpoint probe) throws IOException {
        Path expected = destination(installed, newVersion).toAbsolutePath().normalize();
        if (!expected.equals(requested.toAbsolutePath().normalize())
                || !expected.getFileName().toString().equals(requested.getFileName().toString()))
            throw new Rejected("unsafe-target", "Unexpected update destination");
        apply(gameDir, installed, true, staged, oldVersion, oldSha, newVersion, newSha, probe);
    }

    /** Caller holds the profile lock. A timeout/retry may repeat only a pre-commit sharing violation. */
    private static void apply(Path gameDir, Path installed, boolean versioned, Path staged, String oldVersion,
                              String oldSha, String newVersion, String newSha, Checkpoint probe) throws IOException {
        Path game = gameDir.toAbsolutePath().normalize();
        checkTarget(game, installed);
        Path original = game.resolve("mods").resolve(installed.toRealPath().getFileName());
        Path target = versioned ? destination(original, newVersion) : original;
        Path source = staged.toAbsolutePath().normalize();
        Path work = game.resolve(DIRECTORY);
        Path backup = backupPath(game, oldSha);
        checkPlan(game, original, target);
        directory(work);
        require(work.equals(source.getParent()) && STAGE.matcher(source.getFileName().toString()).matches(),
                "Unowned stage");
        Path rollback = versioned
                ? UpdateJob.rollback(work, UUID.fromString(source.getFileName().toString().substring(6, 42))) : null;
        if (versioned && !Files.notExists(rollback, NOFOLLOW_LINKS))
            throw new Rejected("unsafe-target", "Unexpected rollback record");
        unchanged(original, oldSha);
        verifyJar(original, MOD, oldVersion, oldSha);
        verifyJar(source, MOD, newVersion, newSha);
        require(newer(newVersion, oldVersion), "Not a newer release");

        // A previous attempt can leave a valid copy. Never replace an unrelated file at the backup path.
        if (Files.notExists(backup, NOFOLLOW_LINKS)) {
            copyVerified(work, original, backup, oldVersion, oldSha, null);
        }
        verifyJar(backup, MOD, oldVersion, oldSha);
        require(!Files.isSameFile(backup, original), "Backup aliases installed file");
        if (versioned) UpdateJob.log(work, "transaction: backup verified sha256=" + oldSha);
        probe.reached("backup");
        directory(work);
        regular(source);
        boolean renamed = false, swapped = false;
        try (FileChannel channel = FileChannel.open(source, READ, WRITE, NOFOLLOW_LINKS);
             FileLock guard = channel.tryLock(0, Long.MAX_VALUE, true)) {
            if (guard == null) throw new FileSystemException("Stage is locked");
            channel.force(true);
            verifyJar(source, MOD, newVersion, newSha);
            require(sha256(backup).equalsIgnoreCase(oldSha), "Backup changed");
            checkPlan(game, original, target);
            unchanged(original, oldSha);
            probe.reached("before-move");

            // Claim a fresh name with the complete original bytes, never by creating a second active JAR.
            // An abrupt process exit here still leaves a runnable mod and the independent backup.
            if (!sameName(original, target)) {
                moveToFreeName(original, target);
                renamed = true;
                UpdateJob.log(work, "transaction: name changed, original bytes retained until atomic replacement");
                probe.reached("renamed");
                checkPlan(game, target, original);
                directory(work);
                require(sha256(source).equalsIgnoreCase(newSha), "Stage changed");
                require(sha256(backup).equalsIgnoreCase(oldSha), "Backup changed");
                unchanged(target, oldSha);
                probe.reached("before-swap");
            }
            try {
                Files.move(source, target, ATOMIC_MOVE, REPLACE_EXISTING);
                swapped = true;
            } catch (AtomicMoveNotSupportedException unsupported) {
                throw new IOException("No safe atomic replacement on this volume", unsupported);
            }
            probe.reached("swapped");
            verifyJar(target, MOD, newVersion, newSha);
            checkPlan(game, target, original);
        } catch (IOException | RuntimeException error) {
            if (!renamed && !swapped) throw error;
            // Do not surface a post-commit exception as a retriable pre-commit sharing violation.
            if (versioned) recordRollback(work, rollback, error);
            try {
                probe.reached("rollback");
                restore(game, original, target, backup, oldVersion, oldSha, swapped ? newSha : null, probe);
            } catch (IOException | RuntimeException recovery) {
                error.addSuppressed(recovery);
                if (versioned) UpdateJob.log(work, "transaction: rollback-manual; see UPDATER-RECOVERY.md; backup="
                        + backup.getFileName() + " reason=" + reason(recovery));
                throw new Rejected("rollback-manual", "Update failed; manual recovery required", error);
            }
            if (versioned) UpdateJob.log(work, "transaction: rollback-restored sha256=" + oldSha);
            throw new Rejected("rollback-restored", "Update failed; previous JAR restored", error);
        }
    }

    private static void recordRollback(Path work, Path marker, Throwable error) {
        // A halt during reversal must not turn a pending job into a success merely because the new
        // bytes are still visible. A marker can deny confirmation, never initiate a filesystem change.
        try {
            directory(work);
            try (FileChannel out = FileChannel.open(marker, CREATE_NEW, WRITE, NOFOLLOW_LINKS)) {
                ByteBuffer body = StandardCharsets.US_ASCII.encode("rollback\n");
                while (body.hasRemaining()) out.write(body);
                out.force(true);
            }
        } catch (IOException | RuntimeException unavailable) {
            error.addSuppressed(unavailable);
            UpdateJob.log(work, "transaction: unable to persist rollback intent");
        }
        UpdateJob.log(work, "transaction: rollback started reason=" + reason(error));
    }

    private static void unchanged(Path path, String hash) throws IOException {
        if (!sha256(path).equalsIgnoreCase(hash))
            throw new Rejected("installed-changed", "Installed file changed");
    }

    private static boolean sameName(Path first, Path second) {
        return first.getFileName().toString().equals(second.getFileName().toString());
    }

    private static void moveToFreeName(Path from, Path to) throws IOException {
        if (from.equals(to) && Files.exists(to, NOFOLLOW_LINKS)) {
            // Windows retains the old spelling for a plain move onto itself. Only change case atomically
            // when both paths resolve to this exact entry, never to a different file or hard-link name.
            if (!sameName(from.toRealPath(NOFOLLOW_LINKS), to.toRealPath(NOFOLLOW_LINKS)))
                throw new Rejected("destination-conflict", "Distinct case variants of the JAR name");
            Files.move(from, to, ATOMIC_MOVE);
        } else {
            // On Windows this is a same-directory, no-replace MoveFileEx. ATOMIC_MOVE alone can clobber.
            // Files.move can also silently do nothing if an outsider placed a second hard link here.
            if (!Files.notExists(to, NOFOLLOW_LINKS))
                throw new Rejected("destination-conflict", "Another directory entry occupies the JAR name");
            Files.move(from, to);
        }
    }

    private static void restore(Path game, Path original, Path target, Path backup, String oldVersion, String oldSha,
                                String newSha, Checkpoint probe) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                directory(backup.getParent());
                directory(game);
                directory(target.getParent());
                if (Files.notExists(target, NOFOLLOW_LINKS)) {
                    if (Files.notExists(original, NOFOLLOW_LINKS)) {
                        scan(original.getParent(), null, original.getFileName().toString());
                        verifyJar(backup, MOD, oldVersion, oldSha);
                        copyVerified(backup.getParent(), backup, original, oldVersion, oldSha, null);
                    }
                } else {
                    checkTarget(game, target);
                    String actual = sha256(target);
                    if (!actual.equalsIgnoreCase(oldSha)) {
                        if (!actual.equalsIgnoreCase(newSha))
                            throw new Rejected("installed-changed", "Another writer changed the installed JAR");
                        verifyJar(backup, MOD, oldVersion, oldSha);
                        copyVerified(backup.getParent(), backup, target, oldVersion, oldSha, newSha);
                    }
                    probe.reached("restored");
                    if (!sameName(original, target)) {
                        unchanged(target, oldSha);
                        moveToFreeName(target, original);
                    }
                }
                verifyJar(original, MOD, oldVersion, oldSha);
                checkPlan(game, original, target);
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
        private boolean idOnly;

        Metadata(byte[] bytes) throws IOException {
            json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (json.startsWith("\ufeff")) pos++;
        }

        // A peer may use a different schema or a non-release version; only the top-level ID matters here.
        String modId() throws IOException {
            idOnly = true;
            object(0);
            skip();
            require(pos == json.length(), "Invalid peer metadata");
            return id;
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
                // Loader accepts repeated non-identity fields in other mods. Our own archive stays strict.
                if (!idOnly || depth == 0 && key.equals("id"))
                    require(keys.add(key), "Invalid or duplicate JSON key");
                require(take(':'), "Expected JSON colon");
                if (depth == 0 && key.equals("id")) id = string();
                else if (!idOnly && depth == 0 && key.equals("version")) version = string();
                else if (!idOnly && depth == 0 && key.equals("schemaVersion")) schemaOne = take('1');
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
