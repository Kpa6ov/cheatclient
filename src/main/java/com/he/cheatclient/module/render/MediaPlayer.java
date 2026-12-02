package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.TextSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Compact media pill: a single HudStyle row with the current track and a small
 * play/pause mark. Windows media sessions are read by a small PowerShell helper,
 * because the mod itself has no native bridge. The helper writes media.txt and its
 * output goes to media.log; the mod only reads the file from onTick, never from the
 * render pass, and restarts the helper if it dies.
 */
public class MediaPlayer extends HudWidget {
    private static final long READ_INTERVAL_MS = 500L;
    private static final long RESTART_DELAY_MS = 3000L;
    private static final long LOG_LIMIT_BYTES = 512L * 1024L;
    private static final int MAX_WIDTH = 190;
    private static final int GAP = 2;
    /**
     * Font Awesome play/pause, i.e. the ▶ / ⏸ shapes; Inter (the text font) has no
     * U+23F8, so the mark comes from the bundled FA solid font like the potion icon.
     */
    private static final String MARK_PLAY = "\uF04B";
    private static final String MARK_PAUSE = "\uF04C";

    private final TextSetting appFilter = add(new TextSetting("App Filter", "yandex"));
    private final KeybindSetting pause = add(new KeybindSetting("Pause Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting next = add(new KeybindSetting("Next Key", GLFW.GLFW_KEY_UNKNOWN));

    private Process helper;
    private long lastRead;
    private long lastStart;
    private boolean pauseWasDown;
    private boolean nextWasDown;
    private String title = "";
    private String artist = "";
    private String status = "";
    private int lastWidth = 64;

    public MediaPlayer() {
        super("MediaPlayer", "Плеер-плашка: трек, исполнитель, пауза и переключение", -95, -120);
    }

    private Path directory() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("cheatclient");
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
        }
        return dir;
    }

    @Override
    public void onEnable() {
        resetTrack();
        startHelper();
    }

    @Override
    public void onDisable() {
        stopHelper();
        resetTrack();
    }

    @Override
    public void onTick() {
        // File polling and key reads happen here, off the render pass.
        long now = System.currentTimeMillis();
        if (helper == null || !helper.isAlive()) {
            if (now - lastStart >= RESTART_DELAY_MS) {
                startHelper();
            }
        }
        pollKeys();
        refresh(now);
    }

    private void startHelper() {
        stopHelper();
        lastStart = System.currentTimeMillis();
        Path dir = directory();
        Path script = dir.resolve("media.ps1");
        Path log = dir.resolve("media.log");
        Path state = dir.resolve("media.txt");
        try {
            Files.writeString(script, SCRIPT, StandardCharsets.UTF_8);
            // A leftover file would show a stale track until the helper writes again.
            Files.deleteIfExists(state);
            resetTrack();
            if (Files.exists(log) && Files.size(log) > LOG_LIMIT_BYTES) {
                Files.delete(log);
            }
            ProcessBuilder builder = new ProcessBuilder("powershell", "-NoProfile",
                    "-ExecutionPolicy", "Bypass", "-File", script.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
            builder.environment().put("CHEATCLIENT_MEDIA_FILTER", filter());
            helper = builder.start();
        } catch (IOException exception) {
            helper = null;
            CheatClient.LOGGER.warn("Media helper failed to start", exception);
        }
    }

    private String filter() {
        String value = appFilter.get();
        return value == null ? "" : value.trim();
    }

    private void stopHelper() {
        if (helper != null) {
            helper.destroyForcibly();
            helper = null;
        }
    }

    private void resetTrack() {
        title = "";
        artist = "";
        status = "";
    }

    public int widgetWidth() {
        return lastWidth;
    }

    public int widgetHeight() {
        return HudStyle.HEIGHT;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        boolean hasTrack;
        boolean playing;
        String line;
        if (preview) {
            hasTrack = true;
            playing = true;
            line = "♪ Midnight City — M83";
        } else {
            hasTrack = !title.isEmpty();
            playing = "playing".equalsIgnoreCase(status);
            line = hasTrack
                    ? "♪ " + title + (artist.isEmpty() ? "" : " — " + artist)
                    : "нет трека";
        }
        int indicator = hasTrack ? GAP + HudStyle.ICON : 0;
        String shown = UiFont.HUD.trim(tr, line, MAX_WIDTH - HudStyle.PADDING * 2 - indicator);
        int width = HudStyle.PADDING * 2 + UiFont.HUD.width(tr, shown) + indicator;
        width = Math.min(MAX_WIDTH, width);
        lastWidth = width;

        int x = screenX();
        int y = screenY();
        Theme.rounded(context, x, y, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, 0x8A0B0C10);
        Theme.border(context, x, y, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, 0x22FFFFFF);
        int baseline = UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT);
        UiFont.HUD.drawBaseline(context, tr, shown, x + HudStyle.PADDING, baseline, Theme.TEXT);
        if (hasTrack) {
            // FA glyphs keep their own ink box; share the text baseline for the mark.
            UiFont.FA.drawRightBaseline(context, tr, playing ? MARK_PLAY : MARK_PAUSE,
                    x + width - HudStyle.PADDING, baseline,
                    playing ? Theme.ACCENT : Theme.TEXT_DIM);
        }
    }

