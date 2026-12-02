package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import java.util.Locale;

/** The four plain readouts: coordinates, fps+ping, tps, speed — all in pill style. */
public final class SimpleWidgets {
    private SimpleWidgets() {
    }

    /** X / Y / Z and the facing direction. */
    public static final class Coord extends HudWidget {
        public Coord() {
            super("CoordWidget", "Координаты и направление", -170, -60);
        }

        private int width = 112;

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
                    ? "X 128  Y 64  Z -342"
                    : String.format(Locale.ROOT, "X %d  Y %d  Z %d",
                    (int) Math.floor(mc.player.getX()), (int) Math.floor(mc.player.getY()),
                    (int) Math.floor(mc.player.getZ()));
            String dir = preview ? "N" : facing();
            int textWidth = UiFont.SMALL.width(mc.textRenderer, pos);
            int dirWidth = UiFont.SMALL.width(mc.textRenderer, dir);
            width = HudStyle.PADDING * 2 + HudStyle.ICON + 8 + textWidth + 8 + dirWidth;
            int textX = HudStyle.begin(context, x, y, width, HudStyle.Icon.COMPASS, Theme.ACCENT);
            UiFont.SMALL.drawBaseline(context, mc.textRenderer, pos, textX,
                    UiFont.SMALL.baselineInBox(y, HudStyle.HEIGHT), Theme.TEXT);
            HudStyle.end(context, x, y, width, dir, Theme.ACCENT);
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

    /** FPS and ping, two pills stacked. */
    public static final class Fps extends HudWidget {
        public Fps() {
            super("FpsWidget", "FPS и пинг", -170, -40);
        }

        public int widgetWidth() {
            return 96;
        }

        public int widgetHeight() {
            return HudStyle.HEIGHT * 2 + 3;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            String fps = preview ? "144" : String.valueOf(MinecraftClient.getInstance().getCurrentFps());
            int ping = preview ? 32 : ping();
            HudStyle.begin(context, x, y, widgetWidth(), HudStyle.Icon.MONITOR, Theme.ACCENT);
            HudStyle.end(context, x, y, widgetWidth(), fps, Theme.TEXT);
            int y2 = y + HudStyle.HEIGHT + 3;
            HudStyle.begin(context, x, y2, widgetWidth(), HudStyle.Icon.SIGNAL, 0xFF9A9DA6);
            HudStyle.end(context, x, y2, widgetWidth(), ping + "ms", 0xFF9A9DA6);
        }

        private int ping() {
            if (mc.player == null || mc.getNetworkHandler() == null) {
                return 0;
            }
            var entry = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
            return entry == null ? 0 : entry.getLatency();
        }
    }

    /** Ticks per second, sampled twice a second. */
    public static final class Tps extends HudWidget {
        private long lastSample;
        private int lastTicks;
        private double tps = 20.0;

        public Tps() {
            super("TpsWidget", "Частота клиентских тиков (серверный TPS недоступен клиенту)", -170, -20);
        }

        public int widgetWidth() {
            return 104;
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
            HudStyle.begin(context, x, y, widgetWidth(), HudStyle.Icon.CLOCK, Theme.ACCENT);
            HudStyle.end(context, x, y, widgetWidth(),
                    preview ? "20.0" : String.format(Locale.ROOT, "%.1f", tps), Theme.ACCENT);
        }

        private void update() {
            long now = System.currentTimeMillis();
            if (lastSample == 0L) {
                lastSample = now;
                lastTicks = ticks();
                return;
            }
            if (now - lastSample < 500L) {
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
    }

    /** Speed in blocks per second; sampled exactly once per tick, not per frame. */
    public static final class Speed extends HudWidget {
        private double speed;
        private String text = "0.0";
        private int lastTick = -1;
        private double lastX;
        private double lastZ;
        private boolean primed;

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
            return 100;
        }

        public int widgetHeight() {
            return HudStyle.HEIGHT;
        }

        public void renderWidget(DrawContext context, boolean preview) {
            int x = screenX();
            int y = screenY();
            HudStyle.begin(context, x, y, widgetWidth(), HudStyle.Icon.SPEED, Theme.ACCENT);
            HudStyle.end(context, x, y, widgetWidth(), preview ? "5.7" : text, Theme.ACCENT);
        }
    }
}
