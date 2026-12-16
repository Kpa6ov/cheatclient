package com.he.cheatclient.gui.crosshair;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * One client-local collection, independent of HUD profiles. UI mutations and texture
 * lifecycle calls belong to the client thread. No file I/O or image decoding there.
 */
public final class CrosshairStore implements AutoCloseable {
    private static final class Holder {
        static final CrosshairStore INSTANCE = new CrosshairStore(FabricLoader.getInstance().getConfigDir()
                .resolve("cheatclient").resolve("crosshair-v1.json"), new CrosshairTextures.MinecraftSurface());
    }

    public static CrosshairStore get() { return Holder.INSTANCE; }

    private final Path file;
    private final CrosshairTextures textures;
    private final Map<String, CrosshairSettings> saved = new LinkedHashMap<>();
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, task -> {
        Thread thread = new Thread(task, "cheatclient-crosshair-io");
        thread.setDaemon(true);
        return thread;
    });
    private final Semaphore requests = new Semaphore(6);

    private volatile CrosshairSettings current = CrosshairSettings.defaults();
    private volatile String storageError;
    private String selected = "Default";
    private CompletableFuture<Void> restored;
    private ScheduledFuture<?> pending;
    private boolean ready, damaged, closed;
    private long revision, persisted;

    CrosshairStore(Path file, CrosshairTextures.Surface surface) {
        this.file = file;
        worker.setRemoveOnCancelPolicy(true);
        textures = new CrosshairTextures(surface, worker);
    }

    public synchronized CompletableFuture<Void> start() {
        if (closed) return CompletableFuture.failedFuture(new CancellationException());
        if (restored == null) restored = CompletableFuture.runAsync(this::restore, worker);
        return restored;
    }

    private void restore() {
        CrosshairJson.State state;
        try {
            state = CrosshairJson.load(file);
        } catch (NoSuchFileException firstRun) {
            state = null;
        } catch (IOException | RuntimeException invalid) {
            state = null;
            damaged = true;
            storageError = "Не удалось прочитать прицелы. Используется встроенный прицел";
        }
        synchronized (this) {
            if (state != null) {
                saved.putAll(state.saved());
                if (revision == 0) { // never undo a change already made in the editor
                    current = state.current();
                    selected = state.selected();
                }
            }
            ready = true;
        }
    }

    public CrosshairSettings current() { return current; }

    public synchronized void setCurrent(CrosshairSettings value) {
        ensureOpen();
        var next = CrosshairJson.portable(Objects.requireNonNull(value));
        if (current.equals(next) && ready) return;
        apply(next, null);
    }

    public synchronized List<String> presets() {
        var names = new ArrayList<>(CrosshairJson.builtIns().keySet());
        names.addAll(saved.keySet());
        return List.copyOf(names);
    }

    public synchronized String selected() { return selected; }

    public synchronized void select(String name) {
        ensureOpen();
        var value = saved.getOrDefault(name, CrosshairJson.builtIns().get(name));
        if (value == null) throw new IllegalArgumentException("Пресет не найден");
        apply(value, name);
    }

    /** Matches the HTML name field's trim(), including nonbreaking spaces pasted into the UI. */
    public static String trimName(String name) {
        if (name == null) return "";
        int start = 0, end = name.length();
        while (start < end && space(name.charAt(start))) start++;
        while (start < end && space(name.charAt(end - 1))) end--;
        return Normalizer.normalize(name.substring(start, end), Normalizer.Form.NFC);
    }

    private static boolean space(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\ufeff';
    }

    public synchronized void save(String rawName) {
        ensureLoaded();
        if (current.integer("shape") == 8 && (current.text("png").isEmpty() || textures.failedRequest())) {
            throw new IllegalArgumentException("Загрузите PNG ещё раз");
        }
        String name = CrosshairJson.newName(rawName, current, saved);
        saved.put(name, current);
        selected = name;
        changed();
    }

    public synchronized void delete(String name) {
        ensureLoaded();
        if (CrosshairJson.builtIns().containsKey(name)) throw new IllegalArgumentException("Это встроенный пресет");
        if (saved.remove(name) == null) throw new IllegalArgumentException("Пресет не найден");
        if (Objects.equals(name, selected)) apply(CrosshairSettings.defaults(), "Default");
        else changed();
    }

    private void apply(CrosshairSettings value, String name) {
        textures.invalidateUnless(value);
        current = value;
        selected = name;
        changed();
    }

    private void ensureOpen() {
        if (closed) throw new IllegalArgumentException("Редактор закрыт");
        start();
    }

    private void ensureLoaded() {
        ensureOpen();
        if (!ready) throw new IllegalArgumentException("Пресеты ещё загружаются");
    }

    private void changed() {
        revision++;
        if (pending != null) pending.cancel(false);
        pending = worker.schedule(this::persist, 200, TimeUnit.MILLISECONDS);
    }

    private void persist() {
        CrosshairJson.State snapshot;
        long version;
        synchronized (this) {
            version = revision;
            if (!ready || version == persisted) return;
            snapshot = new CrosshairJson.State(current, saved, selected);
        }
        try {
            CrosshairJson.save(file, snapshot, damaged);
            damaged = false;
            persisted = version;
            storageError = null;
        } catch (IOException | RuntimeException ex) {
            storageError = "Не удалось сохранить прицелы. Экспортируйте JSON";
        }
    }

    /** Null while loading or on failure: both renderers fall back to the same built-in shape. */
    public CrosshairImage image(CrosshairSettings settings) {
        return closed ? null : textures.image(settings);
    }

    public CrosshairImage background() { return textures.background(); }
    public void clearBackground() { textures.clearBackground(); }
    public void reload() { textures.clear(); }
    public String error() { return textures.error() != null ? textures.error() : storageError; }
    public void clearError() { storageError = null; textures.clearError(); }

    public CompletableFuture<CrosshairSettings> readPng(Path path) {
        var base = current;
        return submit(() -> CrosshairAssets.loadPng(path, base), CrosshairAssets.PNG_ERROR);
    }

    public CompletableFuture<CrosshairImage> readBackground(Path path) {
        return textures.replaceBackground(() -> submit(() -> CrosshairAssets.background(path),
                CrosshairAssets.BACKGROUND_ERROR));
    }

    public CompletableFuture<CrosshairSettings> readJson(Path path) {
        return submit(() -> CrosshairJson.read(path), "Не удалось прочитать пресет. Проверьте JSON и PNG");
    }

    public CompletableFuture<Void> writeJson(Path path, CrosshairSettings settings) {
        return submit(() -> {
            CrosshairJson.export(path, settings, file);
            return null;
        }, "Не удалось записать. Выберите отдельный .json вне профилей");
    }

    @FunctionalInterface
    private interface Operation<T> { T run() throws IOException; }

    private synchronized <T> CompletableFuture<T> submit(Operation<T> operation, String message) {
        if (closed) return CompletableFuture.failedFuture(new CancellationException());
        if (!requests.tryAcquire()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Дождитесь загрузки файла"));
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        worker.execute(() -> {
            try {
                if (!result.isCancelled()) result.complete(operation.run());
            } catch (IOException | RuntimeException ex) {
                result.completeExceptionally(new IllegalArgumentException(message, ex));
            } finally {
                requests.release();
            }
        });
        return result;
    }

    @Override public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
            textures.clear();
            if (pending != null) pending.cancel(false);
            worker.execute(this::persist);
            worker.shutdown();
        }
        // Never join a client-thread upload: only disk/CPU operations run on this executor.
        try {
            if (!worker.awaitTermination(5, TimeUnit.SECONDS)) storageError = "Не удалось завершить запись прицелов";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
