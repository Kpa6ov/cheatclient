package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.Locale;

/** The four plain readouts: coordinates, fps+ping, tps, speed. */
public final class SimpleWidgets {
    private SimpleWidgets() {
    }

    private static void label(DrawContext context, String text, int x, int y, int color) {
        UiFont.SMALL.draw(context, MinecraftClient.getInstance().textRenderer, text, x, y, color);
    }

    private static void valueRight(DrawContext context, String text, int right, int y, int color) {
        UiFont.SMALL_BOLD.drawRight(context, MinecraftClient.getInstance().textRenderer, text, right, y, color);
    }

    /** X / Y / Z and the facing direction. */
    public static final class Coord extends HudWidget {
        public Coord() {
            super("CoordWidget", "Координаты и направление", -170, -60);
        }

        public int widgetWidth() {
            return 108;
        }

        public int widgetHeight() {
            return 16;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            String pos = preview ? "128 / 64 / -342" : String.format(Locale.ROOT, "%d / %d / %d",
                    (int) Math.floor(mc.player.getX()), (int) Math.floor(mc.player.getY()),
                    (int) Math.floor(mc.player.getZ()));
            String dir = preview ? "N" : facing();
            label(context, pos, x, y, Theme.TEXT);
            valueRight(context, dir, x + widgetWidth(), y, Theme.ACCENT);
        }

        private String facing() {
            float yaw = mc.player.getYaw() % 360f;
            if (yaw < 0) {
                yaw += 360f;
            }
            String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
            return names[Math.round(yaw / 45f) % 8];
        }
    }

    /** FPS and ping. */
    public static final class Fps extends HudWidget {
        public Fps() {
            super("FpsWidget", "FPS и пинг", -170, -40);
        }

        public int widgetWidth() {
            return 96;
        }

        public int widgetHeight() {
            return 28;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            String fps = preview ? "144" : String.valueOf(MinecraftClient.getInstance().getCurrentFps());
            int ping = preview ? 32 : ping();
            label(context, "FPS", x, y, Theme.TEXT_DIM);
            valueRight(context, fps, x + widgetWidth(), y, Theme.ACCENT);
            label(context, "PING", x, y + 12, Theme.TEXT_DIM);
            valueRight(context, ping + "ms", x + widgetWidth(), y + 12, 0xFF9A9DA6);
        }

        private int ping() {
            if (mc.player == null || mc.getNetworkHandler() == null) {
                return 0;
            }
            var entry = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
            return entry == null ? 0 : entry.getLatency();
        }
    }

    /** Ticks per second estimated from the client tick counter. */
    public static final class Tps extends HudWidget {
        private long lastSample;
        private int lastTicks;
        private double tps = 20.0;

        public Tps() {
            super("TpsWidget", "TPS сервера", -170, -20);
        }

        public int widgetWidth() {
            return 84;
        }

        public int widgetHeight() {
            return 16;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (!preview) {
                update();
            }
            label(context, "TPS", x, y, Theme.TEXT_DIM);
            valueRight(context, preview ? "20.0" : String.format(Locale.ROOT, "%.1f", tps),
                    x + widgetWidth(), y, Theme.ACCENT);
        }

        private void update() {
            long now = System.currentTimeMillis();
            if (lastSample == 0L) {
                lastSample = now;
                return;
            }
            if (now - lastSample < 1000L) {
                return;
            }
            double seconds = (now - lastSample) / 1000.0;
            tps = Math.min(20.0, minecraftTicks() / seconds);
            lastSample = now;
            lastTicks = minecraftTicks();
        }

        private int minecraftTicks() {
            return mc.world == null ? 0 : (int) (mc.world.getTime() % Integer.MAX_VALUE);
        }
    }

    /** Horizontal speed in blocks per second. */
    public static final class Speed extends HudWidget {
        private double lastX;
        private double lastZ;
        private double speed;

        public Speed() {
            super("SpeedWidget", "Скорость в блоках в секунду", -170, 0);
        }

        public int widgetWidth() {
            return 92;
        }

        public int widgetHeight() {
            return 16;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            if (!preview) {
                update();
            }
            label(context, "SPEED", x, y, Theme.TEXT_DIM);
            valueRight(context, preview ? "6.4" : String.format(Locale.ROOT, "%.1f", speed),
                    x + widgetWidth(), y, Theme.ACCENT);
        }

        private void update() {
            if (mc.player == null) {
                return;
            }
            double dx = mc.player.getX() - lastX;
            double dz = mc.player.getZ() - lastZ;
            lastX = mc.player.getX();
            lastZ = mc.player.getZ();
            double instant = Math.sqrt(dx * dx + dz * dz) * 20.0;
            speed = speed * 0.6 + instant * 0.4;
        }
    }
}
