package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.TextSetting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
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
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Media panel in the mockup geometry: a 9.5px bold title above, a dim 8.5px artist below,
 * a 4px progress bar and an 8.5px timecode; the 33x33 album cover written by the helper
 * (or the MEDIA glyph when there is none) sits on the left and the play/pause mark on the
 * right. Without a track it falls back to the one-row "нет трека" pill.
 *
 * <p>The cover is downscaled once through ImageIO to a {@value #COVER_CACHE}px square
 * and drawn at {@value #COVER_DRAW}px, i.e. one texture pixel per physical pixel at GUI
 * scale 2. The panel height depends only on whether that cover exists, never on the
 * timeline: {@value #HEIGHT_WITH_COVER}px with a cover and {@value #HEIGHT_NO_COVER}px
 * without, so a helper that briefly reports 0/0 cannot make the widget jump.
 *
 * <p>Windows media sessions are read by a small PowerShell helper, because the mod
 * itself has no native bridge. The helper writes media.txt (title, artist, status,
 * position, duration), an optional album cover (media-cover.png) and its output goes to
 * media.log; the mod only reads the files from onTick, never from the render pass, and
 * restarts the helper if it dies. The state is also read synchronously from onEnable
 * (and forced once more on the first tick), so a world entered while media.txt already
 * holds a track shows it immediately instead of waiting for the first 250 ms poll.
 * The helper also stops stale copies of itself left by earlier client runs: such an
 * older build keeps rewriting media.txt in the old three-line format and used to make
 * the timecode fall back to "--:--" several times a second. Copies are only replaced when
 * they belong to the same client (same {@code -Token}) or when they are demonstrably dead
 * (older than 30 s and their heartbeat file is stale), so a second running client keeps
 * its own live helper instead of the two killing each other on every start.
 *
 * <p>The helper keeps one SMTC session manager and one media session while they work,
 * because a fresh {@code RequestAsync} manager request was measured at 2-7 s per call on
 * the target machine: re-creating it every poll made a track switch look 4-6 s late even
 * though the mod itself polled fast enough. They are not kept through a failure, however:
 * every WinRT call is bounded (2 s for the metadata fetch) and after a timeout the cached
 * manager and session are dropped and rebuilt, because the objects left behind by a timed
 * out call only produced empty metadata samples and a ~10 s loop. The helper writes
 * media.txt every {@link #READ_INTERVAL_MS} and logs its own loop time ("loop 12ms") to
 * media.log once every five seconds, so a regression shows up as a measured number.
 *
 * <p>An empty title/artist sample is never written over known values: the helper keeps the
 * last good track and logs the reason ("props-timeout" / "props-empty") to media.log, and
 * the mod itself also keeps the track on screen when an older helper wrote an empty title
 * next to a real timeline.
 *
 * <p>Yandex Music reports a frozen SMTC position, so while the reported position does
 * not move the timecode is driven by a local clock: the last reported position plus the
 * wall-clock seconds elapsed since it last changed. A moving SMTC position always wins.
 */
public class MediaPlayer extends HudWidget {
    /**
     * Poll period for media.txt. The helper writes the file on the same 250 ms cadence,
     * so a track switch costs at most this interval on the mod side; the old 500 ms made
     * the change visible roughly half a second later than the helper already had it.
     */
    private static final long READ_INTERVAL_MS = 250L;
    private static final long RESTART_DELAY_MS = 3000L;
    private static final long LOG_LIMIT_BYTES = 512L * 1024L;
    private static final long COVER_RETRY_MS = 1000L;
    /**
     * After a (re)start the helper needs a moment for PowerShell, WinRT and its first
     * poll. During that window a leftover media.txt from the previous run may be shown,
     * so entering a world starts with the real track instead of "--:--"; after the
     * window a state file older than the helper start is treated as stale and dropped.
     */
    private static final long HELPER_GRACE_MS = 3000L;
    /** A position frozen for this long while playing is replaced by the local clock. */
    private static final long FROZEN_POSITION_MS = 3000L;
    /** Two helper samples closer than this carry the same (frozen) SMTC timestamp. */
    private static final double POSITION_EPSILON = 0.05;
    /**
     * Media panel geometry from the HTML constructor ("mediaWidth", "coverSize",
     * "coverInset", "mediaGap", "panelRadius", "barHeight" and the text sizes). The panel
     * is a fixed 218 px wide so the layout does not shift with the track title.
     */
    private static final int MEDIA_WIDTH = 218;
    /** Gap between the cover block, the text column and the mark/time column ("mediaGap"). */
    private static final int GAP = 5;
    /** Height of the title row: HUD_TITLE is 9.5 px, so a 12 px row centres its caps. */
    private static final int TITLE_ROW = 12;
    /** Height of the artist row: HUD is 8.5 px, so an 11 px row centres its caps. */
    private static final int ARTIST_ROW = 11;
    /** Two text rows: the bold title above, the dim artist below. */
    private static final int TRACK_HEIGHT = TITLE_ROW + ARTIST_ROW;
    /** Progress bar thickness ("barHeight"). */
    private static final int PROGRESS_HEIGHT = 4;
    private static final int TIME_ROW_HEIGHT = 12;
    /**
     * The cover is cached downscaled to twice its drawn size ("coverSize"), so at GUI
     * scale 2 the drawn 33 px cover is a 1:1 match of the 66 px texture.
     */
    private static final int COVER_DRAW = 33;
    private static final int COVER_CACHE = COVER_DRAW * 2;
    /** Panel radius from the mockup ("panelRadius"); not a capsule. */
    private static final int COVER_RADIUS = 7;
    /**
     * Panel height with the album cover: the 33x33 cover drawn on the 3 px padding line,
     * i.e. exactly 33 + 3 + 3 = 39 px, the same 3 px inset on every side.
     */
    private static final int HEIGHT_WITH_COVER = COVER_DRAW + HudStyle.PADDING * 2;
    /**
     * Panel height without a cover: the two text rows plus the bar, with the timecode on
     * the artist row, so the timeline still shows without a jumping pill.
     */
    private static final int HEIGHT_NO_COVER = TRACK_HEIGHT + PROGRESS_HEIGHT + 2;
    /** How far one Seek Back / Seek Forward key press moves the position. */
    private static final double SEEK_STEP_SECONDS = 10.0;
    /**
     * Click zones of the panel in the ClickGUI, in GUI pixels: the 33 px cover block
     * (plus its 3 px inset) toggles play/pause and the last 20 px skip the track.
     */
    private static final int COVER_CLICK_WIDTH = HudStyle.PADDING + COVER_DRAW;
    private static final int NEXT_CLICK_WIDTH = 20;
    /** Shown instead of the clock when the helper has no timeline for the track. */
    private static final String TIME_PLACEHOLDER = "--:--";
    private static final String STATE_FILE = "media.txt";
    private static final String LOG_FILE = "media.log";
    private static final String COVER_FILE = "media-cover.png";
    /**
     * Commands go to a per-session file (media-&lt;token&gt;.cmd) instead of one shared
     * media.cmd, so a stale helper left by an earlier client run cannot eat a key press
     * meant for the helper this session started.
     */
    private static final String CMD_FILE_PREFIX = "media-";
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
    private final KeybindSetting prev = add(new KeybindSetting("Prev Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting seekBack = add(new KeybindSetting("Seek Back Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting seekForward = add(new KeybindSetting("Seek Forward Key", GLFW.GLFW_KEY_UNKNOWN));

    private Process helper;
    /** Unique suffix for this session's command file, also handed to the helper. */
    private final String commandToken = Long.toHexString(System.nanoTime());
    private long lastRead;
    private long lastStart;
    /** Wall-clock millis when the current helper process was launched. */
    private long helperStartAt;
    /** Set once the running helper has written a state file newer than its start. */
    private boolean helperWroteState;
    /** Throttles helper failure warnings: one message per minute is enough to be useful. */
    private long lastHelperLogAt;
    /** The helper log path of the current run, for the restart/failure messages. */
    private String helperLogPath = "";
    /** Set when a leftover state file was dropped because the helper never refreshed it. */
    private boolean staleStateLogged;
    /** Forces the next onTick poll to read the files even inside the poll interval. */
    private boolean refreshOnNextTick;
    private boolean pauseWasDown;
    private boolean nextWasDown;
    private boolean prevWasDown;
    private boolean seekBackWasDown;
    private boolean seekForwardWasDown;
    private String title = "";
    private String artist = "";
    private String status = "";
    /**
     * Baseline playback position in seconds (the last value the helper reported, or the
     * value the local clock was reset to) and the wall-clock millis of that baseline.
     * When the SMTC position stays frozen for {@link #FROZEN_POSITION_MS} while playing,
     * the shown timecode becomes this baseline plus the time elapsed since.
     */
    private double positionSeconds;
    private long positionAt;
    /** Track length in seconds; zero when SMTC has no timeline. */
    private double durationSeconds;
    /** Last value actually read from media.txt, used to notice a moving SMTC position. */
    private double lastReportedPosition = -1.0;
    private int lastWidth = 64;
    private int lastHeight = HEIGHT_NO_COVER;
    /** Set while a cover texture is registered under {@link #COVER_ID}. */
    private boolean coverReady;
    private long coverModified = Long.MIN_VALUE;
    private long coverSize = -1L;
    private long lastCoverLoad;
    /** Set once an empty-title sample was reported for a known track, so it logs once. */
    private boolean emptyTitleLogged;

    public MediaPlayer() {
        super("MediaPlayer", "Плеер-плашка: трек, исполнитель, пауза и переключение", -95, -120);
        // The helper runs as a separate process and the JVM does not kill it on exit.
        // Without this hook every closed (or killed) client left a helper behind; those
        // leftovers keep polling the same media session and older builds rewrite
        // media.txt in the old three-line format, which made the clock show "--:--".
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(this::stopHelper,
                    "cheatclient-media-helper-stop"));
        } catch (IllegalStateException ignored) {
            // The JVM is already shutting down.
        }
    }

    private Path directory() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("cheatclient");
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
        }
        return dir;
    }

    private Path stateFile() {
        return directory().resolve(STATE_FILE);
    }

    private Path logFile() {
        return directory().resolve(LOG_FILE);
    }

    /** Per-session command file, so a leftover helper cannot steal this session's keys. */
    private Path commandFile() {
        return directory().resolve(CMD_FILE_PREFIX + commandToken + ".cmd");
    }

    @Override
    public void onEnable() {
        resetTrack();
        // A cover left from the previous track must not stick to the next one.
        clearCover();
        lastCoverLoad = 0L;
        startHelper();
        // Read the media.txt that is already on disk right now: entering a world must
        // show the current track and its timecode immediately, not after the first
        // 500 ms poll and not only once the freshly started helper writes again.
        refresh(System.currentTimeMillis(), true);
        // Read once more on the very first tick, because the new helper can write its
        // first sample before the next regularly scheduled poll is due.
        refreshOnNextTick = true;
    }

    @Override
    public void onDisable() {
        stopHelper();
        deleteCommand();
        resetTrack();
        clearCover();
        refreshOnNextTick = false;
    }

    @Override
    public void onTick() {
        // File polling and key reads happen here, off the render pass. The client tick
        // (and with it this method) also runs while a screen is open, so the raw GLFW
        // polling in pollKeys() still catches the media keys over the ClickGUI.
        long now = System.currentTimeMillis();
        ensureHelper(now);
        pollKeys(now);
        boolean force = refreshOnNextTick;
        refreshOnNextTick = false;
        refresh(now, force);
    }

    /**
     * Restarts the helper when it is gone and reports a dead or never starting helper in
     * the log, so a broken media bridge is visible in latest.log instead of a silently
     * empty widget.
     */
    private void ensureHelper(long now) {
        if (helper != null && helper.isAlive()) {
            return;
        }
        if (helper != null) {
            // The process is gone: report it once, then let the restart below take over.
            logHelperProblem("Media helper exited (code {}); restarting in {} ms. Media log: {}",
                    exitCode(helper), RESTART_DELAY_MS, helperLogPath);
            if (!helperWroteState) {
                // It started but never produced a sample: the widget must not keep the
                // previous track (or a leftover media.txt) on screen.
                resetTrack();
                deleteState();
            }
        }
        if (now - lastStart >= RESTART_DELAY_MS) {
            startHelper();
        }
    }

    /** One warning per minute at most: a dead helper is retried, not spammed into the log. */
    private void logHelperProblem(String message, Object... arguments) {
        long now = System.currentTimeMillis();
        if (now - lastHelperLogAt < 60_000L) {
            return;
        }
        lastHelperLogAt = now;
        CheatClient.LOGGER.warn(message, arguments);
    }

    private static int exitCode(Process process) {
        try {
            return process.exitValue();
        } catch (IllegalThreadStateException ignored) {
            return -1;
        }
    }

    private void startHelper() {
        stopHelper();
        lastStart = System.currentTimeMillis();
        helperStartAt = lastStart;
        helperWroteState = false;
        staleStateLogged = false;
        Path dir = directory();
        Path script = dir.resolve("media.ps1");
        Path log = logFile();
        helperLogPath = log.toString();
        try {
            Files.writeString(script, SCRIPT, StandardCharsets.UTF_8);
            // A command left from a previous helper must not fire twice on restart.
            deleteCommand();
            if (Files.exists(log) && Files.size(log) > LOG_LIMIT_BYTES) {
                Files.delete(log);
            }
            // The token goes on the command line as well as into the environment: the
            // helper scans the command line of other powershell processes to tell which
            // copies belong to this client (same token) and which belong to a second
            // client that must keep its own media bridge alive.
            ProcessBuilder builder = new ProcessBuilder("powershell", "-NoProfile",
                    "-ExecutionPolicy", "Bypass", "-File", script.toString(),
                    "-Token", commandToken)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
            builder.environment().put("CHEATCLIENT_MEDIA_FILTER", filter());
            builder.environment().put("CHEATCLIENT_MEDIA_TOKEN", commandToken);
            helper = builder.start();
        } catch (IOException exception) {
            helper = null;
            // A state file from an earlier run would keep an old track on screen even
            // though no helper can update it; drop it so the pill shows "нет трека".
            deleteState();
            resetTrack();
            logHelperProblem("Media helper failed to start ({}); the media widget now shows "
                            + "'нет трека'. Check that powershell.exe is available and that {} "
                            + "is writable: {}", script, dir, exception.toString());
        }
    }

    private void deleteState() {
        try {
            Files.deleteIfExists(stateFile());
        } catch (IOException ignored) {
        }
    }

    private void deleteCommand() {
        try {
            Files.deleteIfExists(commandFile());
        } catch (IOException ignored) {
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
        positionSeconds = 0.0;
        positionAt = 0L;
        durationSeconds = 0.0;
        lastReportedPosition = -1.0;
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
        double shownPosition;
        double shownDuration;
        if (preview) {
            shownTitle = "Midnight City";
            shownArtist = "M83";
            playing = true;
            // The preview shows the timecode/bar in exactly the "1:23 / 3:45" shape.
            shownPosition = 83.0;
            shownDuration = 225.0;
        } else {
            shownTitle = title;
            shownArtist = artist;
            playing = "playing".equalsIgnoreCase(status);
            // The shown clock may be the SMTC value or the local one when it freezes.
            shownPosition = displayedPosition(System.currentTimeMillis());
            shownDuration = durationSeconds;
        }
        int x = screenX();
        int y = screenY();
        if (shownTitle.isEmpty()) {
            renderEmpty(context, tr, x, y);
        } else {
            renderTrack(context, tr, x, y, shownTitle, shownArtist, playing,
                    shownPosition, shownDuration);
        }
    }

    /** One HudStyle row for the "nothing is playing" state, exactly like the old pill. */
    private void renderEmpty(DrawContext context, TextRenderer tr, int x, int y) {
        String line = UiFont.HUD.trim(tr, "нет трека", MEDIA_WIDTH - HudStyle.PADDING * 2);
        int width = Math.min(MEDIA_WIDTH, HudStyle.PADDING * 2 + UiFont.HUD.width(tr, line));
        lastWidth = width;
        lastHeight = HudStyle.HEIGHT;
        Theme.rounded(context, x, y, width, HudStyle.HEIGHT, HudStyle.RADIUS, 0x8A0B0C10);
        Theme.border(context, x, y, width, HudStyle.HEIGHT, HudStyle.RADIUS, 0x22FFFFFF);
        UiFont.HUD.drawBaseline(context, tr, line, x + HudStyle.PADDING,
                UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), Theme.TEXT);
    }

    /**
     * Text column x inside the media panel. With the cover it is the cover block plus
     * the mockup "mediaGap"; without a cover the MEDIA glyph is measured by the shared
     * HudStyle helper, so the icon-to-text gap is the same as on every other pill.
     */
    private static int trackTextX(int x, boolean hasCover) {
        if (hasCover) {
            return x + HudStyle.PADDING + COVER_DRAW + GAP;
        }
        return HudStyle.textX(x + HudStyle.PADDING,
                HudStyle.iconAdvance(HudStyle.Icon.MEDIA));
    }

    /**
     * Bold 9.5 px title above, dim 8.5 px artist below, the 33x33 cover on the left and
     * the play mark on the right, with the 4 px progress bar and the timecode under the
     * text column. The panel is a fixed {@link #MEDIA_WIDTH} wide and its height only
     * depends on whether the cover exists, never on the timeline, so a helper that
     * reports 0/0 cannot make the widget jump.
     */
    private void renderTrack(DrawContext context, TextRenderer tr, int x, int y,
                             String titleText, String artistText, boolean playing,
                             double position, double duration) {
        boolean hasCover = coverReady;
        boolean hasDuration = duration > 0.0;
        int height = hasCover ? HEIGHT_WITH_COVER : HEIGHT_NO_COVER;
        int width = MEDIA_WIDTH;
        String mark = playing ? MARK_PLAY : MARK_PAUSE;
        int markWidth = UiFont.FA.width(tr, mark);
        int textX = trackTextX(x, hasCover);
        // The text gets what the cover/icon, the mark and the paddings leave of MEDIA_WIDTH.
        int textMax = Math.max(0, width - (textX - x) - (GAP + markWidth + HudStyle.PADDING));
        String timecode = hasDuration
                ? formatTime(position) + " / " + formatTime(duration)
                : TIME_PLACEHOLDER;
        int timecodeWidth = UiFont.HUD.width(tr, timecode);
        String shownTitle = UiFont.HUD_TITLE.trim(tr, titleText, textMax);
        String shownArtist;
        if (hasCover) {
            shownArtist = UiFont.HUD.trim(tr, artistText, textMax);
        } else {
            // The short panel keeps the timecode on the artist row, left of the mark.
            shownArtist = UiFont.HUD.trim(tr, artistText,
                    Math.max(0, textMax - timecodeWidth - GAP));
        }
        lastWidth = width;
        lastHeight = height;

        // Both states are a rounded 7 px rectangle: the capsule radius would cut through
        // the square 33 px cover.
        Theme.rounded(context, x, y, width, height, COVER_RADIUS, 0x8A0B0C10);
        Theme.border(context, x, y, width, height, COVER_RADIUS, 0x22FFFFFF);
        if (hasCover) {
            // The cached texture is COVER_CACHE square and is drawn at COVER_DRAW, i.e.
            // one texel per physical pixel at GUI scale 2. The 39 px panel leaves exactly
            // HudStyle.PADDING on every side of the 33 px cover.
            context.drawTexture(RenderPipelines.GUI_TEXTURED, COVER_ID,
                    x + HudStyle.PADDING, y + HudStyle.PADDING, 0.0f, 0.0f,
                    COVER_DRAW, COVER_DRAW, COVER_CACHE, COVER_CACHE,
                    COVER_CACHE, COVER_CACHE, 0xFFFFFFFF);
        } else {
            // HudStyle.drawIcon centres the glyph inside one HEIGHT row; centre that row
            // in the panel instead of keeping the icon on the title line.
            HudStyle.drawIcon(context, x + HudStyle.PADDING,
                    y + (height - HudStyle.HEIGHT) / 2, HudStyle.Icon.MEDIA, Theme.ACCENT);
        }
        // The text block (title, artist, bar, plus the timecode row when the cover is
        // drawn) is centred vertically, so the cover has the same optical centre as the text.
        int blockHeight = TRACK_HEIGHT + PROGRESS_HEIGHT + (hasCover ? TIME_ROW_HEIGHT : 0);
        int top = y + (height - blockHeight) / 2;
        UiFont.HUD_TITLE.drawBaseline(context, tr, shownTitle, textX,
                UiFont.HUD_TITLE.baselineInBox(top, TITLE_ROW), Theme.TEXT);
        float artistBaseline = UiFont.HUD.baselineInBox(top + TITLE_ROW, ARTIST_ROW);
        UiFont.HUD.drawBaseline(context, tr, shownArtist, textX, artistBaseline, Theme.TEXT_DIM);
        UiFont.FA.drawRightBaseline(context, tr, mark, x + width - HudStyle.PADDING,
                UiFont.HUD.baselineInBox(y, height),
                playing ? Theme.ACCENT : Theme.TEXT_DIM);
        int barY = top + TRACK_HEIGHT;
        drawProgressBar(context, x, barY, width, textX, position, duration);
        if (hasCover) {
            UiFont.HUD.drawBaseline(context, tr, timecode, textX,
                    UiFont.HUD.baselineInBox(barY + PROGRESS_HEIGHT, TIME_ROW_HEIGHT),
                    Theme.TEXT_DIM);
        } else {
            // Right of the artist row but left of the mark, so the two cannot collide.
            UiFont.HUD.drawRightBaseline(context, tr, timecode,
                    x + width - HudStyle.PADDING - markWidth - GAP,
                    artistBaseline, Theme.TEXT_DIM);
        }
    }

    /**
     * 4 px bar under the two text rows: accent fill while the length is known, the
     * bare grey bar otherwise (the "--:--" case must not lose the bar or the row).
     */
    private void drawProgressBar(DrawContext context, int x, int barY, int width,
                                 int textX, double position, double duration) {
        int trackWidth = Math.max(1, x + width - HudStyle.PADDING - textX);
        Theme.rounded(context, textX, barY, trackWidth, PROGRESS_HEIGHT,
                PROGRESS_HEIGHT / 2, 0x22FFFFFF);
        if (duration <= 0.0) {
            return;
        }
        float fraction = (float) Math.max(0.0, Math.min(1.0, position / duration));
        int filled = Math.round(trackWidth * fraction);
        if (filled > 0) {
            Theme.rounded(context, textX, barY, Math.max(PROGRESS_HEIGHT, filled),
                    PROGRESS_HEIGHT, PROGRESS_HEIGHT / 2, Theme.ACCENT);
        }
    }

    /** "1:23" style clock: minutes unpadded, seconds always two digits. */
    private static String formatTime(double seconds) {
        long total = Math.max(0L, Math.round(seconds));
        return String.format(Locale.ROOT, "%d:%02d", total / 60L, total % 60L);
    }

    /**
     * The media helper may drop an album thumbnail next to media.txt. It is downscaled
     * once to {@link #COVER_CACHE}px and uploaded only when the file stamp changes, and
     * any failure falls back to the MEDIA glyph, so a broken or half-written PNG can
     * never break the HUD. A forced refresh (module enabled / first tick) skips the
     * retry delay, so the cover of a track that is already playing is uploaded at once
     * instead of waiting for the next mtime change.
     */
    private void refreshCover(long now, boolean force) {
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
        if (!force && now - lastCoverLoad < COVER_RETRY_MS) {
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
            // Centre-crop to a square first, so a non-square thumbnail is not stretched,
            // then downscale it to the cached COVER_CACHE square with bilinear smoothing
            // instead of uploading the full 150x150 art every track change.
            int side = Math.min(source.getWidth(), source.getHeight());
            int sourceX = (source.getWidth() - side) / 2;
            int sourceY = (source.getHeight() - side) / 2;
            BufferedImage scaled = new BufferedImage(COVER_CACHE, COVER_CACHE,
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = scaled.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                        RenderingHints.VALUE_RENDER_QUALITY);
                graphics.drawImage(source, 0, 0, COVER_CACHE, COVER_CACHE,
                        sourceX, sourceY, sourceX + side, sourceY + side, null);
            } finally {
                graphics.dispose();
            }
            NativeImage image = new NativeImage(NativeImage.Format.RGBA,
                    COVER_CACHE, COVER_CACHE, false);
            for (int py = 0; py < COVER_CACHE; py++) {
                for (int px = 0; px < COVER_CACHE; px++) {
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
            // The cached texture is drawn at COVER_DRAW (half its size): linear filtering
            // keeps that downscale smooth on GUI scale 1 and is a 1:1 match at scale 2.
            ((AbstractTextureAccessor) texture).cheatclient$setSampler(
                    RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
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

    /**
     * Reads the helper files and updates the widget. {@code force} skips the poll interval
     * (onEnable and the first tick), so a state file that is already on disk is applied
     * at once instead of waiting up to {@link #READ_INTERVAL_MS}.
     */
    private void refresh(long now, boolean force) {
        if (!force && now - lastRead < READ_INTERVAL_MS) {
            return;
        }
        lastRead = now;
        boolean trackChanged = readState(now);
        // A new track must pick its own cover up on this very refresh, even inside the
        // cover retry window; the stamp check still avoids re-uploading the same art.
        refreshCover(now, force || trackChanged);
    }

    /**
     * Reads media.txt and feeds it into the widget. Returns true when the track itself
     * changed, so the caller can reload the cover immediately.
     */
    private boolean readState(long now) {
        if (helper == null || (!helper.isAlive() && !helperWroteState)) {
            // No usable helper process: never show a track read from a file that nothing
            // updates (a failed start, or a helper that died before its first sample).
            resetTrack();
            return false;
        }
        Path state = stateFile();
        long modified;
        try {
            if (Files.notExists(state)) {
                // No file at all means the helper has no track: the pill shows "нет
                // трека" instead of keeping the previous title on screen.
                resetTrack();
                return false;
            }
            modified = Files.getLastModifiedTime(state).toMillis();
        } catch (IOException exception) {
            resetTrack();
            return false;
        }
        if (modified < helperStartAt && now - helperStartAt > HELPER_GRACE_MS) {
            // The file predates the running helper and was not rewritten within the grace
            // window: the helper is stuck, so the leftover track from an earlier run is
            // not current and must not stay on screen.
            if (!staleStateLogged) {
                staleStateLogged = true;
                CheatClient.LOGGER.warn("Media helper has not written {} yet; the media widget "
                        + "shows 'нет трека'. Media log: {}", STATE_FILE, logFile());
            }
            resetTrack();
            return false;
        }
        if (modified >= helperStartAt) {
            helperWroteState = true;
        }
        byte[] raw;
        try {
            raw = Files.readAllBytes(state);
        } catch (IOException exception) {
            resetTrack();
            return false;
        }
        if (raw.length == 0) {
            // The helper writes the whole file in one go; an empty read is a torn read
            // while it replaces the file. Keep the sample already on screen.
            return false;
        }
        String text = new String(raw, StandardCharsets.UTF_8);
        // The helper writes UTF-8 without a BOM; old or foreign files may carry one.
        if (text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        String[] lines = text.split("\\R", -1);
        String first = lines.length > 0 ? lines[0].trim() : "";
        if (first.isEmpty() && !title.isEmpty() && lines.length > 4
                && parseSeconds(lines, 4) > 0.0) {
            // A sample with an empty title but a real timeline is not "no track": the old
            // helper wrote exactly that when the WinRT metadata call timed out (media.txt
            // showed ""/""/"playing"/0.4/171.1) and the panel dropped to "нет трека"
            // while the music was still playing. Keep the title/artist already on screen
            // and only advance the clock; the helper itself now falls back to the last
            // known values, so this only has to cover files written by an older build.
            if (!emptyTitleLogged) {
                emptyTitleLogged = true;
                CheatClient.LOGGER.warn("Media helper wrote an empty title for a playing track; "
                        + "keeping '{}'. Media log: {}", title, logFile());
            }
            String nextStatus = lines.length > 2 ? lines[2].trim() : "";
            double nextDuration = parseSeconds(lines, 4);
            double nextPosition = parseSeconds(lines, 3);
            if (nextPosition <= 0.0) {
                // A missing position must not rewind the timecode: keep the local clock.
                nextPosition = displayedPosition(now);
            }
            updateClock(title, nextStatus, nextPosition, nextDuration, now);
            return false;
        }
        if (first.isEmpty() || first.equalsIgnoreCase("none")) {
            resetTrack();
            return false;
        }
        String nextTitle = first;
        String nextArtist = lines.length > 1 ? lines[1].trim() : "";
        String nextStatus = lines.length > 2 ? lines[2].trim() : "";
        // Lines 4 and 5 are the position and the track length in seconds. A file written
        // by an older helper has only three lines; such a sample must not blank a
        // timeline the same track already has, otherwise a leftover helper process that
        // still rewrites media.txt makes the timecode flash back to "--:--".
        boolean hasTimeline = lines.length > 4 && !lines[4].trim().isEmpty();
        if (!hasTimeline && durationSeconds > 0.0
                && nextTitle.equals(title) && nextArtist.equals(artist)) {
            return false;
        }
        double nextDuration = hasTimeline ? parseSeconds(lines, 4) : 0.0;
        double nextPosition = hasTimeline ? parseSeconds(lines, 3) : 0.0;
        if (nextDuration <= 0.0) {
            nextPosition = 0.0;
        } else {
            nextPosition = Math.max(0.0, Math.min(nextPosition, nextDuration));
        }
        boolean trackChanged = !nextTitle.equals(title);
        updateClock(nextTitle, nextStatus, nextPosition, nextDuration, now);
        artist = nextArtist;
        return trackChanged;
    }

    /**
     * Feeds one helper sample into the local playback clock.
     *
     * <p>Yandex Music freezes the SMTC position at the start of a track, so a reported
     * value that differs from the previous one becomes the new baseline and the widget
     * trusts the helper again. A value that does not move for
     * {@link #FROZEN_POSITION_MS} leaves the baseline in place while
     * {@link #displayedPosition(long)} adds the elapsed wall-clock seconds. A track
     * change (title or length differs) resets the baseline, and a play/pause change
     * rebases it on the currently shown value, so paused time is never counted.
     */
    private void updateClock(String nextTitle, String nextStatus, double nextPosition,
                             double nextDuration, long now) {
        boolean trackChanged = !title.equals(nextTitle)
                || Math.abs(nextDuration - durationSeconds) > 0.5;
        boolean statusChanged = !status.equalsIgnoreCase(nextStatus);
        if (trackChanged) {
            // New track (or the length appeared/disappeared): the old base is useless.
            positionSeconds = nextPosition;
            positionAt = now;
            lastReportedPosition = nextPosition;
        } else if (Math.abs(nextPosition - lastReportedPosition) > POSITION_EPSILON) {
            // The SMTC position is moving (or was seeked): trust it and restart the timer.
            lastReportedPosition = nextPosition;
            positionSeconds = nextPosition;
            positionAt = now;
        } else if (statusChanged) {
            // Freeze the clock at the value on screen, so pause time is not added later.
            positionSeconds = displayedPosition(now);
            positionAt = now;
        }
        title = nextTitle;
        status = nextStatus;
        durationSeconds = nextDuration;
        if (nextDuration <= 0.0) {
            positionSeconds = 0.0;
        } else {
            positionSeconds = Math.max(0.0, Math.min(positionSeconds, nextDuration));
        }
    }

    /**
     * Playback position to show. While the helper still moves the SMTC position this is
     * exactly that value; once it has been frozen for {@link #FROZEN_POSITION_MS} while
     * playing it is {@code base + (now - baseAt) / 1000}, clamped to the track length.
     * Paused tracks never advance, so a pause always shows the last known position.
     */
    private double displayedPosition(long now) {
        double base = Math.max(0.0, Math.min(positionSeconds, durationSeconds));
        if (durationSeconds <= 0.0 || !"playing".equalsIgnoreCase(status)) {
            return base;
        }
        long frozenFor = now - positionAt;
        if (frozenFor < FROZEN_POSITION_MS) {
            return base;
        }
        return Math.min(durationSeconds, base + frozenFor / 1000.0);
    }

    /** Reads one non-negative finite seconds value from a media.txt line, or zero. */
    private static double parseSeconds(String[] lines, int index) {
        if (index >= lines.length) {
            return 0.0;
        }
        String value = lines[index].trim();
        if (value.isEmpty()) {
            return 0.0;
        }
        try {
            double seconds = Double.parseDouble(value);
            return Double.isFinite(seconds) && seconds > 0.0 ? seconds : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    /**
     * Raw GLFW key read instead of a key callback: this runs from the client tick, which
     * keeps ticking while a screen (the ClickGUI) is open, while vanilla drops key state
     * for the game in that case. That is what makes the media keys work with the GUI open.
     */
    private void pollKeys(long now) {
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
        int prevKey = prev.get();
        if (prevKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, prevKey) == GLFW.GLFW_PRESS;
            if (down && !prevWasDown) {
                command("prev");
            }
            prevWasDown = down;
        }
        int seekBackKey = seekBack.get();
        if (seekBackKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, seekBackKey) == GLFW.GLFW_PRESS;
            if (down && !seekBackWasDown) {
                seekBy(now, -SEEK_STEP_SECONDS);
            }
            seekBackWasDown = down;
        }
        int seekForwardKey = seekForward.get();
        if (seekForwardKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, seekForwardKey) == GLFW.GLFW_PRESS;
            if (down && !seekForwardWasDown) {
                seekBy(now, SEEK_STEP_SECONDS);
            }
            seekForwardWasDown = down;
        }
    }

    /**
     * Moves the position relative to what is on screen. The base is the displayed clock,
     * i.e. the local tick when SMTC froze the reported position, never the raw value just
     * read from media.txt, so a seek always starts from the timecode the player sees.
     */
    private void seekBy(long now, double deltaSeconds) {
        seekTo(displayedPosition(now) + deltaSeconds);
    }

    /**
     * Writes a seek request. The helper converts the seconds to the 100ns ticks that
     * {@code TryChangePlaybackPositionAsync} expects.
     */
    private void seekTo(double seconds) {
        double target = Math.max(0.0, seconds);
        if (durationSeconds > 0.0) {
            target = Math.min(target, durationSeconds);
        }
        command("seek:" + Math.round(target));
    }

    /**
     * Handles a ClickGUI click that landed on the pill. The ClickGUI checks this before
     * any of its own widgets, so a hit is always consumed: the cover block on the left
     * toggles play/pause, the progress bar seeks to the clicked fraction and the last
     * 20px skip to the next track. A click on the rest of the pill is swallowed too, so
     * it never activates a GUI element drawn underneath.
     *
     * @return true when the point is inside the pill, i.e. the click was consumed
     */
    public boolean handleClick(double mouseX, double mouseY, int button) {
        // The HUD only draws with a player in the world; a stale rect from the last
        // session must not swallow menu clicks.
        if (!isEnabled() || mc.player == null || lastWidth <= 0 || lastHeight <= 0) {
            return false;
        }
        int x = screenX();
        int y = screenY();
        int width = lastWidth;
        int height = lastHeight;
        if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height) {
            return false;
        }
        if (button != 0) {
            // Right/middle clicks over the pill are consumed but do nothing.
            return true;
        }
        // The drawn height is the source of truth: HEIGHT_WITH_COVER means the track is
        // rendered with its 33px cover, HEIGHT_NO_COVER is the coverless variant and
        // HudStyle.HEIGHT is the "нет трека" pill.
        boolean hasCover = height == HEIGHT_WITH_COVER;
        if (hasCover && mouseX < x + COVER_CLICK_WIDTH) {
            // The cover sits at x + 3 and is 33px wide; the inset also answers.
            command("playpause");
            return true;
        }
        int textX = trackTextX(x, hasCover);
        int trackWidth = Math.max(1, x + width - HudStyle.PADDING - textX);
        int blockHeight = TRACK_HEIGHT + PROGRESS_HEIGHT + (hasCover ? TIME_ROW_HEIGHT : 0);
        int barY = y + (height - blockHeight) / 2 + TRACK_HEIGHT;
        if (height > HudStyle.HEIGHT && durationSeconds > 0.0
                && mouseX >= textX && mouseX < textX + trackWidth
                && mouseY >= barY - 2 && mouseY < barY + PROGRESS_HEIGHT + 2) {
            double fraction = Math.max(0.0, Math.min(1.0,
                    (mouseX - textX) / (double) trackWidth));
            seekTo(fraction * durationSeconds);
            return true;
        }
        if (mouseX >= x + width - NEXT_CLICK_WIDTH) {
            command("next");
        }
        return true;
    }

    /** Writes one command for this session's helper, which deletes the file when read. */
    private void command(String action) {
        try {
            Files.writeString(commandFile(), action, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static final String SCRIPT = """
            param([string] $Token = '')
            $ErrorActionPreference = 'SilentlyContinue'
            $dir = Split-Path -Parent $MyInvocation.MyCommand.Path
            $state = Join-Path $dir 'media.txt'
            $cover = Join-Path $dir 'media-cover.png'
            # One fixed token per client session names this helper's command and heartbeat
            # files and tells it which other helpers belong to the same client. A helper of
            # another client (another token) is a different media bridge and must stay alive:
            # with two running clients their helpers used to kill each other on every start.
            $token = $Token
            if (-not $token) { $token = $env:CHEATCLIENT_MEDIA_TOKEN }
            if (-not $token) { $token = 'default' }
            $heartbeat = Join-Path $dir ('media-' + $token + '.hb')
            $cmd = Join-Path $dir ('media-' + $token + '.cmd')
            # Written before the takeover below, so a helper started at the same moment
            # already looks alive to the others instead of looking stale.
            try { [System.IO.File]::WriteAllText($heartbeat, [string]$PID) } catch { }
            # A closed or crashed client leaves its helper process behind, because a JVM
            # does not kill its children, and a helper killed in the middle of a WinRT call
            # can leave the shared SMTC broker in a state where every later metadata call
            # hangs until the COM message filter cancels it after ~10 s. Such leftovers are
            # replaced, but only when they are ours (same token) or demonstrably dead: older
            # than 30 s without a heartbeat refresh. A live helper with another token (the
            # second client) keeps running.
            try {
                $scriptPath = $MyInvocation.MyCommand.Path.ToLowerInvariant()
                $self = $PID
                $now = Get-Date
                Get-ChildItem -Path $dir -Filter 'media-*.hb' |
                    Where-Object { (($now - $_.LastWriteTime).TotalSeconds) -gt 30 } |
                    ForEach-Object { Remove-Item -LiteralPath $_.FullName -Force }
                Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" |
                    Where-Object { $_.ProcessId -ne $self -and $_.CommandLine -and $_.CommandLine.ToLowerInvariant().Contains($scriptPath) } |
                    ForEach-Object {
                        $otherToken = ''
                        if ($_.CommandLine -match '-Token\\s+([A-Za-z0-9]+)') { $otherToken = $Matches[1] }
                        $sameToken = ($otherToken -ne '' -and $otherToken -eq $token)
                        $alive = $false
                        if (-not $sameToken -and $otherToken -ne '') {
                            $otherHeartbeat = Join-Path $dir ('media-' + $otherToken + '.hb')
                            if (Test-Path -LiteralPath $otherHeartbeat) {
                                $alive = (($now - (Get-Item -LiteralPath $otherHeartbeat).LastWriteTime).TotalSeconds) -lt 30
                            }
                        }
                        $ageSeconds = ($now - $_.CreationDate).TotalSeconds
                        if ($sameToken -or (($ageSeconds -gt 30) -and (-not $alive))) {
                            Stop-Process -Id $_.ProcessId -Force
                        }
                    }
            } catch { }
            function Save-State([string] $text) {
                [System.IO.File]::WriteAllText($state, $text, (New-Object System.Text.UTF8Encoding($false)))
            }
            # The mod appends this helper's stdout to media.log, so Write-Output is the
            # diagnostic channel: a timeout or an empty metadata sample is logged there
            # together with the reason, so a blank title can be diagnosed from the log.
            function Write-CoverLog([string] $text) {
                Write-Output ('cover ' + (Get-Date -Format 'HH:mm:ss') + ': ' + $text)
            }
            function Write-PropsLog([string] $reason, [string] $title) {
                Write-Output ('props ' + (Get-Date -Format 'HH:mm:ss') + ' ' + $reason + ': metadata title empty, keeping last known [' + $title + ']')
            }
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            # Pick the generic AsTask[TResult](IAsyncOperation[TResult]) overload: a plain
            # -First 1 also matches AsTask(IAsyncAction), which cannot be made generic.
            $asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() |
                Where-Object { $_.Name -eq 'AsTask' -and $_.IsGenericMethodDefinition -and $_.GetGenericArguments().Count -eq 1 -and $_.GetParameters().Count -eq 1 } |
                Select-Object -First 1
            # PowerShell refuses to pass a WinRT RCW (System.__ComObject) to a method with
            # an interface parameter, so the one-argument AsStreamForRead overload is
            # called by reflection. This is the working way to get the thumbnail bytes.
            $asStreamForRead = [System.IO.WindowsRuntimeStreamExtensions].GetMethods() |
                Where-Object { $_.Name -eq 'AsStreamForRead' -and $_.GetParameters().Count -eq 1 } |
                Select-Object -First 1
            # Every WinRT call is bounded so one hung call cannot stall the poll loop. The
            # metadata timeout is 2 s: when the SMTC broker (or the media app behind it) is
            # wedged, a longer bound only stretched one loop to ~10 s. A timeout or a
            # canceled COM call both throw the same marker, so the caller can drop the
            # cached manager and session and rebuild them from scratch.
            function Await($op, $type, $timeoutMs) {
                if (-not $timeoutMs) { $timeoutMs = 2000 }
                try {
                    $task = $asTask.MakeGenericMethod($type).Invoke($null, @($op))
                    $completed = $task.Wait($timeoutMs)
                    if (-not $completed) { throw 'WinRT call timed out' }
                    return $task.Result
                } catch {
                    throw 'WinRT call timed out'
                }
            }
            function Get-Sha256([byte[]] $bytes) {
                $sha = [System.Security.Cryptography.SHA256]::Create()
                try { return [BitConverter]::ToString($sha.ComputeHash($bytes)) } finally { $sha.Dispose() }
            }
            function Save-Cover([byte[]] $bytes) {
                if ($bytes.Length -lt 8) { return }
                # Rewrite only when the picture changed: the mod watches the file stamp
                # and would otherwise re-upload the texture twice a second.
                if (Test-Path $cover) {
                    $old = [System.IO.File]::ReadAllBytes($cover)
                    if ($old.Length -eq $bytes.Length -and (Get-Sha256 $old) -eq (Get-Sha256 $bytes)) { return }
                }
                $tmp = $cover + '.tmp'
                [System.IO.File]::WriteAllBytes($tmp, $bytes)
                Move-Item -LiteralPath $tmp -Destination $cover -Force
            }
            function Update-Cover($props) {
                $thumbnail = $props.Thumbnail
                if ($null -eq $thumbnail) { throw 'no thumbnail in media properties' }
                $coverType = [Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime]
                $stream = Await ($thumbnail.OpenReadAsync()) $coverType 2000
                $net = $asStreamForRead.Invoke($null, @($stream))
                $memory = New-Object System.IO.MemoryStream
                try { $net.CopyTo($memory) } finally { $net.Dispose() }
                $bytes = $memory.ToArray()
                $memory.Dispose()
                Save-Cover $bytes
            }
            $null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
            $coverKey = ''
            $coverDone = $false
            $lastCoverError = ''
            # Last good sample: an empty or timed-out metadata read must never blank the
            # title/artist (the HUD showed "нет трека" while music was playing), and the
            # position/length keep the timecode instead of resetting it to "--:--".
            $lastTitle = ''
            $lastArtist = ''
            $lastStatus = 'paused'
            $position = 0
            $duration = 0
            # Which empty-title reason was logged last, so a stuck player does not spam the
            # log with one "props-timeout" line several times a second.
            $lastPropsLog = ''
            # Loop timing goes to media.log as one "loop 250ms" line every five seconds:
            # that is the measured fact the poll interval was tuned with, not a guess. The
            # line is deliberately not written more often, so the log stays small.
            $clock = [System.Diagnostics.Stopwatch]::StartNew()
            $lastLoopLog = [long]0
            $loopSum = [long]0
            $loopCount = 0
            $loopMax = [long]0
            # The session manager and the media session are created once and kept: a fresh
            # RequestAsync manager call was measured at 2-7 s per call on this machine,
            # which by itself made every track switch seconds late. The session list is
            # re-read only when the cached session is gone (player closed) or every 2 s, so
            # a restarted player is still noticed without paying that cost on every poll.
            # After a timeout both are dropped and recreated: a cached object that survived
            # such a failure stayed unusable and only produced empty metadata samples.
            $manager = $null
            $session = $null
            $sessionRefreshAt = [long]0
            while ($true) {
                $iterStart = $clock.ElapsedMilliseconds
                $managerRequested = $false
                try {
                    if ($null -eq $manager) {
                        $managerRequested = $true
                        $manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]) 2000
                        $managerRequested = $false
                    }
                    $nowMs = $clock.ElapsedMilliseconds
                    if ($null -eq $session -or $nowMs -ge $sessionRefreshAt) {
                        # Materialised into a real array first: the WinRT vector's Count is
                        # not reliably projected, and the old "count = empty" comparison
                        # could skip a session that was actually there.
                        $sessions = @($manager.GetSessions())
                        $picked = $null
                        $filter = $env:CHEATCLIENT_MEDIA_FILTER
                        if ($filter) {
                            foreach ($candidate in $sessions) {
                                if ($candidate.SourceAppUserModelId -and $candidate.SourceAppUserModelId.ToLower().Contains($filter.ToLower())) { $picked = $candidate; break }
                            }
                        }
                        if ($picked -eq $null -and $sessions.Count -gt 0) { $picked = $sessions[0] }
                        $session = $picked
                        $sessionRefreshAt = $nowMs + 2000
                    }
                    # The mod writes one command per key press or GUI click to this
                    # session's own command file. It is read right before the session
                    # check, so an existing session always gets the command even when the
                    # media properties call below fails; the command is never left in the
                    # file to fire twice.
                    $action = ''
                    if (Test-Path $cmd) {
                        $action = Get-Content $cmd -Raw
                        Remove-Item $cmd -Force
                    }
                    if ($session -eq $null) {
                        Save-State "none`n"
                        $lastPropsLog = ''
                    } else {
                        # Transport commands run before the (slow) properties/timeline
                        # fetch, so a seek or a skip still happens if that fetch throws.
                        if ($action) {
                            if ($action -match 'playpause') { $null = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
                            if ($action -match 'prev') { $null = Await ($session.TrySkipPreviousAsync()) ([bool]) }
                            if ($action -match 'next') { $null = Await ($session.TrySkipNextAsync()) ([bool]) }
                            # seek:<seconds> is an absolute jump; the mod sends the
                            # current position +/-10s for the Seek Back / Forward keys.
                            if ($action -match 'seek:\\s*([0-9]+(?:\\.[0-9]+)?)') {
                                $ticks = [long]([double]$Matches[1] * 10000000)
                                $null = Await ($session.TryChangePlaybackPositionAsync($ticks)) ([bool])
                            }
                        }
                        $props = $null
                        $propsReason = ''
                        try {
                            $props = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties]) 2000
                        } catch {
                            $propsReason = 'props-timeout'
                        }
                        $title = ''
                        $artist = ''
                        if ($null -ne $props) {
                            if (-not [string]::IsNullOrWhiteSpace([string]$props.Title)) { $title = [string]$props.Title }
                            if (-not [string]::IsNullOrWhiteSpace([string]$props.Artist)) { $artist = [string]$props.Artist }
                        }
                        if ($title -eq '' -and $propsReason -eq '') { $propsReason = 'props-empty' }
                        if ($title -eq '') {
                            # Never overwrite a known title/artist with an empty sample: a
                            # timeout or an empty property set used to erase a playing
                            # track from the HUD, and media.log now says which reason it was.
                            $title = $lastTitle
                            if ($artist -eq '') { $artist = $lastArtist }
                            if ($propsReason -ne $lastPropsLog) {
                                Write-PropsLog $propsReason $lastTitle
                                $lastPropsLog = $propsReason
                            }
                        } else {
                            $lastTitle = $title
                            if ($artist -eq '') { $artist = $lastArtist } else { $lastArtist = $artist }
                            $lastPropsLog = ''
                        }
                        # Line 4 is the current position and line 5 the track length in
                        # seconds. A failed timeline call keeps the last known values, so
                        # the timecode does not fall back to "--:--" on a transient error.
                        $status = $lastStatus
                        try {
                            $info = $session.GetPlaybackInfo()
                            if ($null -ne $info) { $status = 'paused'; if ($info.PlaybackStatus -eq 'Playing') { $status = 'playing' } }
                            $timeline = $session.GetTimelineProperties()
                            if ($null -ne $timeline) {
                                $position = [Math]::Round(($timeline.Position - $timeline.StartTime).TotalSeconds, 1)
                                $duration = [Math]::Round(($timeline.EndTime - $timeline.StartTime).TotalSeconds, 1)
                                if ($position -lt 0) { $position = 0 }
                                if ($duration -lt 0) { $duration = 0 }
                                if ($duration -gt 0 -and $position -gt $duration) { $position = $duration }
                            }
                        } catch { }
                        $lastStatus = $status
                        $text = "$title`n$artist`n$status`n$position`n$duration"
                        Save-State $text
                        # Title/artist comparison is the cheap "track changed" test; the
                        # thumbnail is the expensive part and is fetched only when that key
                        # changes. Save-Cover hashes the bytes, so identical art never
                        # rewrites the file on later polls, and an empty metadata sample
                        # never deletes the cover of the track that is still on screen.
                        $key = "$title|$artist"
                        if ($null -ne $session) { $key = $key + '|' + $session.SourceAppUserModelId }
                        $keyChanged = $key -ne $coverKey
                        if ($keyChanged) {
                            $coverKey = $key
                            $coverDone = $false
                            $lastCoverError = ''
                        }
                        if (-not $coverDone -and $null -ne $props -and $propsReason -eq '') {
                            try {
                                Update-Cover $props
                                $coverDone = $true
                            } catch {
                                # A missing cover is not fatal: the HUD falls back to the
                                # MEDIA glyph. Drop stale art only when the track itself
                                # changed, log the failure once instead of every poll.
                                if ($keyChanged -and (Test-Path $cover)) { Remove-Item $cover -Force }
                                $message = "$($title): $($_.Exception.Message)"
                                if ($message -ne $lastCoverError) { Write-CoverLog $message }
                                $lastCoverError = $message
                            }
                        }
                        if ($propsReason -eq 'props-timeout') {
                            # A timed-out WinRT call leaves the cached manager/session in a
                            # state where the next call can fail the same way: recreate both
                            # instead of continuing with a dead object.
                            $session = $null
                            $manager = $null
                        }
                    }
                } catch {
                    # Any unhandled WinRT failure: the cached objects are suspect, so both
                    # the session and the manager are rebuilt on the next iteration.
                    if ($managerRequested -and $lastPropsLog -ne 'props-timeout') {
                        Write-PropsLog 'props-timeout' $lastTitle
                        $lastPropsLog = 'props-timeout'
                    }
                    $session = $null
                    $manager = $null
                }
                $iterMs = $clock.ElapsedMilliseconds - $iterStart
                $loopSum += $iterMs
                $loopCount++
                if ($iterMs -gt $loopMax) { $loopMax = $iterMs }
                if ($clock.ElapsedMilliseconds - $lastLoopLog -ge 5000) {
                    $lastLoopLog = $clock.ElapsedMilliseconds
                    Write-Output ('loop ' + $iterMs + 'ms (avg ' + [long]($loopSum / $loopCount) + 'ms, max ' + $loopMax + 'ms, n=' + $loopCount + ')')
                    $loopSum = 0
                    $loopCount = 0
                    $loopMax = 0
                }
                # Half of the track-switch latency is this pause and the other half is the
                # mod's own 250 ms poll. A slow WinRT call must not stack a whole sleep on
                # top of itself: the loop keeps its 250 ms cadence by shrinking the sleep,
                # with a 50 ms floor so a degraded player is still polled repeatedly. After
                # a manager timeout the retry is backed off a little so a wedged broker is
                # not hammered with a new RequestAsync every 250 ms.
                $wait = 250 - $iterMs
                if ($wait -lt 50) { $wait = 50 }
                if ($managerRequested -or $null -eq $manager) { $wait = 750 }
                # This heartbeat tells the other client's helper (and future leftovers)
                # that this process is alive, so a live helper with another token is never
                # mistaken for a stale copy.
                try { [System.IO.File]::WriteAllText($heartbeat, [string]$clock.ElapsedMilliseconds) } catch { }
                Start-Sleep -Milliseconds $wait
            }
            """;
}
