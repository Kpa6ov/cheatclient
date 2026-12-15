package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.ClickGuiScreen;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.HudEditor;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.mixin.AbstractTextureAccessor;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.TextSetting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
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
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

/**
 * One native widget with three layouts. MediaLayout owns its design-space geometry
 * and screen transform, including all controls. The renderer never measures content
 * to determine the card dimensions. MediaMotion keeps the animations frame-rate
 * independent; current artwork is cropped and masked on ticks, never per frame.
 *
 * <p>Each Windows helper owns a fresh mailbox. It atomically publishes a snapshot
 * and, when available, the SHA-256 of that track's thumbnail. The client decodes
 * only matching bytes. Playback requests carry the observed source generation.
 * No disk or SMTC work takes place during rendering.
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
    private static final long READ_INTERVAL_MS = 250L;
    private static final long RESTART_DELAY_MS = 3000L;
    private static final long FILTER_DELAY_MS = 300L;
    private static final long LOG_LIMIT_BYTES = 512L * 1024L;
    /** Two helper samples closer than this carry the same (frozen) SMTC timestamp. */
    private static final double POSITION_EPSILON = 0.05;
    /**
     * Largest step the shown timecode may take in one client tick when the local clock and
     * a re-synced SMTC position disagree: a smaller difference is adopted at once, a
     * bigger one is approached at 1 s per tick so the timecode never jumps.
     */
    private static final double MAX_CLOCK_STEP_SECONDS = 1.0;
    /** LRU of white glyphs; at most 4 source pixels per design pixel, independently
     * of the changing widget scale. A hover, a marquee, or a zoom never rasterizes
     * intermediate font sizes. */
    private static final String FONT_ROOT = "/assets/cheatclient/font/";
    private static final int TEXT_CACHE_LIMIT = 96;
    private static final long TEXT_GC_NANOS = 200_000_000L;
    private static final ArrayDeque<TextGarbage> TEXT_GARBAGE = new ArrayDeque<>();
    private static final Map<TextKey, TextGlyph> TEXT_CACHE =
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<TextKey, TextGlyph> eldest) {
                    if (size() <= TEXT_CACHE_LIMIT) return false;
                    TEXT_GARBAGE.add(new TextGarbage(eldest.getValue().id(), System.nanoTime()));
                    return true;
                }
            };
    private static final Map<FontKey, FontMetrics> SCALED_FONTS = new java.util.HashMap<>();
    private static final Font FONT_MEDIUM = loadTextFont("inter_medium.ttf");
    private static final Font FONT_SEMIBOLD = loadTextFont("inter_semibold.ttf");
    private static final Font FONT_ICONS = loadTextFont("material_icons_outlined.otf");
    private static int nextTextId;

    /** How far one Seek Back / Seek Forward key press moves the position. */
    private static final double SEEK_STEP_SECONDS = 10.0;


    /** Shown instead of the clock when the helper has no timeline for the track. */
    private static final String TIME_PLACEHOLDER = "--:--";
    private static final String LOG_FILE = "media.log";
    // The existing Scale key remains in percent, preserving saved player profiles.
    public final ModeSetting layout = add(new ModeSetting("Layout", "Classic", "Classic", "Compact", "Cover"));
    public final NumberSetting mediaScale = add(new NumberSetting("Scale", 100, 50, 200, 5));
    public final BoolSetting equalizer = add(new BoolSetting("Equalizer", true));
    public final BoolSetting showCover = add(new BoolSetting("Cover", true));
    public final NumberSetting coverRadius = add(new NumberSetting("Cover Radius", 6, 0, 16, 1));
    public final BoolSetting albumColors = add(new BoolSetting("Album Colors", false));
    public final BoolSetting showProgress = add(new BoolSetting("Progress", true));
    public final BoolSetting showTime = add(new BoolSetting("Time", true));
    public final BoolSetting hideWithoutMusic = add(new BoolSetting("Hide Without Music", false));
    public final BoolSetting smoothTrack = add(new BoolSetting("Smooth Track", true));
    public final BoolSetting autoCollapse = add(new BoolSetting("Auto Collapse", true));
    private final List<Setting<?>> visualSettings = List.of(layout, mediaScale, equalizer, showCover,
            coverRadius, albumColors, showProgress, showTime, hideWithoutMusic, smoothTrack, autoCollapse);

    public List<Setting<?>> mediaSettings() {
        return visualSettings;
    }

    private final TextSetting appFilter = add(new TextSetting("App Filter", "yandex"));
    private final KeybindSetting pause = add(new KeybindSetting("Pause Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting next = add(new KeybindSetting("Next Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting prev = add(new KeybindSetting("Prev Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting seekBack = add(new KeybindSetting("Seek Back Key", GLFW.GLFW_KEY_UNKNOWN));
    private final KeybindSetting seekForward = add(new KeybindSetting("Seek Forward Key", GLFW.GLFW_KEY_UNKNOWN));

    private Process helper;
    private MediaBridgeProtocol bridge;
    private MediaBridgeProtocol.Sample current;
    private final PlaybackClock clock = new PlaybackClock();
    private String activeFilter = "";
    private long lastRead;
    private long restartAt;
    /** Throttles helper failure warnings: one message per minute is enough to be useful. */
    private long lastHelperLogAt;
    /** The helper log path of the current run, for the restart/failure messages. */
    private String helperLogPath = "";
    /** Forces the next onTick poll to read the files even inside the poll interval. */
    private boolean refreshOnNextTick;
    private boolean pauseWasDown;
    private boolean nextWasDown;
    private boolean prevWasDown;
    private boolean seekBackWasDown;
    private boolean seekForwardWasDown;
    private String title = "";
    private String artist = "";
    private MediaLayout geometry, rendered;
    private int renderedX, renderedY;
    private String renderedKey;
    private float collapsed;
    private final TransitionPanel transitionPanel = new TransitionPanel();
    private final MediaMotion motion = new MediaMotion();
    private final Artwork liveArt = new Artwork("media_cover");
    private final Artwork demoArt = new Artwork("media_preview");
    private final ClockText elapsedLabel = new ClockText(), durationLabel = new ClockText();
    private String previousTitle = "", previousArtist = "", shownTitle = "", shownArtist = "";
    private int previousTextWidth, previousTextScale;
    private String coverTrackKey = "";
    private String loadedSha = "";

    public MediaPlayer() {
        super("MediaPlayer", "Плеер: обложка, трек, прогресс, таймкод и кнопки", 0, -70);
        equalizer.visibleWhen(() -> layout.is("Classic"));
        coverRadius.visibleWhen(showCover::get);
        // Register once, even if the widget is only enabled after a container opens.
        registerScreenOverlay();
        ClientTickEvents.END_CLIENT_TICK.register(client -> prepareArtwork());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            stopHelper();
            clearCover();
            demoArt.clear();
            transitionPanel.clear();
            for (TextGlyph glyph : TEXT_CACHE.values()) destroy(glyph.id());
            for (TextGarbage glyph : TEXT_GARBAGE) destroy(glyph.id());
            TEXT_CACHE.clear();
            TEXT_GARBAGE.clear();
            SCALED_FONTS.clear();
        });
        // Covers normal JVM exit even when the Fabric event did not fire.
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

    @Override
    public void onEnable() {
        startHelper();
        refreshOnNextTick = true;
    }

    @Override
    public void onDisable() {
        stopHelper();
        resetTrack();
        refreshOnNextTick = false;
    }

    @Override
    public void onTick() {
        // File polling and key reads happen here, off the render pass. The client tick
        // (and with it this method) also runs while a screen is open, so the raw GLFW
        // polling in pollKeys() still catches the media keys over the ClickGUI.
        long now = System.currentTimeMillis();
        ensureHelper(now);
        pollKeys(now, !HudEditor.isOpen());
        boolean force = refreshOnNextTick;
        refreshOnNextTick = false;
        refresh(now, force);
        // The re-sync runs after the sample has been applied and on every tick, so a
        // correction larger than one second walks towards SMTC 1 s per tick instead of
        // snapping there.
        clock.stepResync(now);
    }

    /** Profiles can change the App Filter without toggling this module. Retire
     * the previous session immediately, but debounce restarts while typing. */
    private void ensureHelper(long now) {
        String wanted = filter();
        if (!wanted.equals(activeFilter)) {
            stopHelper();
            resetTrack();
            activeFilter = wanted;
            restartAt = now + FILTER_DELAY_MS;
        }
        if (helper != null) {
            if (helper.isAlive()) return;
            logHelperProblem("Media helper exited (code {}); media log: {}",
                    exitCode(helper), helperLogPath);
            stopHelper();
            resetTrack();
        }
        if (now >= restartAt) startHelper();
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

    private synchronized void startHelper() {
        stopHelper();
        resetTrack();
        activeFilter = filter();
        restartAt = System.currentTimeMillis() + RESTART_DELAY_MS;
        Path dir = directory();
        Path log = dir.resolve(LOG_FILE);
        helperLogPath = log.toString();
        try {
            bridge = new MediaBridgeProtocol(Files.createTempDirectory(dir, "media-"));
            Files.writeString(bridge.scriptFile(), SCRIPT, StandardCharsets.UTF_8);
            try {
                if (Files.exists(log) && Files.size(log) > LOG_LIMIT_BYTES) Files.delete(log);
            } catch (IOException ignored) {
                // A second client may still hold the shared diagnostic log open.
            }
            ProcessBuilder builder = new ProcessBuilder("powershell", "-NoProfile",
                    "-ExecutionPolicy", "Bypass", "-File", bridge.scriptFile().toString())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
            builder.environment().put("CHEATCLIENT_MEDIA_FILTER", activeFilter);
            builder.environment().put("CHEATCLIENT_MEDIA_OWNER", Long.toString(ProcessHandle.current().pid()));
            builder.environment().put("CHEATCLIENT_MEDIA_TIMEOUT", Long.toString(MediaBridgeProtocol.COMMAND_TIMEOUT_MS));
            helper = builder.start();
        } catch (IOException exception) {
            stopHelper();
            logHelperProblem("Media helper failed to start. Check powershell.exe and {}: {}",
                    dir, exception.toString());
        }
    }

    private String filter() {
        String value = appFilter.get();
        return value == null ? "" : value.trim();
    }

    /** Reap only the process we started, never scan or stop other PowerShell instances. */
    private synchronized void stopHelper() {
        Process process = helper;
        MediaBridgeProtocol files = bridge;
        helper = null;
        bridge = null;
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
            try {
                process.waitFor(150, TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            if (process.isAlive()) {
                if (files != null) process.onExit().thenRun(files::close);
                return;
            }
        }
        if (files != null) files.close();
    }

    private void resetTrack() {
        current = null;
        rendered = null;
        collapsed = 0;
        motion.reset();
        clock.reset();
        coverTrackKey = "";
        clearCover();
        title = "";
        artist = "";
    }

    /** Read current settings before drawing AND before the editor asks for the bounds. */
    private MediaLayout geometry() {
        return geometry(HudEditor.isOpen());
    }

    private MediaLayout geometry(boolean preview) {
        float amount = preview ? 0f : collapsed;
        boolean empty = !preview && title.isEmpty();
        var window = mc == null ? null : mc.getWindow();
        int w = window == null ? 8192 : window.getScaledWidth();
        int h = window == null ? 8192 : window.getScaledHeight();
        int percent = mediaScale.get().intValue();
        if (geometry == null || !geometry.matches(layout.get(), percent, w, h,
                showCover.get(), showTime.get(), clock.durationSeconds, amount, empty)) {
            geometry = new MediaLayout(layout.get(), percent, w, h,
                    showCover.get(), showTime.get(), clock.durationSeconds, amount, empty);
        }
        return geometry;
    }

    public int effectiveScalePercent() { return geometry().effectivePercent; }
    @Override public int widgetWidth() { return geometry().width; }
    @Override public int widgetHeight() { return geometry().height; }

    /** Format at most once per second; a frozen timeline allocates no new time strings. */
    private static final class ClockText {
        private long second = Long.MIN_VALUE;
        private String text = "";

        String get(double seconds) {
            if (second != (long) seconds) {
                second = (long) seconds;
                text = MediaLayout.clock(seconds);
            }
            return text;
        }
    }

    private static Font loadTextFont(String file) {
        try (InputStream input = MediaPlayer.class.getResourceAsStream(FONT_ROOT + file)) {
            if (input != null) return Font.createFont(Font.TRUETYPE_FONT, input);
        } catch (Exception ignored) {
            // Fall through to the same system font as UiFont.
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    }

    private enum Type {
        TITLE(FONT_SEMIBOLD, 11), ARTIST(FONT_MEDIUM, 9), CLOCK(FONT_MEDIUM, 8),
        NOTE(FONT_ICONS, 23), TRANSPORT(null, 13);
        final Font font;
        final int size;
        Type(Font font, int size) { this.font = font; this.size = size; }
    }

    private record FontKey(Type type, int density) {}
    private record TextKey(Type type, int density, String value) {}
    private record TextGlyph(Identifier id, int width, int height, int padding, int density) {
        float advance() { return (width - 2 * padding) / (float) density; }
    }
    private record TextGarbage(Identifier id, long at) {}

    private static int density() {
        var window = MinecraftClient.getInstance().getWindow();
        return window == null ? 2 : Math.clamp(window.getScaleFactor() * 2, 2, 4);
    }

    // Only the four fixed font roles and the bounded GUI densities are keys.
    private static FontMetrics metrics(Type type, int density) {
        return SCALED_FONTS.computeIfAbsent(new FontKey(type, density), k -> {
            Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                        RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                return g.getFontMetrics(type.font.deriveFont((float) type.size * density));
            } finally {
                g.dispose();
            }
        });
    }

    /** Bound source textures even for untrusted, excessively long SMTC metadata. */
    private static String trimText(String value, Type type, int density, int limit) {
        FontMetrics font = metrics(type, density);
        if (value.length() <= 512 && font.stringWidth(value) <= limit * density) return value;
        int budget = limit * density - font.stringWidth("…");
        int lo = 0, hi = value.codePointCount(0, Math.min(512, value.length()));
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            String candidate = value.substring(0, value.offsetByCodePoints(0, mid));
            if (font.stringWidth(candidate) <= budget) lo = mid;
            else hi = mid - 1;
        }
        return value.substring(0, value.offsetByCodePoints(0, lo)) + "…";
    }

    private static TextGlyph glyph(String value, Type type) {
        int density = density();
        TextKey key = new TextKey(type, density, value);
        TextGlyph cached = TEXT_CACHE.get(key);
        if (cached != null) return cached;
        FontMetrics font = type == Type.TRANSPORT ? null : metrics(type, density);
        int padding = font == null ? 0 : density;
        int width = font == null ? type.size * density : font.stringWidth(value) + padding * 2;
        int height = font == null ? width : font.getAscent() + font.getDescent() + padding * 2;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setColor(java.awt.Color.WHITE);
            if (font == null) {
                g.scale(width / 24.0, height / 24.0);
                drawTransportMask(g, value);
            } else {
                g.setFont(font.getFont());
                g.drawString(value, padding, padding + font.getAscent());
            }
        } finally {
            g.dispose();
        }
        Identifier id = Identifier.of("cheatclient", "media_text/" + nextTextId++);
        upload(id, image);
        TextGlyph result = new TextGlyph(id, width, height, padding, density);
        TEXT_CACHE.put(key, result);
        return result;
    }

    /** Native filled paths matching the reference's 24x24 SVG viewBox. */
    private static void drawTransportMask(Graphics2D g, String value) {
        switch (value) {
            case "prev" -> {
                g.fillRect(5, 5, 3, 14);
                g.fillPolygon(new int[]{20, 20, 9}, new int[]{5, 19, 12}, 3);
            }
            case "next" -> {
                g.fillRect(16, 5, 3, 14);
                g.fillPolygon(new int[]{4, 15, 4}, new int[]{5, 12, 19}, 3);
            }
            case "play" -> g.fillPolygon(new int[]{6, 21, 6}, new int[]{3, 12, 21}, 3);
            case "pause" -> {
                g.fillRect(5, 4, 5, 16);
                g.fillRect(14, 4, 5, 16);
            }
            default -> throw new IllegalArgumentException(value);
        }
    }

    private static void destroy(Identifier id) {
        try {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
        } catch (RuntimeException ignored) {
            // The texture manager may be shutting down.
        }
    }

    private static void purgeText() {
        long now = System.nanoTime();
        while (!TEXT_GARBAGE.isEmpty() && now - TEXT_GARBAGE.peekFirst().at() > TEXT_GC_NANOS)
            destroy(TEXT_GARBAGE.removeFirst().id());
    }

    /** Texture upload is shared by the existing scalable glyph pipeline and album masks. */
    private static void upload(Identifier id, BufferedImage source) {
        int w = source.getWidth(), h = source.getHeight();
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        NativeImageBackedTexture texture = null;
        try {
            int[] pixels = source.getRGB(0, 0, w, h, null, 0, w);
            for (int row = 0; row < h; row++) {
                for (int column = 0; column < w; column++)
                    image.setColorArgb(column, row, pixels[row * w + column]);
            }
            texture = new NativeImageBackedTexture(() -> "cheatclient media", image);
            ((AbstractTextureAccessor) texture).cheatclient$setSampler(
                    RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
        } catch (RuntimeException e) {
            if (texture != null) texture.close();
            else image.close();
            throw e;
        }
    }

    /** Scroll a source rectangle within ONE cached glyph, not a series of substring
     * textures. The same renderer scales a long clock horizontally to its reserved box. */
    private void label(DrawContext c, MediaLayout.Rect box, String text, Type type, float align, int color) {
        if (text.isEmpty() || box.w() <= 0 || (color >>> 24) == 0) return;
        TextGlyph glyph = glyph(text, type);
        float advance = glyph.advance();
        float limit = type == Type.CLOCK ? box.w() - 3 : box.w();
        boolean marquee = type == Type.TITLE && advance > limit;
        float offset = type == Type.TITLE ? motion.scroll(advance - limit) : 0f;
        float u = marquee ? glyph.padding + offset * glyph.density : 0f;
        int width = marquee ? Math.round(limit * glyph.density) : glyph.width;
        float fit = marquee || advance <= limit ? 1f : limit / advance;
        float left = box.x() + (box.w() - Math.min(advance, limit)) * align;
        var matrices = c.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(left, box.centerY());
            matrices.scale(fit / glyph.density, 1f / glyph.density);
            c.drawTexture(RenderPipelines.GUI_TEXTURED, glyph.id, marquee ? 0 : -glyph.padding,
                    -glyph.height / 2, u, 0f, width, glyph.height,
                    width, glyph.height, glyph.width, glyph.height, color);
        } finally {
            matrices.popMatrix();
        }
    }

    @Override
    public void renderWidget(DrawContext context, boolean preview) {
        if (!preview && (mc.currentScreen instanceof ClickGuiScreen
                || mc.currentScreen instanceof HandledScreen<?> || HudEditor.isOpen())) return;
        renderContent(context, preview, Double.NaN, Double.NaN);
    }

    /** Applies to containers only, after the screen has rendered (not also in the HUD pass). */
    public void renderOverScreen(DrawContext context) {
        renderOverScreen(context, Double.NaN, Double.NaN);
    }

    private void renderOverScreen(DrawContext context, double mouseX, double mouseY) {
        if (!(mc.currentScreen instanceof HandledScreen<?>) || !isEnabled() || mc.player == null
                || mc.options.hudHidden || HudEditor.isOpen()) return;
        UiFont.setScale(1f);
        renderContent(context, false, mouseX, mouseY);
    }

    private void registerScreenOverlay() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof HandledScreen<?>) {
                rendered = null;
                MediaContainerInput.register(screen, this);
                ScreenEvents.afterRender(screen).register((ignored, context, x, y, tickDelta) ->
                        renderOverScreen(context, x, y));
            }
        });
    }

    private void renderContent(DrawContext c, boolean preview, double mouseX, double mouseY) {
        renderContent(c, preview, mouseX, mouseY, System.nanoTime());
    }

    private MediaLayout.Hit hit(MediaLayout l, double dx, double dy) {
        return l.hit(dx, dy, showProgress.get(), coverRadius.get().intValue());
    }

    private void renderContent(DrawContext c, boolean preview, double mouseX, double mouseY, long now) {
        boolean sample = preview && title.isEmpty();
        if (!MediaLayout.visible(preview, title.isEmpty(), hideWithoutMusic.get())) {
            rendered = null;
            return;
        }
        String name = sample ? "Midnight City" : title;
        String by = sample ? "M83" : artist;
        double position = sample ? 83 : clock.displayedPosition(System.currentTimeMillis());
        double length = sample ? 225 : clock.durationSeconds;
        boolean playing = sample || "playing".equalsIgnoreCase(clock.status);
        // Decide expansion from the last visible bounds, never from a hypothetical
        // full panel. Growing around the same anchor contains the initial hover.
        MediaLayout.Hit pointer = rendered == null ? MediaLayout.Hit.OUTSIDE
                : rendered.expansionHit(mouseX - renderedX, mouseY - renderedY,
                        showProgress.get(), coverRadius.get().intValue());
        collapsed = motion.collapse(now, playing, autoCollapse.get(), smoothTrack.get(),
                preview || name.isEmpty(), pointer, MediaContainerInput.active(mc.currentScreen));
        MediaLayout l = geometry(preview);
        int x = appearance.screenX(mc.getWindow().getScaledWidth(), l.width, offsetX());
        int y = appearance.screenY(mc.getWindow().getScaledHeight(), l.height, offsetY());
        renderedX = x;
        renderedY = y;
        renderedKey = coverTrackKey;
        rendered = preview ? null : l;
        MediaLayout.Hit hover = hit(l, mouseX - x, mouseY - y);
        Artwork art = sample ? demoArt : liveArt;
        motion.update(now, sample ? "preview" : coverTrackKey, art.version,
                playing, length > 0 ? position / length : 0, hover);

        purgeText();
        var matrices = c.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(x, y);
            matrices.scale(l.scaleX, l.scaleY);
            int background = appearance.tint.get() == 0 ? Theme.BACKGROUND : appearance.tint.get();
            if (l.collapsed > 0 && l.collapsed < 1) {
                transitionPanel.draw(c, l.card, background, appearance.opacity.get().floatValue(),
                        appearance.radius.get().intValue(), appearance.border.get().intValue());
            } else {
                appearance.draw(c, 0, 0, l.card.w(), l.card.h());
            }
            if (l.empty) {
                label(c, new MediaLayout.Rect(8, 6, 24, 24), "\uE405", Type.NOTE, .5f, Theme.ACCENT);
                label(c, l.title, "Нет трека", Type.TITLE, 0f, Theme.TEXT_DIM);
                return;
            }

            int accent = albumColors.get() && art.ready()
                    ? art.data.readableAccent(background, Theme.ACCENT) : Theme.ACCENT;
            if (l.showCover) drawCover(c, l, art);
            drawLabels(c, l, name, by);
            if (l.equalizer != null && equalizer.get()) drawEqualizer(c, l, accent);
            if (l.details > 0) drawTimeline(c, l, position, length, accent);
            drawTransport(c, l, accent);
        } finally {
            matrices.popMatrix();
        }
    }

    private static int detail(MediaLayout l, int color) {
        return Theme.alpha(color, Math.round((color >>> 24) * l.details));
    }

    private void drawCover(DrawContext c, MediaLayout l, Artwork art) {
        MediaLayout.Rect box = l.art;
        if (art.ready()) {
            int alpha = smoothTrack.get() ? Math.round(255 * motion.coverAlpha()) : 255;
            c.drawTexture(RenderPipelines.GUI_TEXTURED, art.id, box.x(), box.y(), 0f, 0f,
                    box.w(), box.h(), MediaArt.SIZE, MediaArt.SIZE, MediaArt.SIZE, MediaArt.SIZE,
                    detail(l, Theme.alpha(0xFFFFFFFF, alpha)));
        } else {
            Theme.rounded(c, box.x(), box.y(), box.w(), box.h(), coverRadius.get().intValue(), detail(l, 0x22FFFFFF));
            label(c, box, "\uE405", Type.NOTE, .5f, detail(l, Theme.TEXT_DIM));
        }
    }

    private void drawLabels(DrawContext c, MediaLayout l, String name, String by) {
        int density = density();
        if (!name.equals(previousTitle) || !by.equals(previousArtist)
                || previousTextWidth != l.artist.w() || previousTextScale != density) {
            shownTitle = trimText(name, Type.TITLE, density, 960);
            shownArtist = l.details > 0 ? trimText(by, Type.ARTIST, density, l.artist.w()) : "";
            previousTitle = name;
            previousArtist = by;
            previousTextWidth = l.artist.w();
            previousTextScale = density;
        }
        int alpha = smoothTrack.get() ? Math.round(255 * motion.titleAlpha()) : 255;
        float align = l.compact ? 0f : .5f * (1f - l.collapsed);
        label(c, l.title, shownTitle, Type.TITLE, align, Theme.alpha(Theme.TEXT, alpha));
        label(c, l.artist, shownArtist, Type.ARTIST, align,
                detail(l, Theme.alpha(Theme.mix(Theme.TEXT_DIM, Theme.TEXT, .35f), alpha)));
    }

    private void drawTransport(DrawContext c, MediaLayout l, int accent) {
        if (l.details > 0) {
            label(c, l.previous, "prev", Type.TRANSPORT, .5f,
                    detail(l, Theme.mix(Theme.TEXT, accent, motion.previousHover)));
            label(c, l.next, "next", Type.TRANSPORT, .5f,
                    detail(l, Theme.mix(Theme.TEXT, accent, motion.nextHover)));
        }
        int button = Theme.mix(accent, 0xFFFFFFFF, .19f * motion.playHover);
        Theme.circle(c, l.play.centerX(), l.play.centerY(), l.play.w() / 2f, button);
        int ink = MediaArt.iconInk(button);
        int paused = Math.round(255 * motion.playing);
        label(c, l.play, "play", Type.TRANSPORT, .5f, Theme.alpha(ink, 255 - paused));
        label(c, l.play, "pause", Type.TRANSPORT, .5f, Theme.alpha(ink, paused));
    }

    private void drawTimeline(DrawContext c, MediaLayout l, double position, double length, int accent) {
        if (showTime.get()) {
            int muted = detail(l, Theme.mix(Theme.TEXT_DIM, Theme.TEXT, .48f));
            label(c, l.elapsed, length > 0 ? elapsedLabel.get(position) : TIME_PLACEHOLDER, Type.CLOCK, 0, muted);
            label(c, l.duration, length > 0 ? durationLabel.get(length) : TIME_PLACEHOLDER, Type.CLOCK, 1, muted);
        }
        if (!showProgress.get()) return;
        float y = l.seek.centerY();
        int track = detail(l, Theme.mix(Theme.BORDER, Theme.TEXT_DIM, .30f));
        capsule(c, l.seek.x(), y - 1.25f, l.seek.w(), 2.5f, track);
        if (length <= 0) return;
        accent = detail(l, accent);
        float x = l.thumbX(motion.progress);
        capsule(c, l.seek.x(), y - 1.25f, x - l.seek.x(), 2.5f, accent);
        dot(c, x, y, MediaLayout.THUMB, accent);
    }

    private void drawEqualizer(DrawContext c, MediaLayout l, int accent) {
        int color = detail(l, Theme.alpha(accent, 214));
        MediaLayout.Rect bounds = l.equalizer;
        // Without artwork, balance the centered transport with twin five-bar banks.
        int count = l.showCover ? 11 : 5;
        for (int i = 0; i < count; i++) {
            float height = Math.min(bounds.h(), motion.barHeight(l.showCover ? i : 2 * i));
            float center = bounds.centerX() + (i - count / 2) * 4;
            float top = bounds.centerY() - height / 2;
            capsule(c, center - 1, top, 2, height, color);
            if (!l.showCover) capsule(c, l.card.w() - center - 1, top, 2, height, color);
        }
    }

    // Dynamic dimensions never enter UiShape's cache. Transform two fixed caps and
    // fill a unit rectangle instead of allocating a unique texture at every frame.
    private static void capsule(DrawContext c, float x, float y, float w, float h, int color) {
        float diameter = Math.min(w, h);
        if (diameter <= 0) return;
        float r = diameter / 2;
        dot(c, x + r, y + r, diameter, color);
        if (w == h) return;
        dot(c, x + w - r, y + h - r, diameter, color);
        var matrices = c.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(x + (w > h ? r : 0), y + (h > w ? r : 0));
            matrices.scale(w > h ? w - diameter : w, h > w ? h - diameter : h);
            c.fill(0, 0, 1, 1, color);
        } finally {
            matrices.popMatrix();
        }
    }

    private static void dot(DrawContext c, float x, float y, float diameter, int color) {
        var matrices = c.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(x, y);
            matrices.scale(diameter / 16, diameter / 16);
            Theme.circle(c, 0, 0, 8, color);
        } finally {
            matrices.popMatrix();
        }
    }

    /** Two white masks in one bounded nine-slice atlas. Only the radius or
     * border can invalidate it; animated dimensions never become texture keys. */
    private static final class TransitionPanel {
        private static final int SIDE = 36, EDGE = 17, DENSITY = 4;
        private final Identifier id = Identifier.of("cheatclient", "media_transition");
        private int key = -1;

        void clear() {
            if (key >= 0) destroy(id);
            key = -1;
        }

        void draw(DrawContext c, MediaLayout.Rect card, int color, float opacity, int radius, int border) {
            int wanted = radius * 4 + border;
            if (wanted != key) {
                clear();
                BufferedImage masks = new BufferedImage(SIDE * DENSITY, 2 * SIDE * DENSITY,
                        BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = masks.createGraphics();
                try {
                    g.scale(DENSITY, DENSITY);
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.setColor(java.awt.Color.WHITE);
                    g.fillRoundRect(0, 0, SIDE, SIDE, radius * 2, radius * 2);
                    for (int i = 0; i < border; i++) {
                        int r = Math.max(0, radius - i), size = SIDE - 2 * i - 1;
                        g.draw(new java.awt.geom.RoundRectangle2D.Float(i + .5f, SIDE + i + .5f,
                                size, size, 2 * r, 2 * r));
                    }
                } finally {
                    g.dispose();
                }
                upload(id, masks);
                key = wanted;
            }
            slices(c, card, 0, Theme.alpha(color, Math.round(255 * opacity / 100)));
            if (border > 0) slices(c, card, SIDE, Theme.alpha(Theme.TEXT, 34));
        }

        private void slices(DrawContext c, MediaLayout.Rect card, int offset, int color) {
            for (int row = 0; row < 3; row++) {
                int y = row == 0 ? 0 : row == 1 ? EDGE : card.h() - EDGE;
                int v = row == 0 ? 0 : row == 1 ? EDGE : SIDE - EDGE;
                for (int col = 0; col < 3; col++) {
                    if (offset > 0 && row == 1 && col == 1) continue;
                    int x = col == 0 ? 0 : col == 1 ? EDGE : card.w() - EDGE;
                    int u = col == 0 ? 0 : col == 1 ? EDGE : SIDE - EDGE;
                    c.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y,
                            u * DENSITY, (offset + v) * DENSITY,
                            col == 1 ? card.w() - EDGE * 2 : EDGE,
                            row == 1 ? card.h() - EDGE * 2 : EDGE,
                            (col == 1 ? SIDE - EDGE * 2 : EDGE) * DENSITY,
                            (row == 1 ? SIDE - EDGE * 2 : EDGE) * DENSITY,
                            SIDE * DENSITY, 2 * SIDE * DENSITY, color);
                }
            }
        }
    }

    /** One cropped image and one GPU texture per source (live or editor demo).
     * Remasking only happens on a tick after a radius/cover-size change. */
    private static final class Artwork {
        final Identifier id;
        MediaArt data;
        int version;
        private final MediaArt.UploadRetry uploadRetry = new MediaArt.UploadRetry();
        private boolean uploaded;

        Artwork(String path) {
            id = Identifier.of("cheatclient", path);
        }

        boolean ready() { return data != null && uploaded; }

        void set(MediaArt next) {
            clear();
            data = next;
            version++;
        }

        void prepare(int radius, int side) {
            if (data == null) return;
            int key = radius * 512 + side;
            if (!uploadRetry.shouldTry(key, System.nanoTime())) return;
            if (uploaded) destroy(id);
            uploaded = false;
            try {
                upload(id, data.masked(radius, side));
                uploaded = true;
                uploadRetry.succeeded(key);
            } catch (RuntimeException e) {
                uploadRetry.failed(key, System.nanoTime());
                CheatClient.LOGGER.warn("Could not upload media artwork {}", id, e);
            }
        }

        void clear() {
            if (uploaded) destroy(id);
            uploaded = false;
            uploadRetry.reset();
            data = null;
        }
    }

    /** Also runs for disabled widgets while arranging a sample in the editor. */
    private void prepareArtwork() {
        if (RenderSystem.tryGetDevice() == null) return;
        boolean sample = HudEditor.isOpen() && showCover.get() && title.isEmpty();
        if (sample && demoArt.data == null) demoArt.set(MediaArt.demo());
        if (!sample && demoArt.data != null) demoArt.clear();
        Artwork art = sample ? demoArt : liveArt;
        if (art.data != null && (showCover.get() || albumColors.get()))
            art.prepare(coverRadius.get().intValue(), geometry().artSize);
    }

    /** The cover may arrive later than the metadata, or be replaced while we read it.
     * A pending/failed sample must never borrow the last track's texture. */
    private void refreshCover(String sha) {
        if (sha.equals(loadedSha)) return;
        clearCover();
        if (sha.isEmpty()) return;
        try {
            byte[] bytes = bridge.confirmedCover(sha);
            if (bytes == null) return;
            loadedSha = sha;
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) throw new IOException("Unsupported cover image");
            liveArt.set(MediaArt.from(image));
        } catch (IOException | RuntimeException exception) {
            logHelperProblem("Media cover failed to load from {}", bridge.coverFile(), exception);
        }
    }

    private void clearCover() {
        loadedSha = "";
        liveArt.clear();
    }

    private void refresh(long now, boolean force) {
        if (!force && now - lastRead < READ_INTERVAL_MS) return;
        lastRead = now;
        if (bridge == null || helper == null || !helper.isAlive()) {
            resetTrack();
            return;
        }
        MediaBridgeProtocol.Sample next;
        try {
            next = bridge.read();
        } catch (IOException ignored) {
            // Missing, incomplete or in the middle of an atomic publication.
            next = null;
        }
        if (!motion.keepTrack(now, next != null)) {
            resetTrack();
            return;
        }
        if (next == null) return;
        boolean changed = !next.sameTrack(current);
        if (changed) {
            coverTrackKey = next.source() + ":" + next.track();
            clearCover();
        }
        updateClock(next, changed, now);
        current = next;
        artist = next.artist();
        refreshCover(next.sha());
    }

    private void updateClock(MediaBridgeProtocol.Sample next, boolean trackChanged, long now) {
        clock.update(next, trackChanged, now);
        title = next.title();
    }

    /** The same clock drives rendering, playback nudges and the isolated regression checks. */
    static final class PlaybackClock {
        // SMTC can accept a command before its position changes. A repeated ACK must
        // never renew this window; the command timeout also bounds a late first ACK.
        private static final long SEEK_SETTLE_MS = 1_250L;
        long pendingSeek;
        private long pendingSeekAt;
        private long acceptedAt = -1;
        private double seekTarget;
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

        void reset() {
            pendingSeek = 0;
            acceptedAt = -1;
            status = "";
            positionSeconds = 0.0;
            positionAt = 0L;
            resyncTarget = Double.NaN;
            durationSeconds = 0.0;
            lastReportedPosition = -1.0;
        }

        void seek(long request, double target, long now) {
            pendingSeek = request;
            pendingSeekAt = now;
            acceptedAt = -1;
            // The wire command has integer seconds; preserve fractional feedback until confirmed.
            seekTarget = Math.min(durationSeconds, Math.round(target));
            anchor(target, now);
        }

        private void anchor(double seconds, long now) {
            positionSeconds = seconds;
            positionAt = now;
            resyncTarget = Double.NaN;
        }

        private boolean seekSettled(MediaBridgeProtocol.Sample sample, long now) {
            long age = now - pendingSeekAt;
            if (sample.seekAck() == -pendingSeek || age >= MediaBridgeProtocol.COMMAND_TIMEOUT_MS) {
                return true; // explicit refusal, no response, or no usable position after acceptance
            }
            if (sample.seekAck() == pendingSeek) {
                if (acceptedAt < 0) acceptedAt = now;
                double offset = sample.position() - seekTarget;
                // Do not mistake a previous command's delayed position for this command.
                if (Math.abs(offset) <= POSITION_EPSILON
                        || ("playing".equals(sample.status()) && offset >= 0 && offset <= age / 1000.0 + 0.25)) {
                    return true;
                }
            }
            return acceptedAt >= 0 && now - acceptedAt >= SEEK_SETTLE_MS;
        }

        void update(MediaBridgeProtocol.Sample next, boolean trackChanged, long now) {
            double nextDuration = next.duration(), nextPosition = next.position();
            boolean statusChanged = !status.equalsIgnoreCase(next.status());
            boolean playing = "playing".equalsIgnoreCase(next.status());
            trackChanged |= Math.abs(nextDuration - durationSeconds) > 0.5;
            if (trackChanged || nextDuration <= 0 || (pendingSeek != 0 && seekSettled(next, now))) {
                // A failed/stale seek must also restore an unchanged (paused) source position.
                pendingSeek = 0;
                acceptedAt = -1;
                lastReportedPosition = nextPosition;
                anchor(nextDuration > 0 ? nextPosition : 0, now);
            } else {
                // Rebase before applying the new status. Never accumulate the paused interval.
                if (statusChanged) anchor(displayedPosition(now), now);
                if (pendingSeek != 0) {
                    // Keep the latest fallback even if the helper misses subsequent publications.
                    lastReportedPosition = nextPosition;
                } else if (Math.abs(nextPosition - lastReportedPosition) > POSITION_EPSILON) {
                    lastReportedPosition = nextPosition;
                    if (!playing && !statusChanged) {
                        anchor(nextPosition, now); // external seek while already paused
                    } else if (playing) {
                        if (Math.abs(nextPosition - displayedPosition(now)) <= MAX_CLOCK_STEP_SECONDS) {
                            anchor(nextPosition, now);
                        } else {
                            resyncTarget = nextPosition;
                        }
                    }
                }
            }
            status = next.status();
            durationSeconds = nextDuration;
            positionSeconds = Math.clamp(positionSeconds, 0.0, durationSeconds);
            if (!Double.isNaN(resyncTarget)) {
                resyncTarget = Math.clamp(resyncTarget, 0.0, durationSeconds);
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
        void stepResync(long now) {
            // Polling can fail for an entire command window. Never leave an optimistic
            // seek stuck on screen just because no further usable file was published.
            if (pendingSeek != 0 && now - pendingSeekAt >= MediaBridgeProtocol.COMMAND_TIMEOUT_MS) {
                pendingSeek = 0;
                acceptedAt = -1;
                anchor(Math.clamp(lastReportedPosition, 0.0, durationSeconds), now);
            }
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
        double displayedPosition(long now) {
            double base = Math.max(0.0, Math.min(positionSeconds, durationSeconds));
            if (durationSeconds <= 0.0 || !"playing".equalsIgnoreCase(status)) {
                return base;
            }
            return Math.min(durationSeconds, base + Math.max(0L, now - positionAt) / 1000.0);
        }
    }

    /**
     * Raw GLFW key read instead of a key callback: this runs from the client tick, which
     * keeps ticking while a screen (the ClickGUI) is open, while vanilla drops key state
     * for the game in that case. The HUD editor suppresses commands but still updates
     * the key edges, so a held nudge key cannot control playback when the editor closes.
     */
    private void pollKeys(long now, boolean allowCommands) {
        if (mc.getWindow() == null) {
            return;
        }
        long handle = mc.getWindow().getHandle();
        int pauseKey = pause.get();
        if (pauseKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, pauseKey) == GLFW.GLFW_PRESS;
            if (allowCommands && down && !pauseWasDown) {
                command("playpause");
            }
            pauseWasDown = down;
        }
        int nextKey = next.get();
        if (nextKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, nextKey) == GLFW.GLFW_PRESS;
            if (allowCommands && down && !nextWasDown) {
                command("next");
            }
            nextWasDown = down;
        }
        int prevKey = prev.get();
        if (prevKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, prevKey) == GLFW.GLFW_PRESS;
            if (allowCommands && down && !prevWasDown) {
                command("prev");
            }
            prevWasDown = down;
        }
        int seekBackKey = seekBack.get();
        if (seekBackKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, seekBackKey) == GLFW.GLFW_PRESS;
            if (allowCommands && down && !seekBackWasDown) {
                seekBy(now, -SEEK_STEP_SECONDS);
            }
            seekBackWasDown = down;
        }
        int seekForwardKey = seekForward.get();
        if (seekForwardKey != GLFW.GLFW_KEY_UNKNOWN) {
            boolean down = GLFW.glfwGetKey(handle, seekForwardKey) == GLFW.GLFW_PRESS;
            if (allowCommands && down && !seekForwardWasDown) {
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
        seekTo(clock.displayedPosition(now) + deltaSeconds);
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
        if (clock.durationSeconds <= 0.0) return;
        double target = Math.clamp(seconds, 0.0, clock.durationSeconds);
        long request = command("seek:" + Math.round(target));
        if (request == 0) return;
        clock.seek(request, target, System.currentTimeMillis());
        motion.progress = clock.durationSeconds > 0 ? (float) (target / clock.durationSeconds) : 0f;
    }

    /** Only the actual on-screen container overlay owns playback clicks.
     * The editor always owns its drag; a hidden empty player has no input surface. */
    public boolean handleClick(double mouseX, double mouseY, int button) {
        if (!isEnabled() || mc.player == null || mc.options.hudHidden || HudEditor.isOpen()
                || !(mc.currentScreen instanceof HandledScreen<?>)
                || !MediaLayout.visible(false, title.isEmpty(), hideWithoutMusic.get())) return false;
        // Input can arrive between frames. Do not advance time, switch control
        // layouts, or dispatch a command for a new track beneath an old frame.
        MediaLayout l = rendered;
        if (l == null) return false;
        double dx = mouseX - renderedX, dy = mouseY - renderedY;
        MediaLayout.Hit hit = hit(l, dx, dy);
        if (hit == MediaLayout.Hit.OUTSIDE) return false;
        if (button != 0 || title.isEmpty() || !coverTrackKey.equals(renderedKey)) return true;
        switch (hit) {
            case PREVIOUS -> command("prev");
            case PLAY, COVER -> command("playpause");
            case NEXT -> command("next");
            case SEEK -> {
                if (clock.durationSeconds > 0) seekTo(l.seekFraction(dx) * clock.durationSeconds);
            }
            default -> { /* Swallow clicks over the rest of the card. */ }
        }
        return true;
    }

    private long command(String action) {
        if (motion.missing() || bridge == null || current == null || helper == null || !helper.isAlive()
                || !activeFilter.equals(filter())) return 0;
        try {
            return bridge.enqueue(current.source(), current.track(), action);
        } catch (IOException exception) {
            logHelperProblem("Media command could not be queued: {}", exception.toString());
            return 0;
        }
    }

    private static final String SCRIPT = """
            $ErrorActionPreference = 'Stop'
            $dir = Split-Path -Parent $MyInvocation.MyCommand.Path
            $state = Join-Path $dir 'media.txt'
            $cover = Join-Path $dir 'media-cover.png'
            # Keep a handle to THIS JVM. No process enumeration, takeover or cross-client files.
            try {
                $owner = [Diagnostics.Process]::GetProcessById([int]$env:CHEATCLIENT_MEDIA_OWNER)
                [void]$owner.Handle
            } catch { exit 1 }
            function Publish-Bytes([string] $path, [byte[]] $bytes) {
                $tmp = $path + '.tmp'
                [IO.File]::WriteAllBytes($tmp, $bytes)
                if ([IO.File]::Exists($path)) {
                    [IO.File]::Replace($tmp, $path, [System.Management.Automation.Language.NullString]::Value)
                } else {
                    [IO.File]::Move($tmp, $path)
                }
            }
            function Save-State([string] $text) {
                Publish-Bytes $state ([Text.Encoding]::UTF8.GetBytes($text))
            }
            function One-Line([string] $value) {
                return ($value.Replace("`r", ' ').Replace("`n", ' ')).Trim()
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
            function Save-Cover([byte[]] $bytes) {
                if ($bytes.Length -lt 8) { throw 'empty thumbnail' }
                $sha = [Security.Cryptography.SHA256]::Create()
                try { $digest = [BitConverter]::ToString($sha.ComputeHash($bytes)).Replace('-', '') }
                finally { $sha.Dispose() }
                Publish-Bytes $cover $bytes
                return $digest
            }
            function Update-Cover($props) {
                $thumbnail = $props.Thumbnail
                if ($null -eq $thumbnail) { throw 'no thumbnail in media properties' }
                $coverType = [Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime]
                $stream = Await ($thumbnail.OpenReadAsync()) $coverType 2000
                $memory = New-Object System.IO.MemoryStream
                $net = $null
                try {
                    $net = $asStreamForRead.Invoke($null, @($stream))
                    $net.CopyTo($memory)
                    Save-Cover ($memory.ToArray())
                } finally {
                    $memory.Dispose()
                    if ($null -ne $net) { $net.Dispose() } else { $stream.Dispose() }
                }
            }
            $null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
            $sourceId = ''
            $wasAmbiguous = $false
            $sourceGeneration = [long]0
            $trackGeneration = [long]0
            $seekAck = [long]0
            $coverSha = ''
            $lastCoverError = ''
            $lastTitle = ''
            $lastArtist = ''
            $lastAlbum = ''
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
            while (-not $owner.HasExited) {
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
                        $pickedId = [string]$picked.SourceAppUserModelId
                        # A new wrapper alone is not evidence that the one session of an app
                        # changed. Use object identity only to disambiguate concurrent sessions.
                        $matching = 0
                        foreach ($candidate in $sessions) {
                            if ($candidate.SourceAppUserModelId -ceq $pickedId) { $matching++ }
                        }
                        $ambiguous = ($matching -gt 1 -or $pickedId -eq '')
                        $changed = $sourceGeneration -eq 0 -or $pickedId -cne $sourceId -or
                                (($null -eq $session) -ne ($null -eq $picked))
                        if (-not $changed -and $null -ne $picked -and ($wasAmbiguous -or $ambiguous)) {
                            $changed = -not [object]::ReferenceEquals($session.PSObject.BaseObject, $picked.PSObject.BaseObject)
                        }
                        $wasAmbiguous = $ambiguous
                        if ($changed) {
                            # Never reuse title/artist, timeline, art or controls from another session.
                            $sourceGeneration++
                            $sourceId = $pickedId
                            $lastTitle = $lastArtist = $lastAlbum = $coverSha = ''
                            $lastStatus = 'paused'
                            $position = $duration = $seekAck = 0
                            $lastPropsLog = $lastCoverError = ''
                            Save-State "none`n"
                        }
                        $session = $picked
                        $sessionRefreshAt = $nowMs + 2000
                    }
                    if ($null -ne $session) {
                        $props = $null
                        $propsReason = ''
                        try {
                            $props = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties]) 2000
                        } catch {
                            $propsReason = 'props-timeout'
                        }
                        $title = One-Line $props.Title
                        if ($title -eq '') {
                            if ($propsReason -eq '') { $propsReason = 'props-empty' }
                            if ($propsReason -ne $lastPropsLog) {
                                Write-PropsLog $propsReason $lastTitle
                                $lastPropsLog = $propsReason
                            }
                            # A temporary metadata failure can only reuse the same session's last sample.
                            $title = $lastTitle
                            $artist = $lastArtist
                        } else {
                            $artist = One-Line $props.Artist
                            $album = One-Line $props.AlbumTitle
                            if ($title -cne $lastTitle -or $artist -cne $lastArtist -or $album -cne $lastAlbum) {
                                $trackGeneration++
                                $coverSha = $lastCoverError = ''
                                $position = $duration = $seekAck = 0
                                $lastStatus = 'paused'
                            }
                            $lastTitle = $title
                            $lastArtist = $artist
                            $lastAlbum = $album
                            $lastPropsLog = ''
                        }

                        # Take a fresh timeline before seeking. On failure keep only this track's data.
                        $status = $lastStatus
                        $timeline = $null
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
                        } catch { $timeline = $null }
                        $lastStatus = $status

                        # Fixed-width names sort in click order. Delete before dispatch to avoid replays.
                        # Refresh metadata between a successful skip and any subsequent seek.
                        $ackAtRead = $seekAck
                        # A missing timeline still contains the previous position. Do not
                        # attach a success acknowledgement to that stale value.
                        if ($ackAtRead -gt 0 -and ($null -eq $timeline -or $duration -le 0)) { $ackAtRead = 0 }
                        foreach ($path in ([IO.Directory]::GetFiles($dir, '*.cmd') | Sort-Object)) {
                            if ($owner.HasExited) { break }
                            $id = [long][IO.Path]::GetFileNameWithoutExtension($path)
                            $age = ([DateTime]::UtcNow - [IO.File]::GetLastWriteTimeUtc($path)).TotalMilliseconds
                            $request = [IO.File]::ReadAllText($path)
                            [IO.File]::Delete($path)
                            if ($request -notmatch '^([0-9]+) ([0-9]+) (playpause|prev|next|seek:[0-9]+)$') { continue }
                            if ([long]$Matches[1] -ne $sourceGeneration) { continue }
                            $expectedTrack = [long]$Matches[2]
                            $action = $Matches[3]
                            if ($age -ge [long]$env:CHEATCLIENT_MEDIA_TIMEOUT) {
                                if ($action.StartsWith('seek:')) { $seekAck = -$id }
                                continue
                            }
                            if ($action -eq 'playpause') {
                                $null = Await ($session.TryTogglePlayPauseAsync()) ([bool])
                            } elseif ($action -eq 'prev') {
                                if (Await ($session.TrySkipPreviousAsync()) ([bool])) { break }
                            } elseif ($action -eq 'next') {
                                if (Await ($session.TrySkipNextAsync()) ([bool])) { break }
                            } else {
                                $seekAck = -$id
                                if ($expectedTrack -ne $trackGeneration -or $propsReason -ne '' -or
                                        $null -eq $timeline -or $duration -le 0) { continue }
                                # UI position is relative to StartTime; SMTC wants a timeline timestamp.
                                $ticks = $timeline.StartTime.Ticks + [long]$action.Substring(5) * 10000000
                                $ticks = [Math]::Min([long]$ticks, $timeline.EndTime.Ticks)
                                if ($timeline.MaxSeekTime -gt $timeline.MinSeekTime) {
                                    $ticks = [Math]::Max($timeline.MinSeekTime.Ticks, [Math]::Min($ticks, $timeline.MaxSeekTime.Ticks))
                                }
                                if (Await ($session.TryChangePlaybackPositionAsync($ticks)) ([bool])) { $seekAck = $id }
                            }
                        }
                        if ($title -ne '') {
                            # Publish the new identity with NO cover before any slow thumbnail read.
                            $text = "$title`n$artist`n$status`n$position`n$duration`n$trackGeneration`n"
                            # The position above was sampled BEFORE dispatch. Confirm a successful
                            # seek with the next poll, not with this pre-seek timestamp.
                            if ($seekAck -lt 0) { $ackAtRead = $seekAck }
                            $tail = "`n$ackAtRead`n$sourceGeneration"
                            Save-State ($text + $coverSha + $tail)
                            if (-not $coverSha -and $propsReason -eq '') {
                                try {
                                    $coverSha = Update-Cover $props
                                    Save-State ($text + $coverSha + $tail)
                                } catch {
                                    $message = "$($title): $($_.Exception.Message)"
                                    if ($message -ne $lastCoverError) { Write-CoverLog $message }
                                    $lastCoverError = $message
                                }
                            }
                        }
                        if ($propsReason -eq 'props-timeout') {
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
                Start-Sleep -Milliseconds $wait
            }
            """;
}
