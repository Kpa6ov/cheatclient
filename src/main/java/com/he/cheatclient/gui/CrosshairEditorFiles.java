package com.he.cheatclient.gui;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native picker only, no browsing or filesystem I/O in render callbacks. */
enum CrosshairEditorFiles {
    PNG("Прицел · PNG до 2 МБ", "*.png"),
    BACKGROUND("Фон · PNG или JPEG до 15 МБ", "*.png", "*.jpg", "*.jpeg"),
    IMPORT("Импорт прицела · JSON", "*.json"),
    EXPORT("Экспорт прицела · JSON", "*.json");

    record Pick(Path file, boolean overwrite) {}

    private static final AtomicBoolean OPEN = new AtomicBoolean();
    private final String label;
    private final String[] patterns;

    CrosshairEditorFiles(String label, String... patterns) {
        this.label = label;
        this.patterns = patterns;
    }

    CompletableFuture<Pick> choose() {
        CompletableFuture<Pick> future = new CompletableFuture<>();
        if (!OPEN.compareAndSet(false, true)) {
            future.completeExceptionally(new IllegalArgumentException("Завершите выбор файла в открытом окне"));
            return future;
        }
        Thread.ofPlatform().daemon().name("Crosshair file chooser").start(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var filters = stack.mallocPointer(patterns.length);
                for (String pattern : patterns) filters.put(stack.UTF8(pattern));
                filters.flip();
                String file = this == EXPORT
                        ? TinyFileDialogs.tinyfd_saveFileDialog(label, "crosshair.json", filters, "JSON")
                        : TinyFileDialogs.tinyfd_openFileDialog(label, "", filters, label, false);
                if (file == null || file.isBlank()) {
                    future.complete(null);
                    return;
                }
                if (this == EXPORT && !file.toLowerCase(Locale.ROOT).endsWith(".json")) file += ".json";
                Path selected = Path.of(file);
                if (file.startsWith("\\\\") || file.startsWith("//")) {
                    future.completeExceptionally(new IllegalArgumentException("Выберите локальный файл"));
                    return;
                }
                future.complete(new Pick(selected, this == EXPORT && !Files.notExists(selected, LinkOption.NOFOLLOW_LINKS)));
            } catch (Exception | LinkageError e) {
                future.completeExceptionally(new IllegalArgumentException("Не удалось открыть окно выбора файла"));
            } finally { OPEN.set(false); }
        });
        return future;
    }
}
