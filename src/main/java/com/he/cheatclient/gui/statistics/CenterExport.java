package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Settings;
import com.he.cheatclient.gui.statistics.CenterData.View;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** Settings directly edit the tracker; the modal owns only a frozen, filtered view and a write ticket. */
final class CenterExport {
    private static final String[] MODES = {"Авто", "Гибрид", "Вручную"};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");
    private static final AtomicBoolean DIALOG_OPEN = new AtomicBoolean();
    private final Toggle notify = new Toggle(), history = new Toggle();
    private int sliderLeft = -1;
    private String feedback = "";
    private long feedbackUntil;

    @FunctionalInterface interface Picker { Path choose(boolean csv) throws Exception; }
    enum Phase { CLOSED, CHOOSE, PICKING, CONFIRM, WRITING, DONE, ERROR }

    private Picker picker;
    private final Supplier<Path> config;
    private Phase phase = Phase.CLOSED;
    private View view;
    private Fight fight;
    private boolean csv;
    private CenterExportFiles.Target target;
    private CompletableFuture<CenterExportFiles.Target> choice;
    private CompletableFuture<Void> saving;
    private Ticket ticket;
    private String message = "";

    CenterExport() {
        this(CenterExport::nativePick, () -> FabricLoader.getInstance().getConfigDir());
    }

    CenterExport(Picker picker, Supplier<Path> config) {
        this.picker = picker;
        this.config = config;
    }

    void render(CenterUi ui, View view, int tab) {
        if (tab != 4) return;
        int x = ui.x(), y = ui.y(), w = ui.w(), left = x + 19, end = x + w - 19;
        int width = w - 38;
        Settings s = CenterData.source().settings();
        card(ui, x, y, w, 320, "Fight Tracker");
        row(ui, left, y + 73, width, "Режим записи", "В гибридном режиме ты можешь завершить бой вручную.", true);
        row(ui, left, y + 142, width, "Завершение по бездействию", "Каждый новый удар запускает таймер заново.", true);
        row(ui, left, y + 212, width, "Уведомления", "Итоги показываются 5 секунд, если включён Notifications.", true);
        row(ui, left, y + 282, width, "Сохранять историю", "Записывать новые бои локально для просмотра подробностей.", false);
        if (s != null) {
            ui.button(end - 102, y + 55, 102, 36, MODES[s.mode()] + "  ›", this::cycle);
            if (ui.hover(end - 102, y + 55, 102, 36)) ui.tooltip("Сменить режим: Авто · Гибрид · Вручную");
            slider(ui, end - 185, y + 142, s);
            notify.paint(ui, end - 37, y + 212, s.notifyResult(), this::toggleNotifications);
            history.paint(ui, end - 37, y + 282, s.history(), this::toggleHistory);
        } else {
            for (int center : new int[]{73, 142, 212, 282}) ui.right(end - 180, y + center - 8, "Недоступно", 180, 13, Theme.TEXT_DIM);
        }

        card(ui, x, y + 335, w, 250, "Интерфейс");
        row(ui, left, y + 408, width, "Цвет темы", "Применяется к навигации и графикам.", true);
        ui.box(end - 30, y + 398, 28, 20, radius(6), ui.accent());
        ui.hit(end - 32, y + 394, 32, 28, ui::openTheme);
        if (ui.hover(end - 32, y + 394, 32, 28)) ui.tooltip("Открыть настройки темы");
        row(ui, left, y + 478, width, "Виджеты HUD", "Посмотри, как выглядят показатели в игре.", true);
        ui.right(end - 180, y + 470, "Настроить HUD  ›", 180, 14, ui.accent());
        ui.hit(end - 140, y + 461, 140, 34, ui::openHud);
        row(ui, left, y + 547, width, "Параметры статистики", "Только четыре параметра трекера. Тема, бинды и история не изменятся.", false);
        if (s != null) ui.button(end - 132, y + 529, 132, 36, "По умолчанию", this::restore);
        else ui.right(end - 150, y + 539, "Недоступно", 150, 13, Theme.TEXT_DIM);
        String note = System.nanoTime() < feedbackUntil ? feedback
                : s == null ? "Ожидаем подключения Fight Tracker."
                : "Отключение записи не удаляет накопленную историю. Статистика хранится только на этом устройстве.";
        ui.text(x, y + 602, note, w, 12, Theme.TEXT_DIM);
        ui.contentHeight(624);
    }

