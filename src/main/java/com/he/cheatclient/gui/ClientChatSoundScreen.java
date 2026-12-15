package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.ClientChat;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native chooser is opt-in. Neither a profile load nor an incoming message can open it. */
public final class ClientChatSoundScreen extends Screen {
    private static final AtomicBoolean CHOOSER = new AtomicBoolean();
    private static final int WIDTH = 418, HEIGHT = 222;
    private static final String[] LABELS = {"Выбрать файл", "Прослушать", "Сбросить", "Готово"};
    private final Screen parent;
    private final ClientChat chat;
    private final float[] hover = new float[LABELS.length];
    private GuiMetrics g;
    private int x, y;
    private long opened, lastFrame;
    private String status = "";
    private boolean busy, failed;
    private int request;

    public ClientChatSoundScreen(Screen parent, ClientChat chat) {
        super(Text.literal("Звук ClientChat"));
        this.parent = parent;
        this.chat = chat;
    }

    @Override protected void init() {
        g = GuiMetrics.of(Math.min((width - 8f) / WIDTH, (height - 8f) / HEIGHT));
        x = (width - g.dp(WIDTH)) / 2;
        y = (height - g.dp(HEIGHT)) / 2;
        opened = lastFrame = System.nanoTime();
    }

    private static String basename(String file) {
        int slash = Math.max(file.lastIndexOf('/'), file.lastIndexOf('\\'));
        String name = file.substring(slash + 1);
        return name.isBlank() ? "Файл не выбран" : name.substring(0, Math.min(160, name.length()));
    }

    private int left(int i) { return x + g.dp(switch (i) {case 0 -> 16; case 1 -> 148; case 2 -> 280; default -> 308;}); }
    private int top(int i) { return y + g.dp(i == 3 ? 180 : 102); }
    private int buttonWidth(int i) { return g.dp(i == 3 ? 94 : 122); }

    private boolean inside(int i, double mx, double my) {
        return mx >= left(i) && mx < left(i) + buttonWidth(i) && my >= top(i) && my < top(i) + g.dp(26);
    }

