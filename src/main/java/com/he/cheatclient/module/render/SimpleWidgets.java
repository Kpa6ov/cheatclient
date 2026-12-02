package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.Locale;

/** The four plain readouts: coordinates, fps, tps with ping, speed — all in pill style. */
public final class SimpleWidgets {
    /** Middle dot between readouts; the escape keeps the source independent of the compiler charset. */
    private static final String SEPARATOR = " \u00B7 ";
    /** Gap between the icon frame and the text, in GUI pixels. */
    private static final int ICON_GAP = 8;

    private static final String[] DIRECTIONS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

    private SimpleWidgets() {
    }

    /** Value measurements and drawing share the same font: the compact regular HUD face. */
    private static int textWidth(String text) {
        return UiFont.HUD.width(MinecraftClient.getInstance().textRenderer, text);
    }

    /** Pill width measured from the actual label: padding, icon and the text itself. */
    private static int pillWidth(String text) {
        return HudStyle.PADDING * 2 + HudStyle.ICON + ICON_GAP + textWidth(text);
    }

    /** Draws a right-aligned value on the shared HUD baseline. */
    private static void drawValueRight(DrawContext context, int x, int y, int width,
                                       String value, int color) {
        UiFont.HUD.drawBaseline(context, MinecraftClient.getInstance().textRenderer, value,
                x + width - HudStyle.PADDING - textWidth(value),
                UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), color);
    }

    /** "X:-67 Y:-14 Z:-88": one labelled string for all three axes, so the width matches. */
    private static String position(double x, double y, double z) {
        return "X:" + (int) Math.floor(x)
                + " Y:" + (int) Math.floor(y)
                + " Z:" + (int) Math.floor(z);
    }

    /** Width of the widest facing label so the pill keeps its width while turning. */
    private static int directionReserve() {
        int widest = 0;
        for (String direction : DIRECTIONS) {
            widest = Math.max(widest, textWidth(direction));
        }
        return widest;
    }

    /** X / Y / Z and the facing direction. */
    public static final class Coord extends HudWidget {
        private int width;

        public Coord() {
            super("CoordWidget", "Координаты и направление", -170, -60);
        }

        public int widgetWidth() {
            return width;
        }

        public int widgetHeight() {
            return HudStyle.HEIGHT;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            String pos = preview
                    ? position(-67, -14, -88)
                    : position(mc.player.getX(), mc.player.getY(), mc.player.getZ());
            String dir = preview ? "N" : facing();
            width = pillWidth(pos) + directionReserve();
            int textX = HudStyle.begin(context, x, y, width, HudStyle.Icon.COMPASS, Theme.ACCENT);
            UiFont.HUD.drawBaseline(context, mc.textRenderer, pos, textX,
                    UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), Theme.TEXT);
            drawValueRight(context, x, y, width, dir, Theme.ACCENT);
        }

        private String facing() {
            float yaw = mc.player.getYaw() % 360f;
            if (yaw < 0) {
                yaw += 360f;
            }
            return DIRECTIONS[Math.round(yaw / 45f) % 8];
        }
    }

    /** Frames per second. */
    public static final class Fps extends HudWidget {
        private int width;

        public Fps() {
            super("FpsWidget", "Кадры в секунду", -170, -40);
        }

        public int widgetWidth() {
            return width;
        }

        public int widgetHeight() {
            return HudStyle.HEIGHT;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            String text = (preview ? 100 : MinecraftClient.getInstance().getCurrentFps()) + " FPS";
            width = pillWidth(text);
            HudStyle.begin(context, x, y, width, HudStyle.Icon.MONITOR, Theme.ACCENT);
            drawValueRight(context, x, y, width, text, Theme.TEXT);
        }
    }

    /** Client ticks per second and the current ping, one pill. */
    public static final class Tps extends HudWidget {
        private static final long SAMPLE_INTERVAL_MS = 500L;

        private long lastSample;
        private int lastTicks;
        private double tps = 20.0;
        private int width;

        public Tps() {
            super("TpsWidget", "Частота клиентских тиков и пинг (серверный TPS недоступен клиенту)",
                    -170, -20);
        }

        public int widgetWidth() {
            return width;
        }

        public int widgetHeight() {
            return HudStyle.HEIGHT;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (!preview) {
                update();
            }
            double value = preview ? 20.0 : tps;
            int latency = preview ? 67 : ping();
            String text = String.format(Locale.ROOT, "%.1f TPS", value) + SEPARATOR + latency + " ms";
            width = pillWidth(text);
            HudStyle.begin(context, x, y, width, HudStyle.Icon.CLOCK, Theme.ACCENT);
            drawValueRight(context, x, y, width, text, Theme.ACCENT);
        }

        private void update() {
            long now = System.currentTimeMillis();
            if (lastSample == 0L) {
                lastSample = now;
                lastTicks = ticks();
                return;
            }
            if (now - lastSample < SAMPLE_INTERVAL_MS) {
                return;
            }
            double seconds = (now - lastSample) / 1000.0;
            int delta = ticks() - lastTicks;
            if (delta < 0) {
                delta = 0;
            }
            double measured = Math.min(20.0, delta / seconds);
            tps = tps * 0.5 + measured * 0.5;
            lastSample = now;
            lastTicks = ticks();
        }

        private int ticks() {
            return mc.world == null ? 0 : (int) (mc.world.getTime() & 0x7FFFFFFF);
        }

        private int ping() {
            if (mc.player == null || mc.getNetworkHandler() == null) {
                return 0;
            }
            var entry = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
            return entry == null ? 0 : entry.getLatency();
        }
    }

    /** Speed in blocks per second; sampled exactly once per tick, not per frame. */
    public static final class Speed extends HudWidget {
        private double speed;
        private String text = "0.0";
        private int lastTick = -1;
        private double lastX;
        private double lastZ;
        private boolean primed;
        private int width;

        @Override
        public void onTick() {
            if (mc.player == null || mc.world == null) {
                text = "0.0";
                return;
            }
            int tick = (int) mc.world.getTime();
            if (tick == lastTick) {
                return;
            }
            lastTick = tick;
            double px = mc.player.getX();
            double pz = mc.player.getZ();
            if (!primed) {
                lastX = px;
                lastZ = pz;
                primed = true;
                return;
            }
            double dx = px - lastX;
            double dz = pz - lastZ;
            lastX = px;
            lastZ = pz;
            double instant = Math.sqrt(dx * dx + dz * dz) * 20.0;
            speed = speed * 0.6 + instant * 0.4;
            if (speed < 0.05) {
                speed = 0.0;
            }
            text = String.format(Locale.ROOT, "%.1f", speed);
        }

        public Speed() {
            super("SpeedWidget", "Скорость в блоках в секунду", -170, 0);
        }

        public int widgetWidth() {
            return width;
        }

        public int widgetHeight() {
            return HudStyle.HEIGHT;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            String label = (preview ? "5.7" : text) + " b/s";
            width = pillWidth(label);
            HudStyle.begin(context, x, y, width, HudStyle.Icon.SPEED, Theme.ACCENT);
            drawValueRight(context, x, y, width, label, Theme.ACCENT);
        }
    }
}