    private static int radius(int r) { return Theme.preset == Theme.Preset.MONO ? 2 : r; }

    private static void card(CenterUi ui, int x, int y, int w, int h, String title) {
        ui.box(x, y, w, h, radius(15), Theme.BORDER);
        ui.box(x + 1, y + 1, w - 2, h - 2, radius(14), Theme.alpha(Theme.SURFACE, 255));
        ui.text(x + 19, y + 19, title, w - 38, 16, Theme.TEXT);
    }

    private static void row(CenterUi ui, int x, int center, int width, String label, String hint, boolean rule) {
        ui.text(x, center - 19, label, width - 210, 13, Theme.TEXT);
        ui.text(x, center + 2, hint, width - 210, 12, Theme.TEXT_DIM);
        if (rule) ui.fill(x, center + 34, width, 1, Theme.BORDER);
    }

    private void slider(CenterUi ui, int left, int cy, Settings s) {
        int position = Math.round((s.timeout() - 5) * 120f / 85);
        boolean enabled = s.mode() != 2;
        int accent = enabled ? ui.accent() : Theme.TEXT_DIM;
        ui.box(left, cy - 4, 135, 8, radius(4), Theme.SLIDER_BG);
        ui.fill(left + 3, cy - 3, position + 4, 6, accent);
        ui.box(left + position, cy - 7, 15, 15, radius(8), accent);
        ui.text(left + 145, cy - 8, s.timeout() + " с", 40, 14, accent);
        if (enabled) ui.hit(left, cy - 15, 135, 30, () -> sliderLeft = left);
        else if (ui.hover(left, cy - 15, 185, 30)) ui.tooltip("В ручном режиме таймер отключён");
    }

    void drag(int mx, int my) {
        if (sliderLeft < 0 || active()) return;
        int seconds = 5 + Math.round(85f * Math.clamp(mx - sliderLeft - 7, 0, 120) / 120f);
        edit(s -> s.mode() == 2 ? s : new Settings(s.mode(), seconds, s.notifyResult(), s.history()));
    }

    void release() { sliderLeft = -1; }
    void cycle() { edit(s -> new Settings((s.mode() + 1) % 3, s.timeout(), s.notifyResult(), s.history())); }
    void toggleNotifications() { edit(s -> new Settings(s.mode(), s.timeout(), !s.notifyResult(), s.history())); }
    void toggleHistory() { edit(s -> new Settings(s.mode(), s.timeout(), s.notifyResult(), !s.history())); }
    void restore() {
        if (edit(s -> Settings.defaults())) feedback("Настройки статистики восстановлены");
    }

    private boolean edit(UnaryOperator<Settings> operation) {
        var source = CenterData.source();
        Settings before = source.settings();
        if (before == null || active()) return false;
        Settings after = operation.apply(before);
        if (!after.equals(before) && !source.settings(after)) {
            feedback("Не удалось сохранить параметры трекера");
            return false;
        }
        return true;
    }

    private void feedback(String value) {
        feedback = value;
        feedbackUntil = System.nanoTime() + 3_000_000_000L;
    }

    private static final class Toggle {
        private float position, from;
        private long changed;
        private boolean state;
        void paint(CenterUi ui, int x, int cy, boolean value, Runnable action) {
            long now = System.nanoTime();
            if (changed == 0) { position = from = value ? 1 : 0; changed = now; state = value; }
            if (value != state) { state = value; from = position; changed = now; }
            float t = Math.clamp((now - changed) / 160_000_000f, 0f, 1f);
            position = from + ((value ? 1f : 0f) - from) * (1f - (1f-t)*(1f-t)*(1f-t));
            ui.box(x, cy - 10, 37, 21, radius(11), Theme.mix(Theme.SLIDER_BG, ui.accent(), position));
            ui.box(x + 3 + Math.round(16 * position), cy - 7, 15, 15, radius(8),
                    Theme.mix(Theme.TEXT, contrast(ui.accent()), position));
            ui.hit(x, cy - 10, 37, 21, action);
        }
    }

