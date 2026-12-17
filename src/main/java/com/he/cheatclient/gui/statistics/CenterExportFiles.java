package com.he.cheatclient.gui.statistics;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Only the local chooser provides a path. No directory creation, no in-place writes. */
final class CenterExportFiles {
    private static final boolean WINDOWS = File.separatorChar == '\\';
    private static final Pattern DEVICE = Pattern.compile("(?i)(?:CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(?:COM|LPT)[0-9¹²³])(?:[ .].*)?");

    private CenterExportFiles() {}

    @FunctionalInterface interface Contents { void write(Writer out) throws IOException; }

    private record Stamp(Object key, FileTime created, FileTime modified, long size) {}
    record Target(Path path, Path config, Stamp stamp) {
        boolean existed() { return stamp != null; }
    }

    /** Reject network and device paths *before* probing the selected destination. */
    static Target inspect(Path input, Path configDir) throws IOException {
        if (input == null || configDir == null || input.getFileSystem() != FileSystems.getDefault()
                || !input.isAbsolute() || input.getFileName() == null || !input.equals(input.normalize())
                || input.toString().startsWith("\\\\") || input.toString().startsWith("//")) throw unsafe();
        Path config = configDir.toAbsolutePath().normalize();
        String name = input.getFileName().toString().toLowerCase(Locale.ROOT);
        if ((!name.endsWith(".json") && !name.endsWith(".csv")) || input.startsWith(config)) throw unsafe();
        Path path = input.getRoot();
        if (WINDOWS) {
            String root = path.toString();
            if (!root.matches("[A-Za-z]:\\\\")) throw unsafe();
            int type = Kernel32.INSTANCE.GetDriveType(root);
            if (type != 2 && type != 3 && type != 6) throw unsafe();
        }
        for (Path component : input) {
            String part = component.toString();
            if (part.contains(":") || part.endsWith(".") || part.endsWith(" ") || DEVICE.matcher(part).matches())
                throw unsafe();
            path = path.resolve(component);
            boolean file = path.equals(input);
            BasicFileAttributes attr;
            try {
                attr = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (NoSuchFileException missing) {
                if (file) return new Target(input, config, null);
                throw missing;
            }
            if (attr.isOther() || attr.isSymbolicLink() || !(file ? attr.isRegularFile() : attr.isDirectory()))
                throw unsafe();
            if (WINDOWS) {
                int flags = Kernel32.INSTANCE.GetFileAttributes(path.toString());
                // Junctions, symlinks, offline/cloud placeholders and recall-on-open/data.
                if (flags == -1 || (flags & (0x400 | 0x1000 | 0x40000 | 0x400000)) != 0) throw unsafe();
            }
            // Also covers 8.3 aliases and case-insensitive paths. Reject all of config, not only active profiles.
            if (!file && Files.exists(config, LinkOption.NOFOLLOW_LINKS) && Files.isSameFile(path, config))
                throw unsafe();
            if (file) {
                if (WINDOWS) rejectLinkedFile(path);
                else if (path.getFileSystem().supportedFileAttributeViews().contains("unix")
                        && !Integer.valueOf(1).equals(Files.getAttribute(path, "unix:nlink", LinkOption.NOFOLLOW_LINKS)))
                    throw unsafe();
                return new Target(input, config, new Stamp(attr.fileKey(), attr.creationTime(),
                        attr.lastModifiedTime(), attr.size()));
            }
        }
        throw unsafe();
    }

    private static void rejectLinkedFile(Path path) throws IOException {
        var kernel = Kernel32.INSTANCE;
        WinNT.HANDLE handle = kernel.CreateFile(path.toString(), WinNT.FILE_READ_ATTRIBUTES,
                WinNT.FILE_SHARE_READ | WinNT.FILE_SHARE_WRITE | WinNT.FILE_SHARE_DELETE,
                null, WinNT.OPEN_EXISTING, WinNT.FILE_FLAG_OPEN_REPARSE_POINT, null);
        if (WinBase.INVALID_HANDLE_VALUE.equals(handle)) throw unsafe();
        try {
            var info = new WinBase.FILE_STANDARD_INFO();
            if (!kernel.GetFileInformationByHandleEx(handle, 1, info.getPointer(), new WinDef.DWORD(info.size())))
                throw unsafe();
            info.read();
            if (info.NumberOfLinks != 1) throw unsafe();
        } finally {
            kernel.CloseHandle(handle);
        }
    }

    static void write(Target target, boolean confirmed, Contents contents) throws IOException {
        write(target, confirmed, contents, () -> true);
    }

    static void write(Target target, boolean confirmed, Contents contents, BooleanSupplier beginCommit) throws IOException {
        if (target.existed() && !confirmed) throw new IOException("Подтвердите замену файла");
        recheck(target);
        Path temp = Files.createTempFile(target.path().getParent(), ".statistics-", ".part");
        try {
            try (FileChannel out = FileChannel.open(temp, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 Writer writer = new BufferedWriter(Channels.newWriter(out, StandardCharsets.UTF_8.newEncoder(), 8192))) {
                contents.write(writer);
                writer.flush();
                out.force(true);
            }
            recheck(target);
            if (!beginCommit.getAsBoolean()) throw new IOException("Выгрузка отменена");
            if (target.existed()) {
                // Refuse to fall back to truncate/copy if the filesystem cannot replace atomically.
                Files.move(temp, target.path(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } else {
                // ATOMIC_MOVE may overwrite even without REPLACE_EXISTING; plain move must refuse a new occupant.
                Files.move(temp, target.path());
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void recheck(Target expected) throws IOException {
        if (!expected.equals(inspect(expected.path(), expected.config()))) throw new IOException("Файл изменился");
    }

    private static IOException unsafe() {
        return new IOException("Выберите отдельный локальный файл вне папки настроек");
    }
}
