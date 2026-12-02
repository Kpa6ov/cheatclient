package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Media player in the shape of an Android dynamic island: a pill near the top of the
 * screen with the current track. Windows media sessions are read by a small PowerShell
 * helper, because the mod itself has no native bridge.
 */
public class MediaPlayer extends HudWidget {
    private final com.he.cheatclient.setting.TextSetting appFilter =
            add(new com.he.cheatclient.setting.TextSetting("App Filter", "yandex"));
    private final BoolSetting expanded = add(new BoolSetting("Expanded", true));
    private final BoolSetting controls = add(new BoolSetting("Keys", true));
    private final NumberSetting width = add(new NumberSetting("Width", 190, 120, 320, 10));
    private final KeybindSetting pause = add(new KeybindSetting("Pause Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting next = add(new KeybindSetting("Next Key", GLFW.GLFW_KEY_UNKNOWN));

    private Process helper;
    private String title = "";
    private String artist = "";
    private String status = "";
    private long lastRead;
    private boolean pauseWasDown;
    private boolean nextWasDown;

    public MediaPlayer() {
        super("MediaPlayer", "Плеер-островок: трек, исполнитель, пауза и переключение", 0, -110);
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
        startHelper();
    }

    @Override
    public void onDisable() {
        stopHelper();
    }

    private void startHelper() {
        stopHelper();
        try {
            Path script = directory().resolve("media.ps1");
            Files.writeString(script, SCRIPT, StandardCharsets.UTF_8);
            ProcessBuilder builder = new ProcessBuilder("powershell", "-NoProfile",
                    "-ExecutionPolicy", "Bypass", "-File", script.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD);
            builder.environment().put("CHEATCLIENT_MEDIA_FILTER",
                    appFilter.get() == null ? "" : appFilter.get().trim());
            helper = builder.start();
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("Media helper failed to start", exception);
        }
    }

    private void stopHelper() {
        if (helper != null) {
            helper.destroyForcibly();
            helper = null;
        }
    }

    public int widgetWidth() {
        return width.get().intValue();
    }

    public int widgetHeight() {
        return expanded.get() ? 30 : 18;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        int w = widgetWidth();
        int h = widgetHeight();
        int x = mc.getWindow().getScaledWidth() / 2 - w / 2 + offsetX();
        int y = screenY() + (preview ? 0 : 0);
        if (!preview) {
            refresh();
            pollKeys();
        }
        String track = preview ? "Midnight City" : (title.isEmpty() ? "нет трека" : title);
        String sub = preview ? "M83" : (artist.isEmpty() ? (status.isEmpty() ? "—" : status) : artist);
        String state = preview ? "PLAY" : (status.equalsIgnoreCase("playing") ? "PLAY" : "PAUSE");

        Theme.rounded(context, x, y, w, h, h / 2, 0x990B0C10);
        Theme.border(context, x, y, w, h, h / 2, 0x33FFFFFF);
        com.he.cheatclient.gui.HudStyle.drawIcon(context, x + 8, y + (h - 9) / 2,
                com.he.cheatclient.gui.HudStyle.Icon.MEDIA, Theme.ACCENT);
        var tr = MinecraftClient.getInstance().textRenderer;
        if (expanded.get()) {
            UiFont.SMALL.draw(context, tr, track, x + 12, y + 6, Theme.TEXT);
            UiFont.SMALL.draw(context, tr, sub, x + 12, y + 17, Theme.TEXT_DIM);
            UiFont.SMALL_BOLD.drawRight(context, tr, state, x + w - 10, y + 11, Theme.ACCENT);
        } else {
            UiFont.SMALL.draw(context, tr, track + " · " + sub, x + 12, y + 5, Theme.TEXT);
        }
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        if (now - lastRead < 500L) {
            return;
        }
        lastRead = now;
        Path state = directory().resolve("media.txt");
        try {
            if (Files.notExists(state)) {
                return;
            }
            var lines = Files.readAllLines(state, StandardCharsets.UTF_8);
            if (lines.size() >= 3) {
                title = lines.get(0).trim();
                artist = lines.get(1).trim();
                status = lines.get(2).trim();
            }
        } catch (IOException ignored) {
        }
    }

    private void pollKeys() {
        if (!controls.get() || mc.getWindow() == null) {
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
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            $asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() |
                Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 } | Select-Object -First 1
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
                    if ($session -ne $null) {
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
                        [System.IO.File]::WriteAllText($state, $text, (New-Object System.Text.UTF8Encoding($false)))
                    }
                } catch { }
                Start-Sleep -Milliseconds 700
            }
            """;
}