    private static int contrast(int rgb) {
        return ((rgb >>> 16 & 255) * 299 + (rgb >>> 8 & 255) * 587 + (rgb & 255) * 114) > 140000
                ? Theme.alpha(Theme.BACKGROUND, 255) : 0xFFFFFFFF;
    }

    void open(View selected, Fight single) {
        if (active()) return;
        release();
        view = selected;
        fight = single;
        phase = Phase.CHOOSE;
        if (!current() || (single != null && !CenterExportCodec.contains(selected, single))) {
            message = "История недоступна. Обновите статистику и повторите попытку.";
            phase = Phase.ERROR;
        }
    }

    boolean active() { return phase != Phase.CLOSED; }
    Phase phase() { return phase; }

    private boolean current() {
        if (view == null || !view.snapshot().available()) return false;
        var snap = CenterData.source().snapshot();
        return snap.available() && view.snapshot().accountId().equals(snap.accountId());
    }

    boolean back() {
        if (!active()) return false;
        if (phase == Phase.CONFIRM) {
            phase = Phase.CHOOSE;
            target = null;
        } else if (phase != Phase.WRITING || ticket.cancel()) {
            reset();
        }
        return true;
    }

    void reset() {
        if (ticket != null) ticket.cancel();
        release();
        view = null;
        fight = null;
        ticket = null;
        choice = null;
        saving = null;
        target = null;
        message = "";
        phase = Phase.CLOSED;
    }