    private void refresh(long now) {
        if (now - lastRead < READ_INTERVAL_MS) {
            return;
        }
        lastRead = now;
        Path state = directory().resolve("media.txt");
        try {
            if (Files.notExists(state)) {
                resetTrack();
                return;
            }
            byte[] raw = Files.readAllBytes(state);
            if (raw.length == 0) {
                resetTrack();
                return;
            }
            String text = new String(raw, StandardCharsets.UTF_8);
            // The helper writes UTF-8 without a BOM; old or foreign files may carry one.
            if (text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            String[] lines = text.split("\\R", -1);
            String first = lines.length > 0 ? lines[0].trim() : "";
            if (first.isEmpty() || first.equalsIgnoreCase("none")) {
                resetTrack();
                return;
            }
            title = first;
            artist = lines.length > 1 ? lines[1].trim() : "";
            status = lines.length > 2 ? lines[2].trim() : "";
        } catch (IOException ignored) {
            resetTrack();
        }
    }

    private void pollKeys() {
        if (mc.getWindow() == null) {
            return;
        }
        long handle = mc.getWindow().getHandle();
        int pauseKey = pause.get();
        if (pauseKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, pauseKey) == GLFW.GLFW_PRESS;
            if (down && !pauseWasDown) {
                command("playpause");
            }
            pauseWasDown = down;
        }
        int nextKey = next.get();
        if (nextKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, nextKey) == GLFW.GLFW_PRESS;
            if (down && !nextWasDown) {
                command("next");
            }
            nextWasDown = down;
        }
    }

    private void command(String action) {
        try {
            Files.writeString(directory().resolve("media.cmd"), action, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static final String SCRIPT = """
            $ErrorActionPreference = 'SilentlyContinue'
            $dir = Split-Path -Parent $MyInvocation.MyCommand.Path
            $state = Join-Path $dir 'media.txt'
            $cmd = Join-Path $dir 'media.cmd'
            function Save-State([string] $text) {
                [System.IO.File]::WriteAllText($state, $text, (New-Object System.Text.UTF8Encoding($false)))
            }
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            # Pick the generic AsTask[TResult](IAsyncOperation[TResult]) overload: a plain
            # -First 1 also matches AsTask(IAsyncAction), which cannot be made generic.
            $asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() |
                Where-Object { $_.Name -eq 'AsTask' -and $_.IsGenericMethodDefinition -and $_.GetGenericArguments().Count -eq 1 -and $_.GetParameters().Count -eq 1 } |
                Select-Object -First 1
            function Await($op, $type) {
                $task = $asTask.MakeGenericMethod($type).Invoke($null, @($op))
                $task.Wait(2000) | Out-Null
                $task.Result
            }
            $null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
            while ($true) {
                try {
                    $mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
                    $sessions = $mgr.GetSessions()
                    $session = $null
                    $filter = $env:CHEATCLIENT_MEDIA_FILTER
                    if ($filter) {
                        foreach ($candidate in $sessions) {
                            if ($candidate.SourceAppUserModelId -and $candidate.SourceAppUserModelId.ToLower().Contains($filter.ToLower())) { $session = $candidate; break }
                        }
                    }
                    if ($session -eq $null -and $sessions.Count -gt 0) { $session = $sessions[0] }
                    if ($session -eq $null) {
                        if (Test-Path $cmd) { Remove-Item $cmd -Force }
                        Save-State "none`n"
                    } else {
                        $props = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
                        $info = $session.GetPlaybackInfo()
                        $status = 'paused'
                        if ($info.PlaybackStatus -eq 'Playing') { $status = 'playing' }
                        $text = "$($props.Title)`n$($props.Artist)`n$status"
                        if (Test-Path $cmd) {
                            $action = Get-Content $cmd -Raw
                            Remove-Item $cmd -Force
                            if ($action -match 'playpause') { $null = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
                            if ($action -match 'next') { $null = Await ($session.TrySkipNextAsync()) ([bool]) }
                        }
                        Save-State $text
                    }
                } catch { }
                Start-Sleep -Milliseconds 700
            }
            """;
}