    private void label(DrawContext ctx, UiFont font, String text, int dx, int dy, int w, int color) {
        font.drawBaseline(ctx, textRenderer, font.trim(textRenderer, text, g.dp(w)), x + g.dp(dx),
                font.baselineInBox(y + g.dp(dy), g.dp(20)), color);
    }

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        long now = System.nanoTime();
        float dt = Math.clamp((now - lastFrame) / 1e6f, 0f, 50f);
        lastFrame = now;
        float show = Math.clamp((now - opened) / 150e6f, 0f, 1f);
        float previousScale = UiFont.scale();
        UiFont.setScale(g.u);
        try {
            ctx.fill(0, 0, width, height, Theme.alpha(0, Math.round(120 * show)));
            Theme.panel(ctx, x, y, g.dp(WIDTH), g.dp(HEIGHT), g.radius(Theme.RADIUS), Theme.BACKGROUND);
            label(ctx, UiFont.TITLE_BOLD, "Звук уведомлений", 16, 12, 260, Theme.TEXT);
            String mode = chat.soundMode.is("Off") ? "Выкл" : chat.soundMode.is("Custom") ? "Свой" : "Minecraft";
            label(ctx, UiFont.TAB_BOLD, mode + "  ·  " + Math.round(chat.soundVolume.get()) + "%", 280, 12, 122, Theme.ACCENT);
            label(ctx, UiFont.BODY, "Локальный WAV (PCM) или OGG (Vorbis)  ·  до 2 МБ и 5 секунд", 16, 36, 386, Theme.TEXT_DIM);
            Theme.rounded(ctx, x + g.dp(16), y + g.dp(62), g.dp(386), g.dp(30), g.radius(6), Theme.SURFACE_ALT);
            label(ctx, UiFont.NAME, basename(chat.soundFile.get()), 26, 67, 366, Theme.TEXT);
            for (int i = 0; i < LABELS.length; i++) {
                boolean disabled = busy && i < 3;
                boolean hot = !disabled && inside(i, mx, my);
                hover[i] = Math.clamp(hover[i] + (hot ? dt : -dt) / 120f, 0f, 1f);
                int l = left(i), t = top(i), w = buttonWidth(i), h = g.dp(26);
                int fill = Theme.mix(Theme.SURFACE, Theme.ACCENT, (i == 3 ? .14f : 0f) + .1f * hover[i]);
                Theme.rounded(ctx, l, t, w, h, g.radius(6), fill);
                Theme.border(ctx, l, t, w, h, g.radius(6), i == 3 ? Theme.ACCENT : Theme.mix(Theme.BORDER, Theme.ACCENT, hover[i]));
                UiFont.TAB_BOLD.drawCenteredY(ctx, textRenderer,
                        UiFont.TAB_BOLD.trim(textRenderer, LABELS[i], w - 2 * g.cardPad), l + w / 2, t + h / 2,
                        disabled ? Theme.TEXT_DIM : i == 3 ? Theme.ACCENT : Theme.TEXT);
            }
            String error = ClientChatNotifications.error();
            label(ctx, UiFont.BODY, error.isEmpty() ? status : error, 16, 136, 386,
                    failed || !error.isEmpty() ? Theme.WARNING : Theme.TEXT_DIM);
            label(ctx, UiFont.SMALL, "Файл не отправляется в чат", 16, 183, 270, Theme.TEXT_DIM);
        } finally { UiFont.setScale(previousScale); }
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) {
            for (int i = 0; i < LABELS.length; i++) {
                if (!inside(i, click.x(), click.y())) continue;
                if (i == 3) close();
                else if (!busy) {
                    if (i == 0) choose(null);
                    if (i == 1) {
                        failed = false;
                        status = chat.soundMode.is("Off") || chat.soundVolume.get() == 0
                                ? "Сначала включите звук и задайте громкость." : "";
                        ClientChatNotifications.preview(chat);
                    }
                    if (i == 2) apply("", "Minecraft");
                }
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    private static String dialog() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var filters = stack.pointers(stack.UTF8("*.wav"), stack.UTF8("*.ogg"));
            return TinyFileDialogs.tinyfd_openFileDialog("ClientChat · WAV / OGG", "", filters, "WAV / OGG", false);
        }
    }

    private void choose(String dropped) {
        if (busy || !CHOOSER.compareAndSet(false, true)) return;
        ClientChatNotifications.endPreview();
        int id = ++request;
        busy = true;
        failed = false;
        status = "Выбор и проверка файла…";
        String prior = chat.soundFile.get(), priorMode = chat.soundMode.get();
        Thread.ofPlatform().daemon().name("ClientChat file chooser").start(() -> {
            String picked = null;
            boolean invalid = false;
            try {
                picked = dropped == null ? dialog() : dropped;
                if (picked != null) ClientChatAudio.load(picked);
            } catch (Exception | LinkageError e) { invalid = true; }
            finally { CHOOSER.set(false); }
            String result = picked;
            boolean bad = invalid;
            client.execute(() -> {
                if (request != id || client.currentScreen != this) return;
                busy = false;
                status = "";
                if (!prior.equals(chat.soundFile.get()) || !priorMode.equals(chat.soundMode.get())) return;
                if (bad) {
                    failed = true;
                    status = "Не удалось прочитать файл. Нужен WAV PCM или OGG Vorbis, до 2 МБ и 5 с.";
                } else if (result != null) apply(result, "Custom");
            });
        });
    }

    @Override public void onFilesDropped(List<Path> paths) {
        if (paths.size() == 1) choose(paths.getFirst().toString());
    }

    private void apply(String file, String mode) {
        ClientChatNotifications.endPreview();
        chat.soundFile.set(file);
        chat.soundMode.set(mode);
        failed = false;
        status = file.isEmpty() ? "Восстановлен стандартный звук Minecraft." : "Файл выбран. Нажмите «Прослушать» для проверки.";
        if (CheatClient.CONFIG != null) CheatClient.CONFIG.save();
    }

    @Override public void removed() {
        ++request;
        busy = false;
        ClientChatNotifications.endPreview();
        super.removed();
    }
    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