    private static Path nativePick(boolean csv) throws IOException {
        if (!DIALOG_OPEN.compareAndSet(false, true)) throw new IOException("Окно уже открыто");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            String extension = csv ? ".csv" : ".json";
            var filters = stack.pointers(stack.UTF8("*" + extension));
            String file = TinyFileDialogs.tinyfd_saveFileDialog("Сохранить статистику",
                    "Statistics" + extension, filters, csv ? "CSV" : "JSON");
            if (file == null || file.isBlank()) return null;
            if (!file.toLowerCase(Locale.ROOT).endsWith(extension)) file += extension;
            return Path.of(file);
        } finally { DIALOG_OPEN.set(false); }
    }

    private static <T> CompletableFuture<T> background(Callable<T> work) {
        var result = new CompletableFuture<T>();
        Thread.ofPlatform().daemon().name("Statistics export").start(() -> {
            try { result.complete(work.call()); }
            catch (Exception | LinkageError failure) { result.completeExceptionally(failure); }
        });
        return result;
    }

    void choose(boolean asCsv) {
        if (phase != Phase.CHOOSE || (fight != null && asCsv) || !current()) return;
        phase = Phase.PICKING;
        csv = asCsv;
        choice = background(() -> {
            Path selected = picker.choose(asCsv);
            if (selected == null) return null;
            if (selected.getFileName() == null || !selected.getFileName().toString().toLowerCase(Locale.ROOT)
                    .endsWith(asCsv ? ".csv" : ".json")) throw new IOException("Формат файла не совпадает");
            return CenterExportFiles.inspect(selected, config.get());
        });
    }

    /** Polled on the render thread: a late chooser callback cannot start a write after Esc or profile change. */
    void poll() {
        if (!active()) return;
        if (!current() && phase != Phase.ERROR) { reset(); return; }
        try {
            if (phase == Phase.PICKING && choice.isDone()) {
                target = choice.join();
                choice = null;
                if (target == null) phase = Phase.CHOOSE;
                else if (target.existed()) phase = Phase.CONFIRM;
                else save(false);
            } else if (phase == Phase.WRITING && saving.isDone()) {
                saving.join();
                phase = Phase.DONE;
            }
        } catch (CompletionException failure) {
            message = phase == Phase.PICKING ? "Выберите локальный файл вне папки настроек клиента."
                    : "Не удалось записать файл. Проверьте доступ и выберите другое имя.";
            phase = Phase.ERROR;
        }
    }

    void save(boolean replace) {
        if ((replace ? phase != Phase.CONFIRM : phase != Phase.PICKING)
                || target == null || target.existed() != replace || !current()) return;
        phase = Phase.WRITING;
        View selected = view;
        Fight one = fight;
        boolean asCsv = csv;
        CenterExportFiles.Target output = target;
        Ticket guard = new Ticket(selected.snapshot().accountId());
        ticket = guard;
        saving = background(() -> {
            CenterExportFiles.write(output, replace,
                    out -> CenterExportCodec.write(out, selected, one, asCsv, guard::valid), guard::beginCommit);
            return null;
        });
    }

    /** Cancel and the final move have a single winner. No filesystem call holds the UI lock. */
    static final class Ticket {
        private final String account;
        private volatile boolean cancelled;
        private boolean committing;
        Ticket(String account) { this.account = account; }
        boolean valid() { return !cancelled; }
        synchronized boolean cancel() {
            if (committing) return false;
            cancelled = true;
            return true;
        }
        synchronized boolean beginCommit() {
            var active = CenterData.source().snapshot();
            if (cancelled || committing || !active.available() || !account.equals(active.accountId())) return false;
            committing = true;
            return true;
        }
    }

    void renderDialog(CenterUi ui) {
        poll();
        if (!active()) return;
        int width = Math.min(670, ui.w() - 24), height = 200;
        int x = ui.x() + (ui.w() - width) / 2, y = ui.y() + (ui.h() - height) / 2;
        int left = x + 23, inner = width - 46, row = y + 141;
        ui.fill(ui.x(), ui.y(), ui.w(), ui.h(), 0xCC05060A);
        ui.box(x, y, width, height, radius(17), Theme.BORDER);
        ui.box(x + 1, y + 1, width - 2, height - 2, radius(16), Theme.alpha(Theme.BACKGROUND, 255));
        ui.text(left, y + 28, fight == null ? "Экспорт статистики" : "Экспорт боя", inner - 50, 16, Theme.TEXT);
        ui.button(x + width - 59, y + 23, 36, 30, "×", this::back);
        ui.fill(left, y + 124, inner, 1, Theme.BORDER);
        if (phase == Phase.ERROR) {
            ui.text(left, y + 70, message, inner, 13, Theme.DANGER);
            ui.button(left, row, 110, 36, "Закрыть", this::back);
            return;
        }
        String place = fight == null ? view.server() : fight.server();
        String dates = fight == null ? (view.periodDays() == 0 ? "Всё время · " : "")
                + DATE.format(view.from()) + " — " + DATE.format(view.to()) : TIME.format(fight.start().atZone(view.zone()));
        String range = (place.isEmpty() ? "Все серверы" : place) + " · " + dates;
        String scope = fight == null ? "Все доступные бои без фильтра по нику и исходу. Записей: " + view.fights().size() + "."
                : "Только выбранный бой. Записей: 1.";
        if (view.partial() && fight == null) scope += " История неполная.";
        if (phase == Phase.CONFIRM) {
            range = "Заменить существующий файл?";
            scope = target.path().getFileName().toString();
        }
        ui.text(left, y + 66, range, inner, 13, Theme.TEXT_DIM);
        ui.text(left, y + 88, scope, inner, 13, Theme.TEXT_DIM);
        if (ui.hover(left, y + 64, inner, 46)) ui.tooltip(range + " · " + scope);
        switch (phase) {
            case CHOOSE -> {
                if (fight == null) ui.button(left, row, 110, 36, "Скачать CSV", () -> choose(true));
                primary(ui, fight == null ? left + 120 : left, row, "Скачать JSON", () -> choose(false));
            }
            case CONFIRM -> {
                ui.button(left, row, 110, 36, "Отмена", this::back);
                primary(ui, left + 120, row, "Заменить", () -> save(true));
            }
            case PICKING -> ui.text(left, row + 10, "Выберите файл в открывшемся окне…", inner, 13, Theme.TEXT_DIM);
            case WRITING -> ui.text(left, row + 10, "Сохранение…", inner, 13, Theme.TEXT_DIM);
            case DONE -> {
                ui.button(left, row, 110, 36, "Готово", this::back);
                ui.text(left + 122, row + 10, "Файл сохранён: " + target.path().getFileName(), inner - 122, 13, ui.accent());
            }
            default -> { }
        }
    }

    private static void primary(CenterUi ui, int x, int y, String title, Runnable action) {
        int color = ui.hover(x,y,120,36) ? Theme.mix(ui.accent(), Theme.TEXT, .15f) : ui.accent();
        ui.box(x, y, 120, 36, radius(9), color);
        ui.center(x + 6, y + 10, title, 108, 13, contrast(color));
        ui.hit(x, y, 120, 36, action);
    }
}
