package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.ClientChat;
import com.he.cheatclient.module.misc.Panic;
import com.he.cheatclient.relay.RelayClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Methods other than the file/audio worker run on the Minecraft client thread. */
public final class ClientChatNotifications {
    private static final ClientChatNoticeState STATE = new ClientChatNoticeState();
    private static final ThreadPoolExecutor AUDIO = new ThreadPoolExecutor(0, 1, 15, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), Thread.ofPlatform().daemon().name("ClientChat audio").factory(),
            new ThreadPoolExecutor.DiscardOldestPolicy());
    private static volatile long generation;
    private static PositionedSoundInstance sound;
    private static boolean preview;
    private static String error = "";
    private static String originalFile, originalMode;
    private static double originalVolume;
    private static final String INVALID = "Звук недоступен. Используется Minecraft.";

    private ClientChatNotifications() {}

    private static long now() { return System.nanoTime() / 1_000_000L; }

    private static String reading() {
        return MinecraftClient.getInstance().currentScreen instanceof ClientChatScreen screen
                ? screen.readingRoom() : null;
    }

    private static boolean paused() {
        var panic = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(Panic.class);
        return panic != null && panic.isEnabled();
    }

    /** Called only for live frames, after the relay's duplicate and history filters. */
    public static void incoming(ClientChat chat, RelayClient.Line line) {
        RelayClient relay = RelayClient.INSTANCE;
        if (!chat.isEnabled() || paused() || !relay.connected() || line == null || line.roomId() == null) return;
        refresh();
        boolean member = relay.rooms().stream().anyMatch(r -> r.id().equals(line.roomId()) && r.unread() > 0);
        if (STATE.accept(now(), line.roomId(), line.senderId(), line.id(), relay.selfId(), line.system(),
                member, line.roomId().equals(reading())) && !preview) play(chat, false);
    }

    private static void refresh() {
        if (STATE.empty()) return;
        var relay = RelayClient.INSTANCE;
        var rooms = relay.rooms();
        STATE.update(now(), id -> relay.connected() && rooms.stream().anyMatch(r -> r.id().equals(id) && r.unread() > 0), reading());
        if (STATE.empty() && !preview) stopSound();
    }

    public static void tick(ClientChat chat) {
        if (paused() || (!chat.isEnabled() && !preview)) {
            if (!STATE.empty() || originalMode != null) stop();
            return;
        }
        refresh();
        if (originalMode != null && (!originalMode.equals(chat.soundMode.get())
                || !originalFile.equals(chat.soundFile.get()) || originalVolume != chat.soundVolume.get()
                || (preview && !(MinecraftClient.getInstance().currentScreen instanceof ClientChatSoundScreen))))
            stopSound();
    }

    public static void render(DrawContext ctx, ClientChat chat) {
        var mc = MinecraftClient.getInstance();
        if (!STATE.visible(chat.isEnabled(), mc.player != null, mc.options.hudHidden, paused())) return;
        refresh();
        if (STATE.empty()) return;
        String group = null;
        String id = STATE.onlyRoom();
        if (id != null && !"public".equals(id)) {
            group = RelayClient.INSTANCE.rooms().stream().filter(r -> r.id().equals(id))
                    .map(RelayClient.Room::name).findFirst().orElse("закрытая");
        }
        String label = STATE.label(chat.openKey.isBound() ? chat.openKey.displayValue() : "", group);
        int height = ctx.getScaledWindowHeight();
        int top = ClientChatNoticeState.armorTop(height, Math.max(mc.player.getHealth(), mc.player.getMaxHealth()),
                mc.player.getAbsorptionAmount(), mc.player.getArmor() > 0);
        // Keep clear of the right-hand breath/mount bars and vanilla action text as well.
        if (mc.player.hasVehicle() || mc.player.getAir() < mc.player.getMaxAir()) top = Math.min(top, height - 79);
        drawToast(ctx, label, top, STATE.fade(now()));
    }

    static void drawToast(DrawContext ctx, String label, int armorTop, float fade) {
        if (fade <= 0) return;
        var tr = MinecraftClient.getInstance().textRenderer;
        int sw = ctx.getScaledWindowWidth();
        int max = sw - HudStyle.pillWidth(HudStyle.Icon.BELL, 0) - 12;
        if (max < 1) return;
        String text = UiFont.HUD.trim(tr, label, max);
        String warning = preview ? "" : UiFont.HUD.trim(tr, error, max);
        int width = HudStyle.pillWidth(HudStyle.Icon.BELL, Math.max(UiFont.HUD.width(tr, text), UiFont.HUD.width(tr, warning)));
        int h = HudStyle.HEIGHT * (warning.isEmpty() ? 1 : 2);
        int x = (sw - width) / 2;
        List<ClientChatNoticeState.Obstacle> blocked = new ArrayList<>();
        if (CheatClient.MODULES != null) {
            for (var module : CheatClient.MODULES.all()) {
                if (!module.isEnabled()) continue;
                HudBox box = HudBox.of(module);
                if (box != null) blocked.add(new ClientChatNoticeState.Obstacle(box.x(), box.y(), box.w(), box.h()));
            }
        }
        // Vanilla held-item label occupies the lower centre immediately above the bars.
        blocked.add(new ClientChatNoticeState.Obstacle(sw / 2 - 91, ctx.getScaledWindowHeight() - 69, 182, 20));
        int y = ClientChatNoticeState.top(x, width, h, armorTop, blocked) + Math.round(3 * (1 - fade));
        int alpha = Math.round(fade * 255);
        Theme.rounded(ctx, x, y, width, h, HudStyle.RADIUS, Theme.alpha(Theme.BACKGROUND, Math.round(fade * 220)));
        Theme.border(ctx, x, y, width, h, HudStyle.RADIUS, Theme.alpha(Theme.BORDER, alpha));
        int left = x + HudStyle.PADDING;
        HudStyle.drawIcon(ctx, left, y, HudStyle.Icon.BELL, Theme.alpha(Theme.ACCENT, alpha));
        int tx = HudStyle.textX(ctx, left, HudStyle.Icon.BELL);
        UiFont.HUD.drawBaseline(ctx, tr, text, tx, UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), Theme.alpha(Theme.TEXT, alpha));
        if (!warning.isEmpty()) UiFont.HUD.drawBaseline(ctx, tr, warning, tx,
                UiFont.HUD.baselineInBox(y + HudStyle.HEIGHT, HudStyle.HEIGHT), Theme.alpha(Theme.WARNING, alpha));
    }

    static String error() { return error; }
    static void preview(ClientChat chat) { if (!paused()) play(chat, true); }
    static void endPreview() { if (preview) stopSound(); }
    public static void stop() { STATE.clear(); stopSound(); }

    private static void stopSound() {
        generation++;
        AUDIO.getQueue().clear();
        if (sound != null) {
            MinecraftClient.getInstance().getSoundManager().stop(sound);
            sound = null;
        }
        preview = false;
        originalMode = null;
        error = "";
    }

    private static void play(ClientChat chat, boolean test) {
        stopSound();
        var mc = MinecraftClient.getInstance();
        float volume = chat.soundVolume.ratio();
        if (chat.soundMode.is("Off") || !(volume > 0)) return;
        preview = test;
        originalVolume = chat.soundVolume.get();
        originalMode = chat.soundMode.get();
        String path = originalFile = chat.soundFile.get();
        if (!chat.soundMode.is("Custom")) { standard(volume); return; }
        // GameOptions.getSoundVolume(UI) already includes master volume.
        float gain = volume * mc.options.getSoundVolume(SoundCategory.UI);
        long token = generation;
        AUDIO.execute(() -> {
            try {
                if (token != generation) return;
                ClientChatAudio.Pcm audio = ClientChatAudio.load(path);
                if (gain > 0) ClientChatAudio.play(audio, gain, () -> generation == token);
            } catch (Exception | LinkageError failure) {
                mc.execute(() -> {
                    if (!test) refresh();
                    if (generation != token || paused() || (test ? !(mc.currentScreen instanceof ClientChatSoundScreen)
                            : !chat.isEnabled() || STATE.empty() || !RelayClient.INSTANCE.connected())) return;
                    error = INVALID;
                    standard(volume);
                });
            }
        });
    }

    private static void standard(float volume) {
        sound = PositionedSoundInstance.ui(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 0.5f * volume);
        MinecraftClient.getInstance().getSoundManager().play(sound);
    }
}
