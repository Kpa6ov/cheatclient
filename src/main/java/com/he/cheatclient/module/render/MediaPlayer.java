package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.ClickGuiScreen;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.TextSetting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Media panel laid out exactly like the player the user built in the HTML constructor:
 * the 64x64 album cover on the left, the 9.4 px semibold title and the 9.0 px artist
 * centred on the play/pause button, the 174x8 progress bar at y=41 with the 9.5 px
 * "1:23 / 3:45" timecode to its right on the same line, and the three 20 px transport
 * buttons along the bottom. Those are the 100% numbers; the "Scale" setting (50..200 %,
 * default 75) multiplies all geometry, while the text sizes follow the scale down only
 * to a readable floor, so the player can be resized live from the ClickGUI. The panel
 * width is content-based (rightmost element plus the 5 px inset) and its height scales
 * with the panel, so the layout never jumps with the track, the cover or the timeline.
 *
 * <p>The transport buttons are Material Icons glyphs from the bundled
 * material_icons_outlined.otf: skip_previous U+E045, play_arrow U+E037, pause U+E034 and
 * skip_next U+E044. Each glyph was verified to exist in that font by rendering it, so the
 * Font Awesome fallback (U+F048/U+F04B/U+F04C/U+F051) is not used. The play mark follows
 * the playback state: "playing" shows pause (the click pauses), anything else shows play.
 * Every button is hit as its own scaled icon square, so the centres are exactly the glyph
 * centres; a click on the bar seeks proportionally, and a click on the cover toggles
 * playback. Every other click inside the panel is swallowed, so it can never reach a GUI
 * element drawn underneath.
 *
 * <p>The cover is downscaled once through ImageIO to a {@value #COVER_CACHE}px square
 * and drawn at {@value #COVER_DRAW}px at 100% Scale, i.e. one texture pixel per physical
 * pixel at GUI scale 2. A track change drops the old texture immediately and draws the
 * MEDIA glyph until the helper has written the new picture, so the previous track's art
 * never flashes on the next one; the helper writes the cover after the state file, which
 * is why a cover whose stamp equals the one from the previous track is ignored for
 * {@value #COVER_PENDING_TIMEOUT_MS} ms instead of being trusted.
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
 * wall-clock seconds elapsed since it was anchored. A pause rebases that clock on the
 * exact value that is on screen, so the timecode freezes where it was and a resume
 * continues from the same value; nothing is ever added for the paused interval. A real
 * SMTC position is adopted one second at a time (a difference of at most
 * {@value #MAX_CLOCK_STEP_SECONDS} s per tick), so a re-synced timeline never makes the
 * timecode jump, while a seek moves the shown position at once.
 *
 * <p>The panel is drawn by the HUD pass, i.e. behind an open container screen and its
 * darkening. While a {@link net.minecraft.client.gui.screen.ingame.HandledScreen} is
 * open this widget is skipped there and the screen overlay pass draws it after the
 * complete screen render instead (see {@link #renderOverScreen(DrawContext)}), so the
 * panel keeps the same brightness it has in the world and is not covered by the screen.
 *
 * <p>While the {@link ClickGuiScreen} is open the panel is not drawn at all - neither by
 * the HUD pass nor by an overlay - and it does not claim clicks: over the ClickGUI it
 * covered the window header, the search field and the tabs, which the user never asked
 * for. On every other screen (inventory, chest, ...) it behaves exactly as before.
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
    /** Two helper samples closer than this carry the same (frozen) SMTC timestamp. */
    private static final double POSITION_EPSILON = 0.05;
    /**
     * Largest step the shown timecode may take in one client tick when the local clock and
     * a re-synced SMTC position disagree: a smaller difference is adopted at once, a
     * bigger one is approached at 1 s per tick so the timecode never jumps.
     */
    private static final double MAX_CLOCK_STEP_SECONDS = 1.0;
    /**
     * Base media player geometry from the user's player constructor (logical pixels at
     * 100% Scale, origin at the panel's top-left corner). Everything except the font
     * floor is multiplied by the in-game "Scale" setting / 100, so the player can be
     * resized in the ClickGUI without a rebuild:
     * <pre>
     *   cover   x=5,   y=5,   64x64 (cached at 128x128)
     *   title   y=5,   size 9.4 semibold, centred on the pause button
     *   artist  y=22,  size 9.0,          centred on the pause button
     *   bar     x=74,  y=41,  w=174, h=8
     *   time    x=252, y=39,  size 9.5 (right of the bar, on its line)
     *   buttons x=110, y=49,  size 20, gap 24 (prev / play-pause / next)
     * </pre>
     * The panel width is not fixed at the constructor's 320: it is derived from the
     * rightmost element (bar, timecode or button group) plus the same {@value #PADDING}
     * px inset the cover uses on the left, so there is no dead space on the right. The
     * panel height is 75. The transport row is a 3*20 + 2*24 = 108 px group from x=110
     * to x=218, so its centres are 120 / 164 / 208 and the title/artist lines are
     * centred on the pause button (164).
     */
    private static final int PADDING = 5;
    private static final int PANEL_HEIGHT = 75;
    private static final int PANEL_RADIUS = 9;
    private static final int COVER_X = 5;
    private static final int COVER_Y = 5;
    private static final int COVER_DRAW = 64;
    /**
     * The cover is cached downscaled to twice its 100% drawn size, so at 100% Scale and
     * GUI scale 2 the drawn cover is still a 1:1 match of the 128 px texture.
     */
    private static final int COVER_CACHE = COVER_DRAW * 2;
    /** Placeholder cover tile radius: the mockup's small 2 px radius scaled to 64 px. */
    private static final int COVER_RADIUS = 6;
    /** Progress bar ("bar"): 74 .. 248, the bar left of the timecode. */
    private static final int BAR_X = 74;
    private static final int BAR_Y = 41;
    private static final int BAR_WIDTH = 174;
    private static final int BAR_HEIGHT = 8;
    /** Timecode ("time") right of the bar: x=252 starts 4 px after the bar ends at 248. */
    private static final int TIME_X = 252;
    private static final int TIME_TOP = 39;
    /** First transport button ("buttons.x") and its row ("buttons.y"). */
    private static final int BUTTON_X = 110;
    private static final int BUTTON_TOP = 49;
    private static final int BUTTON_SIZE = 20;
    private static final int BUTTON_GAP = 24;
    /** Top of the title and artist text boxes in the constructor (ascent top line). */
    private static final int TITLE_TOP = 5;
    private static final int ARTIST_TOP = 22;
    /** Default of the in-game Scale setting, in percent. */
    private static final int DEFAULT_SCALE_PERCENT = 75;
    /** Font floor: the panel may shrink, the text stops shrinking below these sizes. */
    private static final float MIN_TITLE_SIZE = 8.5f;
    private static final float MIN_ARTIST_SIZE = 8.0f;
    private static final float MIN_TIME_SIZE = 8.0f;
    /** Text sizes at 100% Scale ("title.size", "artist.size", "time.size"). */
    private static final float BASE_TITLE_SIZE = 9.4f;
    private static final float BASE_ARTIST_SIZE = 9.0f;
    private static final float BASE_TIME_SIZE = 9.5f;

    // ---------------------------------------------------------------------------------
    // Scalable text. UiFont only offers fixed enum sizes, but the player's Scale setting
    // needs 8.0 .. 19.0 px text at runtime, so this widget rasterizes its three strings
    // and its Material Icons glyphs the same way UiFont does: Java2D at the physical
    // pixel size, uploaded as a white texture and tinted when drawn. The cache is keyed
    // by weight, size, GUI scale and string, and evicted textures are destroyed after a
    // short delay so a texture still referenced by the current frame is never freed.
    // ---------------------------------------------------------------------------------
    private static final String FONT_ROOT = "/assets/cheatclient/font/";
    private static final int TEXT_CACHE_LIMIT = 96;
    private static final long TEXT_GC_NANOS = 200_000_000L;
    private static final int FONT_CACHE_LIMIT = 48;
    private static final ArrayDeque<TextGarbage> TEXT_GARBAGE = new ArrayDeque<>();
    private static final Map<String, TextGlyph> TEXT_CACHE =
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, TextGlyph> eldest) {
                    if (size() > TEXT_CACHE_LIMIT) {
                        TEXT_GARBAGE.add(new TextGarbage(eldest.getValue().id(), System.nanoTime()));
                        return true;
                    }
                    return false;
                }
            };
    private static final Map<String, ScaledFont> SCALED_FONTS = new LinkedHashMap<>(64, 0.75f, true);
    private static final Font FONT_MEDIUM = loadTextFont("inter_medium.ttf");
    private static final Font FONT_SEMIBOLD = loadTextFont("inter_semibold.ttf");
    private static final Font FONT_ICONS = loadTextFont("material_icons_outlined.otf");
    private static int nextTextId;

    /** The sample timecode the default panel width is measured with. */
    private static final String DEFAULT_TIMECODE = "1:23 / 3:45";
    /**
     * The default panel width: measured at the default Scale with the sample timecode, so
     * the module can default its Offset X to {@code -width / 2} and stand centred.
     */
    private static final int DEFAULT_WIDTH = defaultPanelWidth();
    private static final int DEFAULT_OFFSET_X = -(DEFAULT_WIDTH / 2);
    /** How far one Seek Back / Seek Forward key press moves the position. */
    private static final double SEEK_STEP_SECONDS = 10.0;


    /** How long a cover equal to the previous track's stamp is ignored on a track change. */
    private static final long COVER_PENDING_TIMEOUT_MS = 1200L;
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
     * Material Icons outlined transport glyphs, verified present in the bundled
     * material_icons_outlined.otf by rendering them; the play/pause mark follows the
     * playback state (playing shows pause). MEDIA is the placeholder drawn on the
     * 64x64 cover tile while the track has no picture yet.
     */
    private static final String GLYPH_PREVIOUS = "\uE045";
    private static final String GLYPH_PLAY = "\uE037";
    private static final String GLYPH_PAUSE = "\uE034";
    private static final String GLYPH_NEXT = "\uE044";
    private static final String GLYPH_MEDIA = "\uE405";

    /** In-game scale of the whole player in percent: geometry, not the readable floor. */
    private final NumberSetting scale = add(new NumberSetting("Scale", DEFAULT_SCALE_PERCENT, 50, 200, 5));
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
     * While playing the shown timecode is this baseline plus the time elapsed since;
     * while paused it is the baseline itself.
     */
    private double positionSeconds;
    private long positionAt;
    /**
     * A real SMTC position the shown clock is gliding towards after a re-sync, in
     * seconds. {@link Double#NaN} means "no re-sync running"; the value is chosen only
     * when the difference to the shown clock exceeds {@link #MAX_CLOCK_STEP_SECONDS}, so
     * the timecode moves by at most one second per tick until it agrees with SMTC.
     */
    private double resyncTarget = Double.NaN;
    /** Track length in seconds; zero when SMTC has no timeline. */
    private double durationSeconds;
    /** Last value actually read from media.txt, used to notice a moving SMTC position. */
    private double lastReportedPosition = -1.0;
    private int lastWidth = DEFAULT_WIDTH;
    private int lastHeight = Math.round(PANEL_HEIGHT * DEFAULT_SCALE_PERCENT / 100f);
    /** Set while a cover texture is registered under {@link #COVER_ID}. */
    private boolean coverReady;
    private long coverModified = Long.MIN_VALUE;
    private long coverSize = -1L;
    private long lastCoverLoad;
    /**
     * Track key (title + artist) of the cover currently drawn. It changes on every track
     * switch, which is what makes the old texture drop at once instead of staying on
     * screen until the helper writes the new picture.
     */
    private String coverTrackKey = "";
    /**
     * Set after a track switch: a cover whose stamp equals the previous track's
     * ({@link #staleCoverModified}/{@link #staleCoverSize}) is not the new one and is
     * ignored until {@link #COVER_PENDING_TIMEOUT_MS} has passed, while the panel draws
     * the MEDIA glyph. The timeout covers the legitimate "identical art" case, where the
     * helper's byte-hash check does not rewrite the file at all.
     */
    private boolean coverPending;
    private long coverPendingAt;
    private long staleCoverModified = Long.MIN_VALUE;
    private long staleCoverSize = -1L;
    /** Set once an empty-title sample was reported for a known track, so it logs once. */
    private boolean emptyTitleLogged;
    /** Set once the screen overlay listener is registered, so it is registered only once. */
    private boolean screenOverlayRegistered;

    public MediaPlayer() {
        // The player is content-sized at the default Scale, so its default offset is
        // exactly -width/2: it stands centred on the screen (see panelLeft()).
        super("MediaPlayer", "Плеер: обложка, трек, прогресс, таймкод и кнопки",
                DEFAULT_OFFSET_X, -120);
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
        // The panel must be drawn above an open container screen and its darkening; the
        // listener is registered once and skips every screen that is not a container.
        registerScreenOverlay();
        resetTrack();
        // A cover left from the previous track must not stick to the next one.
        resetCoverTracking();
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
        resetCoverTracking();
        clearCover();
        refreshOnNextTick = false;
    }

    /** Forgets which cover belongs to which track, so the next enable starts clean. */
    private void resetCoverTracking() {
        coverTrackKey = "";
        coverPending = false;
        coverPendingAt = 0L;
        staleCoverModified = Long.MIN_VALUE;
        staleCoverSize = -1L;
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
        // The re-sync runs after the sample has been applied and on every tick, so a
        // correction larger than one second walks towards SMTC 1 s per tick instead of
        // snapping there.
        stepResync(now);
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
        resyncTarget = Double.NaN;
        durationSeconds = 0.0;
        lastReportedPosition = -1.0;
    }

    // ---------------------------------------------------------------------------------
    // Layout
    // ---------------------------------------------------------------------------------

    /** Current player Scale as a factor: the "Scale" setting is stored in percent. */
    private float layoutScale() {
        return (float) Math.max(0.5, Math.min(2.0, scale.get() / 100.0));
    }

    /** The panel's left edge: centred on screen, shifted by a manual Offset X drag. */
    private int panelLeft(int width) {
        int center = mc.getWindow().getScaledWidth() / 2;
        // The stored offset is -DEFAULT_WIDTH/2 at the default centred position; the
        // half-width correction keeps the panel centred when Scale changes its width.
        return Math.round(center + offsetX() + (DEFAULT_WIDTH - width) / 2f);
    }

    /** "1:23 / 3:45" while a length is known, "--:--" otherwise. */
    private static String timecodeText(double position, double duration) {
        return duration > 0.0
                ? formatTime(position) + " / " + formatTime(duration)
                : TIME_PLACEHOLDER;
    }

    /**
     * One frame's geometry. Every constructor coordinate is multiplied by the Scale
     * setting, the panel width is derived from the rightmost element so there is no dead
     * space on the right, and the click zones use the very same numbers.
     */
    private MediaLayout layoutFor(String timecode) {
        float s = layoutScale();
        int padding = Math.max(1, Math.round(PADDING * s));
        int panelRadius = Math.max(1, Math.round(PANEL_RADIUS * s));
        int coverX = Math.round(COVER_X * s);
        int coverY = Math.round(COVER_Y * s);
        int coverSize = Math.max(1, Math.round(COVER_DRAW * s));
        int coverRadius = Math.max(1, Math.round(COVER_RADIUS * s));
        float coverIconSize = Math.max(6f, coverSize * 20f / COVER_DRAW);
        int buttonX = Math.round(BUTTON_X * s);
        int buttonTop = Math.round(BUTTON_TOP * s);
        int buttonSize = Math.max(1, Math.round(BUTTON_SIZE * s));
        int buttonGap = Math.max(0, Math.round(BUTTON_GAP * s));
        int buttonStep = buttonSize + buttonGap;
        int textCenterX = buttonX + buttonStep + buttonSize / 2;
        int barX = Math.round(BAR_X * s);
        int barY = Math.round(BAR_Y * s);
        int barWidth = Math.max(1, Math.round(BAR_WIDTH * s));
        int barHeight = Math.max(1, Math.round(BAR_HEIGHT * s));
        int timeX = Math.round(TIME_X * s);
        int timeTop = Math.round(TIME_TOP * s);
        int titleTop = Math.round(TITLE_TOP * s);
        int artistTop = Math.round(ARTIST_TOP * s);
        // The font floor keeps the text readable when the geometry shrinks.
        float titleSize = Math.max(MIN_TITLE_SIZE, BASE_TITLE_SIZE * s);
        float artistSize = Math.max(MIN_ARTIST_SIZE, BASE_ARTIST_SIZE * s);
        float timeSize = Math.max(MIN_TIME_SIZE, BASE_TIME_SIZE * s);
        // Measure a fixed template instead of the live clock: otherwise the panel changes
        // width whenever a digit grows, and the centred panel jitters every second.
        int timeWidth = textWidth("00:00 / 00:00", Weight.MEDIUM, timeSize);
        int buttonsRight = buttonX + 3 * buttonSize + 2 * buttonGap;
        int right = Math.max(Math.max(barX + barWidth, timeX + timeWidth), buttonsRight);
        int width = right + padding;
        int height = Math.max(1, Math.round(PANEL_HEIGHT * s));
        // A line centred on the pause button must stay inside the text column: it may
        // not run under the cover on the left nor past the right inset.
        int textMaxWidth = 2 * Math.max(0, Math.min(textCenterX - barX,
                width - padding - textCenterX));
        return new MediaLayout(width, height, padding, panelRadius,
                coverX, coverY, coverSize, coverRadius, coverIconSize,
                titleSize, artistSize, timeSize, titleTop, artistTop, textCenterX, textMaxWidth,
                barX, barY, barWidth, barHeight, timeX, timeTop,
                buttonX, buttonTop, buttonSize, buttonStep);
    }

    // ---------------------------------------------------------------------------------
    // Scalable text drawing (the UiFont enum has no runtime-sizable entries)
    // ---------------------------------------------------------------------------------

    private static Font loadTextFont(String file) {
        try (InputStream input = MediaPlayer.class.getResourceAsStream(FONT_ROOT + file)) {
            if (input != null) {
                return Font.createFont(Font.TRUETYPE_FONT, input);
            }
        } catch (Exception ignored) {
            // Fall through to a system font, exactly like UiFont does.
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    }

    private static Font baseFont(Weight weight) {
        return switch (weight) {
            case MEDIUM -> FONT_MEDIUM;
            case SEMIBOLD -> FONT_SEMIBOLD;
            case ICONS -> FONT_ICONS;
        };
    }

    /** GUI scale, identical to UiFont.guiScale() so the two text systems agree. */
    private static int textGuiScale() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) {
            return 1;
        }
        return Math.max(1, Math.min(4, client.getWindow().getScaleFactor()));
    }

    /** The font at one logical size and the current GUI scale (rasterization metrics). */
    private static ScaledFont scaledFont(Weight weight, float logicalSize) {
        int gui = textGuiScale();
        int sizeKey = Math.round(logicalSize * 100f);
        int uiKey = Math.round(UiFont.scale() * 1000f);
        String key = weight + "|" + sizeKey + "|" + gui + "|" + uiKey;
        ScaledFont cached = SCALED_FONTS.get(key);
        if (cached != null) {
            return cached;
        }
        float pixelSize = logicalSize * UiFont.scale() * gui;
        Font font = baseFont(weight).deriveFont(Font.PLAIN, pixelSize);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = probe.createGraphics();
        FontMetrics metrics;
        float capHeight;
        try {
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
            graphics.setFont(font);
            metrics = graphics.getFontMetrics();
            capHeight = (float) -font.createGlyphVector(graphics.getFontRenderContext(), "H")
                    .getVisualBounds().getY();
        } finally {
            graphics.dispose();
        }
        ScaledFont scaled = new ScaledFont(font, metrics, metrics.getAscent() / (float) gui,
                metrics.getDescent() / (float) gui, capHeight / (float) gui);
        while (SCALED_FONTS.size() >= FONT_CACHE_LIMIT) {
            var iterator = SCALED_FONTS.entrySet().iterator();
            if (!iterator.hasNext()) {
                break;
            }
            iterator.next();
            iterator.remove();
        }
        SCALED_FONTS.put(key, scaled);
        return scaled;
    }

    /** Width of a string in logical GUI pixels, like UiFont.width(). */
    private static int textWidth(String value, Weight weight, float logicalSize) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        return Math.round(scaledFont(weight, logicalSize).metrics().stringWidth(value)
                / (float) textGuiScale());
    }

    /** Distance from baseline to the top of the font box in logical GUI pixels. */
    private static float textAscent(Weight weight, float logicalSize) {
        return scaledFont(weight, logicalSize).ascent();
    }

    /** Height of a capital letter in logical GUI pixels. */
    private static float textCapHeight(Weight weight, float logicalSize) {
        return scaledFont(weight, logicalSize).capHeight();
    }

    /** Ellipsis-trims a string to fit {@code maxWidth}, like UiFont.trim(). */
    private static String trimText(String value, Weight weight, float logicalSize, int maxWidth) {
        if (value == null || value.isEmpty() || textWidth(value, weight, logicalSize) <= maxWidth) {
            return value;
        }
        String ellipsis = "\u2026";
        int budget = maxWidth - textWidth(ellipsis, weight, logicalSize);
        if (budget <= 0) {
            return "";
        }
        String result = value;
        while (!result.isEmpty() && textWidth(result, weight, logicalSize) > budget) {
            result = result.substring(0, result.length() - 1);
        }
        return result + ellipsis;
    }

    /** One rasterized string: a white texture plus the baseline/scale used to place it. */
    private static TextGlyph textGlyph(String value, Weight weight, float logicalSize) {
        int gui = textGuiScale();
        int sizeKey = Math.round(logicalSize * 100f);
        int uiKey = Math.round(UiFont.scale() * 1000f);
        String key = weight + "|" + sizeKey + "|" + gui + "|" + uiKey + "|" + value;
        TextGlyph cached = TEXT_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        ScaledFont scaled = scaledFont(weight, logicalSize);
        Font font = scaled.font();
        FontMetrics metrics = scaled.metrics();
        int advance = metrics.stringWidth(value);
        int padding = Math.max(1, Math.round(font.getSize2D() * 0.06f));
        int ascent = metrics.getAscent();
        int descent = metrics.getDescent();
        int width = Math.max(1, advance + padding * 2);
        int height = Math.max(1, ascent + descent + padding * 2);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
            graphics.setFont(font);
            graphics.setColor(java.awt.Color.WHITE);
            graphics.drawString(value, padding, padding + ascent);
        } finally {
            graphics.dispose();
        }
        NativeImage nativeImage = new NativeImage(NativeImage.Format.RGBA, width, height, true);
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        for (int py = 0; py < height; py++) {
            int row = py * width;
            for (int px = 0; px < width; px++) {
                int alpha = (pixels[row + px] >>> 24) & 0xFF;
                if (alpha != 0) {
                    nativeImage.setColorArgb(px, py, (alpha << 24) | 0xFFFFFF);
                }
            }
        }
        Identifier id = Identifier.of("cheatclient", "media_text/" + (nextTextId++));
        NativeImageBackedTexture texture = new NativeImageBackedTexture(
                () -> "cheatclient media text", nativeImage);
        ((AbstractTextureAccessor) texture).cheatclient$setSampler(
                RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR));
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
        TextGlyph glyph = new TextGlyph(id, width, height, padding, padding + ascent, gui);
        TEXT_CACHE.put(key, glyph);
        return glyph;
    }

    /** Frees textures evicted from the cache, after a frame's delay like UiFont.purge(). */
    private static void purgeText() {
        long now = System.nanoTime();
        while (!TEXT_GARBAGE.isEmpty()
                && now - TEXT_GARBAGE.peekFirst().at() > TEXT_GC_NANOS) {
            Identifier id = TEXT_GARBAGE.removeFirst().id();
            try {
                MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
            } catch (RuntimeException ignored) {
                // The texture may already be gone during shutdown.
            }
        }
    }

    /** Draws one line with its baseline at {@code baselineY.} */
    private static void drawTextBaseline(DrawContext context, String value, Weight weight,
                                         float logicalSize, int x, float baselineY, int color) {
        if (value == null || value.isEmpty()) {
            return;
        }
        purgeText();
        TextGlyph glyph = textGlyph(value, weight, logicalSize);
        int denom = glyph.pixelsPerUnit();
        int destX = x - Math.round(glyph.padding() / (float) denom);
        int destY = Math.round(baselineY) - Math.round(glyph.baseline() / (float) denom);
        int destW = Math.max(1, Math.round(glyph.width() / (float) denom));
        int destH = Math.max(1, Math.round(glyph.height() / (float) denom));
        context.drawTexture(RenderPipelines.GUI_TEXTURED, glyph.id(), destX, destY, 0.0f, 0.0f,
                destW, destH, glyph.width(), glyph.height(), glyph.width(), glyph.height(), color);
    }

    /** Draws one line horizontally centred on {@code centerX}. */
    private static void drawTextCenteredBaseline(DrawContext context, String value, Weight weight,
                                                 float logicalSize, int centerX, float baselineY,
                                                 int color) {
        drawTextBaseline(context, value, weight, logicalSize,
                centerX - textWidth(value, weight, logicalSize) / 2, baselineY, color);
    }

    /** Centres a Material Icons glyph on a point (no latin caps, so its em box is used). */
    private static void drawIconCentered(DrawContext context, String glyph, float iconSize,
                                         int centerX, int centerY, int color) {
        ScaledFont font = scaledFont(Weight.ICONS, iconSize);
        float baseline = centerY + (font.ascent() - font.descent()) / 2f;
        drawTextCenteredBaseline(context, glyph, Weight.ICONS, iconSize, centerX, baseline, color);
    }

    /** Width measured at 100% scale (GUI scale 1), used for the default panel width. */
    private static int rawTextWidth(String value, Weight weight, float logicalSize) {
        Font font = baseFont(weight).deriveFont(Font.PLAIN, logicalSize);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = probe.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
            graphics.setFont(font);
            return graphics.getFontMetrics().stringWidth(value);
        } finally {
            graphics.dispose();
        }
    }

    /** Panel width at the default Scale, from the same content-based rule as layoutFor(). */
    private static int defaultPanelWidth() {
        float s = DEFAULT_SCALE_PERCENT / 100f;
        int padding = Math.max(1, Math.round(PADDING * s));
        int barRight = Math.round(BAR_X * s) + Math.max(1, Math.round(BAR_WIDTH * s));
        int buttonX = Math.round(BUTTON_X * s);
        int buttonSize = Math.max(1, Math.round(BUTTON_SIZE * s));
        int buttonGap = Math.max(0, Math.round(BUTTON_GAP * s));
        int buttonsRight = buttonX + 3 * buttonSize + 2 * buttonGap;
        int timeRight = Math.round(TIME_X * s)
                + rawTextWidth("00:00 / 00:00", Weight.MEDIUM,
                Math.max(MIN_TIME_SIZE, BASE_TIME_SIZE * s));
        int right = Math.max(Math.max(barRight, timeRight), buttonsRight);
        return right + padding;
    }

    private enum Weight {
        MEDIUM, SEMIBOLD, ICONS
    }

    private record ScaledFont(Font font, FontMetrics metrics, float ascent, float descent,
                              float capHeight) {
    }

    private record TextGlyph(Identifier id, int width, int height, int padding, int baseline,
                             int pixelsPerUnit) {
    }

    private record TextGarbage(Identifier id, long at) {
    }

    /**
     * One frame's player geometry in logical pixels: the scaled constructor coordinates
     * plus the content-derived panel width and the shared text sizes.
     */
    private record MediaLayout(int width, int height, int padding, int panelRadius,
                               int coverX, int coverY, int coverSize, int coverRadius,
                               float coverIconSize,
                               float titleSize, float artistSize, float timeSize,
                               int titleTop, int artistTop, int textCenterX, int textMaxWidth,
                               int barX, int barY, int barWidth, int barHeight,
                               int timeX, int timeTop,
                               int buttonX, int buttonTop, int buttonSize, int buttonStep) {
    }

    public int widgetWidth() {
        return lastWidth;
    }

    public int widgetHeight() {
        return lastHeight;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        if (!preview && mc.currentScreen instanceof ClickGuiScreen) {
            // The ClickGUI owns the whole screen and already draws a full-size window with
            // its header, search field and tabs: a floating player on top of that covered
            // exactly the controls the user needs. Hidden here for the HUD pass; the
            // ClickGUI also no longer calls the widget itself.
            return;
        }
        if (!preview && mc.currentScreen instanceof HandledScreen) {
            // A container screen darkens everything the HUD pass draws, and the screen
            // overlay pass draws this panel again after the complete screen render
            // (renderOverScreen). Skipping the HUD pass here keeps the translucent panel
            // from being composited twice.
            return;
        }
        renderContent(context, preview);
    }

    /**
     * Draws the panel on top of an open container screen. The HUD pass draws it behind
     * the screen, where the inventory's darkening covers it; {@link #registerScreenOverlay()}
     * draws it after the complete screen render instead, so the panel stays as bright as
     * it is in the world and is not covered by the screen's own parts (tabs, tooltips).
     * The HUD pass skips the widget while a container screen is open (see
     * {@link #renderWidget(DrawContext, boolean)}), so the translucent panel is never
     * composited twice. Clicks are untouched: they are claimed in
     * {@code HandledScreen.mouseClicked} before vanilla sees them.
     */
    public void renderOverScreen(DrawContext context) {
        if (mc.currentScreen instanceof ClickGuiScreen) {
            // Same rule as the HUD pass: no player over the ClickGUI. The overlay is only
            // registered for container screens, but the guard keeps the intent explicit.
            return;
        }
        if (!isEnabled() || mc.player == null || mc.options.hudHidden) {
            return;
        }
        // Same text scale the HUD pass sets before drawing any widget.
        UiFont.setScale(1f);
        renderContent(context, false);
    }

    /**
     * Registers the overlay pass once. Fabric's global {@code ScreenEvents.AFTER_INIT}
     * hands out the per-screen events; for every container screen an
     * {@code afterRender} listener is attached. That event fires after the whole screen
     * (including its darkening, slots and creative tabs) has been rendered, which is
     * exactly the point where the panel must be drawn: above the darkening, but below the
     * mouse cursor and without being covered by the screen's own parts. Called from
     * {@link #onEnable()}, so a module that is switched on later still registers.
     */
    private void registerScreenOverlay() {
        if (screenOverlayRegistered) {
            return;
        }
        screenOverlayRegistered = true;
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof HandledScreen) {
                ScreenEvents.afterRender(screen).register(
                        (ignored, context, mouseX, mouseY, tickDelta) ->
                                renderOverScreen(context));
            }
        });
    }

    /** Draws the player rows; {@code preview} swaps live data for sample data. */
    private void renderContent(DrawContext context, boolean preview) {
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
        renderPlayer(context, shownTitle, shownArtist, playing, shownPosition, shownDuration);
    }

    /**
     * Draws the player at the current Scale: every constructor coordinate is multiplied
     * by the Scale setting, the panel width comes from the rightmost element (no dead
     * space on the right), and the title/artist lines are centred on the play/pause
     * button. Without a track the same panel shows the MEDIA glyph and "нет трека"
     * centred instead of the player rows.
     */
    private void renderPlayer(DrawContext context, String titleText, String artistText,
                              boolean playing, double position, double duration) {
        String timecode = timecodeText(position, duration);
        MediaLayout l = layoutFor(timecode);
        lastWidth = l.width();
        lastHeight = l.height();
        int x = panelLeft(l.width());
        int y = screenY();
        Theme.rounded(context, x, y, l.width(), l.height(), l.panelRadius(), 0x8A0B0C10);
        Theme.border(context, x, y, l.width(), l.height(), l.panelRadius(), 0x22FFFFFF);
        if (titleText.isEmpty()) {
            drawEmptyState(context, x, y, l);
            return;
        }
        // A track change drops the previous texture, so this branch draws the MEDIA
        // placeholder until the helper has written the new cover to disk.
        if (coverReady) {
            context.drawTexture(RenderPipelines.GUI_TEXTURED, COVER_ID,
                    x + l.coverX(), y + l.coverY(), 0.0f, 0.0f,
                    l.coverSize(), l.coverSize(), COVER_CACHE, COVER_CACHE,
                    COVER_CACHE, COVER_CACHE, 0xFFFFFFFF);
        } else {
            Theme.rounded(context, x + l.coverX(), y + l.coverY(), l.coverSize(),
                    l.coverSize(), l.coverRadius(), 0x26FFFFFF);
            drawIconCentered(context, GLYPH_MEDIA, l.coverIconSize(),
                    x + l.coverX() + l.coverSize() / 2,
                    y + l.coverY() + l.coverSize() / 2, Theme.TEXT_DIM);
        }

        // Title and artist share one vertical axis with the play/pause button: each line
        // is trimmed to the column and centred on the same x, so the two line centres
        // match even though the strings have different lengths.
        String shownTitle = trimText(titleText, Weight.SEMIBOLD, l.titleSize(), l.textMaxWidth());
        drawTextCenteredBaseline(context, shownTitle, Weight.SEMIBOLD, l.titleSize(),
                x + l.textCenterX(),
                y + l.titleTop() + textAscent(Weight.SEMIBOLD, l.titleSize()), Theme.TEXT);
        String shownArtist = trimText(artistText, Weight.MEDIUM, l.artistSize(), l.textMaxWidth());
        drawTextCenteredBaseline(context, shownArtist, Weight.MEDIUM, l.artistSize(),
                x + l.textCenterX(),
                y + l.artistTop() + textAscent(Weight.MEDIUM, l.artistSize()), Theme.TEXT_DIM);

        drawProgressBar(context, x, y, l, position, duration);
        drawTextBaseline(context, timecode, Weight.MEDIUM, l.timeSize(), x + l.timeX(),
                y + l.timeTop() + textAscent(Weight.MEDIUM, l.timeSize()), Theme.TEXT_DIM);
        drawTransport(context, x, y, l, playing);
    }

    /** Empty state: the same scaled panel with the MEDIA glyph and "нет трека" centred. */
    private void drawEmptyState(DrawContext context, int x, int y, MediaLayout l) {
        String label = "нет трека";
        float iconSize = Math.max(8f, l.buttonSize());
        float labelSize = l.artistSize();
        int iconWidth = textWidth(GLYPH_MEDIA, Weight.ICONS, iconSize);
        int labelWidth = textWidth(label, Weight.MEDIUM, labelSize);
        int gap = Math.max(2, Math.round(4 * layoutScale()));
        int groupWidth = iconWidth + gap + labelWidth;
        int left = x + (l.width() - groupWidth) / 2;
        int centerY = y + l.height() / 2;
        drawIconCentered(context, GLYPH_MEDIA, iconSize,
                left + iconWidth / 2, centerY, Theme.TEXT_DIM);
        drawTextCenteredBaseline(context, label, Weight.MEDIUM, labelSize,
                left + iconWidth + gap + labelWidth / 2,
                centerY + textCapHeight(Weight.MEDIUM, labelSize) / 2f, Theme.TEXT_DIM);
    }

    /** The three transport buttons: glyph size == hit square size, step = size + gap. */
    private static void drawTransport(DrawContext context, int x, int y, MediaLayout l,
                                      boolean playing) {
        String[] glyphs = {GLYPH_PREVIOUS, playing ? GLYPH_PAUSE : GLYPH_PLAY, GLYPH_NEXT};
        for (int index = 0; index < glyphs.length; index++) {
            int left = x + l.buttonX() + index * l.buttonStep();
            drawIconCentered(context, glyphs[index], l.buttonSize(),
                    left + l.buttonSize() / 2, y + l.buttonTop() + l.buttonSize() / 2,
                    Theme.ACCENT);
        }
    }

    /** The bar: accent fill while the length is known, the bare grey bar otherwise. */
    private void drawProgressBar(DrawContext context, int x, int y, MediaLayout l,
                                 double position, double duration) {
        int barX = x + l.barX();
        int barY = y + l.barY();
        Theme.rounded(context, barX, barY, l.barWidth(), l.barHeight(),
                l.barHeight() / 2, 0x22FFFFFF);
        if (duration <= 0.0) {
            return;
        }
        float fraction = (float) Math.max(0.0, Math.min(1.0, position / duration));
        int filled = Math.round(l.barWidth() * fraction);
        if (filled > 0) {
            Theme.rounded(context, barX, barY, Math.max(l.barHeight(), filled),
                    l.barHeight(), l.barHeight() / 2, Theme.ACCENT);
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
     * never break the HUD. A forced refresh (module enabled / first tick / track change)
     * skips the retry delay, so the cover of a track that is already playing is uploaded
     * at once instead of waiting for the next mtime change.
     *
     * <p>While {@link #coverPending} is set (a track switch happened), a file that still
     * carries the previous track's stamp is not drawn: the helper writes media.txt first
     * and the picture a moment later, so that file is the old cover. After
     * {@link #COVER_PENDING_TIMEOUT_MS} it is accepted anyway, because a new track with
     * byte-identical art ({@code Save-Cover} skips the rewrite) keeps that stamp forever.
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
        if (RenderSystem.tryGetDevice() == null) {
            // The module can be enabled from the config load inside the MinecraftClient
            // constructor, before the GPU device exists; uploading a texture then throws
            // "Can't getDevice() before it was initialized". Nothing is remembered here,
            // so the cover is uploaded on the first tick after the renderer is ready.
            return;
        }
        if (coverPending
                && modified == staleCoverModified && size == staleCoverSize
                && now - coverPendingAt < COVER_PENDING_TIMEOUT_MS) {
            // The picture on disk is still the previous track's one.
            return;
        }
        // A helper that rewrites the file every poll must not upload a texture every tick.
        if (!force && now - lastCoverLoad < COVER_RETRY_MS) {
            return;
        }
        lastCoverLoad = now;
        loadCover(file, modified, size);
        if (coverReady) {
            coverPending = false;
        }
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
     *
     * <p>The cover belongs to the track, so a change of the title/artist key drops the
     * old texture on this very refresh and only accepts a picture whose stamp differs
     * from the previous track's (or, after {@link #COVER_PENDING_TIMEOUT_MS}, the
     * identical-art case). Until then the panel renders the MEDIA glyph, never the
     * previous track's picture.
     */
    private void refresh(long now, boolean force) {
        if (!force && now - lastRead < READ_INTERVAL_MS) {
            return;
        }
        lastRead = now;
        String previousCoverKey = coverTrackKey;
        readState(now);
        String key = coverTrackKey();
        boolean coverTrackChanged = !key.equals(previousCoverKey);
        if (coverTrackChanged) {
            boolean hadTrack = !previousCoverKey.isEmpty();
            if (hadTrack && !key.isEmpty()) {
                // The helper writes the new cover after the state file, so the stamp of
                // the picture on disk still belongs to the previous track for a moment.
                coverPending = true;
                coverPendingAt = now;
                staleCoverModified = coverModified;
                staleCoverSize = coverSize;
            } else {
                coverPending = false;
            }
            coverTrackKey = key;
            // Drop the old texture right away: the panel draws the MEDIA placeholder
            // instead of the previous track's art while the new one is being written.
            clearCover();
        }
        // A new track must pick its own cover up on this very refresh, even inside the
        // cover retry window; the stamp check still avoids re-uploading the same art.
        refreshCover(now, force || coverTrackChanged);
    }

    /** Title + artist identity of the current track; empty when nothing is playing. */
    private String coverTrackKey() {
        if (title.isEmpty()) {
            return "";
        }
        return title + '\u0000' + artist;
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
     * <p>The shown clock is the anchor ({@link #positionSeconds} at {@link #positionAt})
     * plus the wall-clock time since the anchor while playing, and exactly the anchor
     * while paused. A play/pause change therefore rebases the anchor on the value that is
     * on screen <em>before</em> the new status is applied: a pause freezes the timecode at
     * the value it had, and a resume continues from that value, so nothing is ever added
     * for the paused interval. The status is handled before the reported position, so a
     * position the media app syncs together with the status change (Yandex Music reports
     * the real position when it pauses, not while it plays) can never yank the clock
     * across the pause.
     *
     * <p>A reported position that moved is either steady playback or a re-synced
     * timeline. A difference of at most {@link #MAX_CLOCK_STEP_SECONDS} seconds is adopted
     * at once; a larger one only becomes {@link #resyncTarget} and
     * {@link #stepResync(long)} approaches it by at most one second per tick. A track
     * change (title or length differs) starts the clock at the reported value.
     */
    private void updateClock(String nextTitle, String nextStatus, double nextPosition,
                             double nextDuration, long now) {
        boolean trackChanged = !title.equals(nextTitle)
                || Math.abs(nextDuration - durationSeconds) > 0.5;
        boolean statusChanged = !status.equalsIgnoreCase(nextStatus);
        boolean playing = "playing".equalsIgnoreCase(nextStatus);
        // What is on screen right now, before this sample is applied.
        double shown = displayedPosition(now);
        if (trackChanged) {
            // New track (or the length appeared/disappeared): the old anchor is useless.
            positionSeconds = nextPosition;
            positionAt = now;
            lastReportedPosition = nextPosition;
            resyncTarget = Double.NaN;
        } else {
            if (statusChanged) {
                // Freeze on the shown value first: pause keeps the timecode where it was
                // and resume continues from it, so the paused interval is never counted.
                positionSeconds = shown;
                positionAt = now;
                resyncTarget = Double.NaN;
            }
            if (Math.abs(nextPosition - lastReportedPosition) > POSITION_EPSILON) {
                lastReportedPosition = nextPosition;
                if (playing) {
                    double difference = nextPosition - displayedPosition(now);
                    if (Math.abs(difference) <= MAX_CLOCK_STEP_SECONDS) {
                        // Steady playback or a seek: agree with SMTC at once.
                        positionSeconds = nextPosition;
                        positionAt = now;
                        resyncTarget = Double.NaN;
                    } else {
                        // A re-synced timeline: approach it 1 s per tick, never jump.
                        resyncTarget = nextPosition;
                    }
                }
            }
        }
        title = nextTitle;
        status = nextStatus;
        durationSeconds = nextDuration;
        if (nextDuration <= 0.0) {
            positionSeconds = 0.0;
            positionAt = now;
            resyncTarget = Double.NaN;
        } else {
            positionSeconds = Math.max(0.0, Math.min(positionSeconds, nextDuration));
            if (!Double.isNaN(resyncTarget)) {
                resyncTarget = Math.max(0.0, Math.min(resyncTarget, nextDuration));
            }
        }
    }

    /**
     * Glides the shown clock towards {@link #resyncTarget} by at most
     * {@link #MAX_CLOCK_STEP_SECONDS} per tick, so a real SMTC position that appears after
     * a frozen timeline never makes the timecode jump by the whole difference. Runs from
     * the client tick, i.e. 20 times a second; when the target is within one step the
     * clock is simply anchored on it. Pausing, seeking and a track change cancel the
     * glide.
     */
    private void stepResync(long now) {
        if (Double.isNaN(resyncTarget)) {
            return;
        }
        if (durationSeconds <= 0.0 || !"playing".equalsIgnoreCase(status)) {
            resyncTarget = Double.NaN;
            return;
        }
        double shown = displayedPosition(now);
        double difference = resyncTarget - shown;
        if (Math.abs(difference) <= MAX_CLOCK_STEP_SECONDS) {
            positionSeconds = Math.max(0.0, Math.min(resyncTarget, durationSeconds));
            positionAt = now;
            resyncTarget = Double.NaN;
            return;
        }
        double step = Math.copySign(MAX_CLOCK_STEP_SECONDS, difference);
        positionSeconds = Math.max(0.0, Math.min(shown + step, durationSeconds));
        positionAt = now;
    }

    /**
     * Playback position to show. While playing it is the anchor plus the wall-clock time
     * since it, clamped to the track length; while paused (or without a timeline) it is
     * the anchor itself, so a paused clock never advances.
     */
    private double displayedPosition(long now) {
        double base = Math.max(0.0, Math.min(positionSeconds, durationSeconds));
        if (durationSeconds <= 0.0 || !"playing".equalsIgnoreCase(status)) {
            return base;
        }
        return Math.min(durationSeconds, base + Math.max(0L, now - positionAt) / 1000.0);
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
     * Moves the position at once and writes the seek request. The helper converts the
     * seconds to the 100ns ticks that {@code TryChangePlaybackPositionAsync} expects.
     *
     * <p>A seek is the one case where the shown clock is allowed to jump: the anchor is
     * moved to the target before the helper round-trip, so the timecode and the bar
     * react to the click immediately instead of waiting for the next sample. A pause or
     * track change cancels a running re-sync; the reported position that follows the
     * seek agrees with the new anchor, so no glide is started.
     */
    private void seekTo(double seconds) {
        double target = Math.max(0.0, seconds);
        if (durationSeconds > 0.0) {
            target = Math.min(target, durationSeconds);
        }
        positionSeconds = target;
        positionAt = System.currentTimeMillis();
        resyncTarget = Double.NaN;
        command("seek:" + Math.round(target));
    }

    /**
     * Handles a click on the player panel. The ClickGUI and the inventory mixin call this
     * before their own hit testing and consume the click when it returns true, so the
     * transport buttons never fall through to a GUI element or an inventory slot drawn
     * underneath - and a click outside the panel returns false, leaving vanilla alone.
     *
     * <p>The zones are derived from the same scaled {@link MediaLayout} the renderer uses:
     * the three transport buttons are their own hit squares, the bar seeks proportionally
     * (with a small grab margin so a 1 px bar stays clickable), the cover toggles playback
     * and every other click inside the panel is swallowed. The empty "нет трека" panel
     * draws no player rows, so it only swallows.
     *
     * @return true when the point is inside the player panel, i.e. the click was consumed
     */
    public boolean handleClick(double mouseX, double mouseY, int button) {
        if (mc.currentScreen instanceof ClickGuiScreen) {
            // The panel is not drawn while the ClickGUI is open, so it must not claim
            // clicks there either: those belong to the GUI's own cards and rows.
            return false;
        }
        // The HUD only draws with a player in the world; a stale rect from the last
        // session must not swallow menu clicks.
        if (!isEnabled() || mc.player == null) {
            return false;
        }
        MediaLayout l = layoutFor(timecodeText(displayedPosition(System.currentTimeMillis()),
                durationSeconds));
        int x = panelLeft(l.width());
        int y = screenY();
        if (mouseX < x || mouseX >= x + l.width()
                || mouseY < y || mouseY >= y + l.height()) {
            return false;
        }
        if (button != 0) {
            // Right/middle clicks over the panel are consumed but do nothing.
            return true;
        }
        if (title.isEmpty()) {
            // The empty panel draws no cover, bar or buttons: nothing to press there.
            return true;
        }
        // Transport buttons: their hit square is exactly the glyph's 20x20 (scaled) box,
        // checked first so the bar grab margin cannot steal a button click.
        int buttonsTop = y + l.buttonTop();
        for (int index = 0; index < 3; index++) {
            int left = x + l.buttonX() + index * l.buttonStep();
            if (mouseX >= left && mouseX < left + l.buttonSize()
                    && mouseY >= buttonsTop && mouseY < buttonsTop + l.buttonSize()) {
                command(index == 0 ? "prev" : index == 1 ? "playpause" : "next");
                return true;
            }
        }
        // The bar seeks proportionally to the clicked fraction of its scaled width.
        int barX = x + l.barX();
        int barY = y + l.barY();
        int barGrab = Math.max(1, Math.round(l.barHeight() * 0.25f));
        if (durationSeconds > 0.0
                && mouseX >= barX && mouseX < barX + l.barWidth()
                && mouseY >= barY - barGrab && mouseY < barY + l.barHeight() + barGrab) {
            double fraction = Math.max(0.0, Math.min(1.0,
                    (mouseX - barX) / (double) l.barWidth()));
            seekTo(fraction * durationSeconds);
            return true;
        }
        if (mouseX >= x + l.coverX() && mouseX < x + l.coverX() + l.coverSize()
                && mouseY >= y + l.coverY() && mouseY < y + l.coverY() + l.coverSize()) {
            // The cover: a click there toggles playback.
            command("playpause");
        }
        // Any other click inside the panel is swallowed, so it cannot reach a GUI element
        // or a container slot drawn underneath.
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
