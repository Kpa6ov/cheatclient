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
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Compact media pill. When a track is available it is two HudStyle rows tall: the
 * title on top in bold, the artist below in the dim colour, with the media icon (or the
 * album cover written by the helper) on the left and the play/pause mark on the right.
 * Without a track it falls back to the old one-row "нет трека" pill. Windows media
 * sessions are read by a small PowerShell helper, because the mod itself has no native
 * bridge. The helper writes media.txt and its output goes to media.log; the mod only
 * reads the files from onTick, never from the render pass, and restarts the helper if
 * it dies.
 */
public class MediaPlayer extends HudWidget {
    private static final long READ_INTERVAL_MS = 500L;
    private static final long RESTART_DELAY_MS = 3000L;
    private static final long LOG_LIMIT_BYTES = 512L * 1024L;
    private static final long COVER_RETRY_MS = 1000L;
    private static final int MAX_WIDTH = 190;
    private static final int GAP = 2;
    /** Album cover stays a fixed 16x16 thumb regardless of the source image size. */
    private static final int COVER_SIZE = 16;
    private static final String COVER_FILE = "media-cover.png";
    private static final Identifier COVER_ID = Identifier.of("cheatclient", "media_cover");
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
    private int lastHeight = HudStyle.HEIGHT * 2;
    /** Set while a cover texture is registered under {@link #COVER_ID}. */
    private boolean coverReady;
    private long coverModified = Long.MIN_VALUE;
    private long coverSize = -1L;
    private long lastCoverLoad;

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
        // A cover left from the previous track must not stick to the next one.
        clearCover();
        lastCoverLoad = 0L;
        startHelper();
    }

    @Override
    public void onDisable() {
        stopHelper();
        resetTrack();
        clearCover();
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
        return lastHeight;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        String shownTitle;
        String shownArtist;
        boolean playing;
        if (preview) {
            shownTitle = "Midnight City";
            shownArtist = "M83";
            playing = true;
        } else {
            shownTitle = title;
            shownArtist = artist;
            playing = "playing".equalsIgnoreCase(status);
        }
        int x = screenX();
        int y = screenY();
        if (shownTitle.isEmpty()) {
            renderEmpty(context, tr, x, y);
        } else {
            renderTrack(context, tr, x, y, shownTitle, shownArtist, playing);
        }
    }

    /** One 12px row for the "nothing is playing" state, exactly like the old pill. */
    private void renderEmpty(DrawContext context, TextRenderer tr, int x, int y) {
        String line = UiFont.HUD.trim(tr, "нет трека", MAX_WIDTH - HudStyle.PADDING * 2);
        int width = Math.min(MAX_WIDTH, HudStyle.PADDING * 2 + UiFont.HUD.width(tr, line));
        lastWidth = width;
        lastHeight = HudStyle.HEIGHT;
        Theme.rounded(context, x, y, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, 0x8A0B0C10);
        Theme.border(context, x, y, width, HudStyle.HEIGHT, HudStyle.HEIGHT / 2, 0x22FFFFFF);
        UiFont.HUD.drawBaseline(context, tr, line, x + HudStyle.PADDING,
                UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), Theme.TEXT);
    }

    /** Two 12px rows: bold title on top, dim artist below, icon/cover left, mark right. */
    private void renderTrack(DrawContext context, TextRenderer tr, int x, int y,
                             String titleText, String artistText, boolean playing) {
        int height = HudStyle.HEIGHT * 2;
        int left = coverReady ? COVER_SIZE : HudStyle.ICON;
        String mark = playing ? MARK_PLAY : MARK_PAUSE;
        int markWidth = UiFont.FA.width(tr, mark);
        int textX = x + HudStyle.PADDING + left + GAP;
        // The text gets what the left block, the mark and the paddings leave of MAX_WIDTH.
        int textMax = Math.max(0, MAX_WIDTH - (HudStyle.PADDING + left + GAP)
                - (GAP + markWidth + HudStyle.PADDING));
        String shownTitle = UiFont.HUD_BOLD.trim(tr, titleText, textMax);
        String shownArtist = UiFont.HUD.trim(tr, artistText, textMax);
        int content = Math.max(UiFont.HUD_BOLD.width(tr, shownTitle),
                UiFont.HUD.width(tr, shownArtist));
        int width = Math.min(MAX_WIDTH,
                HudStyle.PADDING * 2 + left + GAP * 2 + content + markWidth);
        lastWidth = width;
        lastHeight = height;

        Theme.rounded(context, x, y, width, height, height / 2, 0x8A0B0C10);
        Theme.border(context, x, y, width, height, height / 2, 0x22FFFFFF);
        if (coverReady) {
            // The stored texture is already COVER_SIZE x COVER_SIZE, so it is drawn 1:1.
            context.drawTexture(RenderPipelines.GUI_TEXTURED, COVER_ID,
                    x + HudStyle.PADDING, y + (height - COVER_SIZE) / 2, 0.0f, 0.0f,
                    COVER_SIZE, COVER_SIZE, COVER_SIZE, COVER_SIZE,
                    COVER_SIZE, COVER_SIZE, 0xFFFFFFFF);
        } else {
            // HudStyle.drawIcon centres the glyph inside one HEIGHT row; centre that row
            // in the tall pill instead of keeping the icon on the title line.
            HudStyle.drawIcon(context, x + HudStyle.PADDING - 2,
                    y + (height - HudStyle.HEIGHT) / 2, HudStyle.Icon.MEDIA, Theme.ACCENT);
        }
        UiFont.HUD_BOLD.drawBaseline(context, tr, shownTitle, textX,
                UiFont.HUD_BOLD.baselineInBox(y, HudStyle.HEIGHT), Theme.TEXT);
        UiFont.HUD.drawBaseline(context, tr, shownArtist, textX,
                UiFont.HUD.baselineInBox(y + HudStyle.HEIGHT, HudStyle.HEIGHT), Theme.TEXT_DIM);
        UiFont.FA.drawRightBaseline(context, tr, mark, x + width - HudStyle.PADDING,
                UiFont.HUD.baselineInBox(y, height),
                playing ? Theme.ACCENT : Theme.TEXT_DIM);
    }

    /**
     * The media helper may drop an album thumbnail next to media.txt. It is uploaded
     * only when the file stamp changes, and any failure falls back to the MEDIA glyph,
     * so a broken or half-written PNG can never break the HUD.
     */
    private void refreshCover(long now) {
        Path file = directory().resolve(COVER_FILE);
        long modified;
        long size;
        try {
            if (Files.notExists(file)) {
                clearCover();
                return;
            }
            modified = Files.getLastModifiedTime(file).toMillis();
            size = Files.size(file);
        } catch (IOException exception) {
            clearCover();
            return;
        }
        if (modified == coverModified && size == coverSize) {
            return;
        }
        // A helper that rewrites the file every poll must not upload a texture every tick.
        if (now - lastCoverLoad < COVER_RETRY_MS) {
            return;
        }
        lastCoverLoad = now;
        loadCover(file, modified, size);
    }

    private void loadCover(Path file, long modified, long size) {
        coverModified = modified;
        coverSize = size;
        try {
            BufferedImage source = ImageIO.read(file.toFile());
            if (source == null) {
                throw new IOException("Unsupported cover image");
            }
            BufferedImage scaled = new BufferedImage(COVER_SIZE, COVER_SIZE,
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = scaled.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                        RenderingHints.VALUE_RENDER_QUALITY);
                graphics.drawImage(source, 0, 0, COVER_SIZE, COVER_SIZE, null);
            } finally {
                graphics.dispose();
            }
            NativeImage image = new NativeImage(NativeImage.Format.RGBA,
                    COVER_SIZE, COVER_SIZE, false);
            for (int py = 0; py < COVER_SIZE; py++) {
                for (int px = 0; px < COVER_SIZE; px++) {
                    image.setColorArgb(px, py, scaled.getRGB(px, py));
                }
            }
            NativeImageBackedTexture texture;
            try {
                texture = new NativeImageBackedTexture(
                        () -> "cheatclient media cover", image);
            } catch (RuntimeException exception) {
                image.close();
                throw exception;
            }
            try {
                mc.getTextureManager().registerTexture(COVER_ID, texture);
            } catch (RuntimeException exception) {
                texture.close();
                throw exception;
            }
            coverReady = true;
        } catch (IOException | RuntimeException exception) {
            clearCover();
            // Remember the failed stamp so a corrupt file is retried only after it changes.
            coverModified = modified;
            coverSize = size;
            CheatClient.LOGGER.warn("Media cover failed to load from {}", file, exception);
        }
    }

    private void clearCover() {
        coverModified = Long.MIN_VALUE;
        coverSize = -1L;
        if (!coverReady) {
            return;
        }
        coverReady = false;
        try {
            mc.getTextureManager().destroyTexture(COVER_ID);
        } catch (RuntimeException ignored) {
            // The texture manager may already be shutting down.
        }
    }

    private void refresh(long now) {
        if (now - lastRead < READ_INTERVAL_MS) {
            return;
        }
        lastRead = now;
        refreshCover(now);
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
