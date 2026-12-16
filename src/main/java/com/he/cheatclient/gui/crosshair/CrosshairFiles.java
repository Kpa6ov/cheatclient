package com.he.cheatclient.gui.crosshair;

import java.io.IOException;
import java.io.Writer;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;

/** Paths come only from the file chooser or Fabric's config dir, never from a preset. */
final class CrosshairFiles {
    private CrosshairFiles() {}

    static byte[] read(Path input, int limit) throws IOException {
        Path path = local(input, false);
        try (FileChannel in = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long length = in.size();
            if (length <= 0 || length > limit) throw new IOException("Недопустимый размер файла");
            ByteBuffer data = ByteBuffer.allocate((int) length);
            while (data.hasRemaining()) {
                if (in.read(data) < 0) throw new IOException("Файл изменился при чтении");
            }
            if (in.size() != length) throw new IOException("Файл изменился при чтении");
            return data.array();
        }
    }

    @FunctionalInterface
    interface Contents { void write(Writer out) throws IOException; }

    /** Do not truncate a working file, even when the filesystem cannot replace atomically. */
    static void write(Path destination, int limit, boolean createParents, boolean backup, Contents contents) throws IOException {
        Path target = local(destination, createParents);
        Path temp = Files.createTempFile(target.getParent(), ".crosshair-", ".tmp");
        try {
            try (FileChannel out = FileChannel.open(temp, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                Writer writer = Channels.newWriter(out, StandardCharsets.UTF_8.newEncoder(), 8192);
                contents.write(writer);
                writer.flush();
                if (out.size() > limit) throw new IOException("Слишком большой файл настроек");
                out.force(true);
            }
            if (backup && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).size() > limit) {
                    throw new IOException("Слишком большой файл настроек. Сохраните его копию вручную");
                }
                Path copy = target.resolveSibling("crosshair-" + UUID.randomUUID() + ".bak");
                Files.copy(target, copy, LinkOption.NOFOLLOW_LINKS);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // The chooser's overwrite prompt does not authorize destroying a module or HUD profile.
    static void checkExport(Path path, Path storeFile) throws IOException {
        Path target = local(path, false);
        Path own = storeFile.toAbsolutePath().normalize();
        // Windows Path matching is case-insensitive. Also check existing short-name aliases.
        Path expanded = Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                ? target.toRealPath(LinkOption.NOFOLLOW_LINKS)
                : target.getParent().toRealPath(LinkOption.NOFOLLOW_LINKS).resolve(target.getFileName());
        if (reserved(target, own) || reserved(expanded, own)) {
            throw new IOException("Для экспорта выберите отдельный JSON вне профилей");
        }
    }

    private static boolean reserved(Path target, Path storeFile) {
        Path mod = storeFile.getParent();
        return target.equals(storeFile) || target.equals(mod.resolveSibling("cheatclient.json"))
                || target.startsWith(mod.resolve("profiles")) || target.startsWith(mod.resolve("hud"));
    }

    private static Path local(Path input, boolean mkdir) throws IOException {
        if (input == null || input.getFileSystem() != FileSystems.getDefault()) throw unsafe();
        Path path = input.toAbsolutePath().normalize();
        if (path.getFileName() == null || path.toString().startsWith("\\\\")
                || path.toString().startsWith("//")) throw unsafe();

        Path component = path.getRoot();
        for (Path name : path) {
            if (name.toString().indexOf(':') >= 0) throw unsafe();
            component = component.resolve(name);
            boolean file = component.equals(path);
            BasicFileAttributes attr;
            try {
                attr = Files.readAttributes(component, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (NoSuchFileException missing) {
                if (file) return path;
                if (!mkdir) throw missing;
                Files.createDirectory(component);
                attr = Files.readAttributes(component, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            }
            if (attr.isSymbolicLink() || attr.isOther() || !(file ? attr.isRegularFile() : attr.isDirectory())) {
                throw unsafe();
            }
        }
        return path;
    }

    private static IOException unsafe() {
        return new IOException("Выберите обычный локальный файл, не ссылку или сетевой путь");
    }
}
