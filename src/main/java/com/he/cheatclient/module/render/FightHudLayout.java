package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.statistics.CenterData.Fight;
import com.he.cheatclient.gui.statistics.CenterData.Opponent;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import com.he.cheatclient.gui.statistics.CenterData.Side;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.Function;

/** Measurements in design pixels from StatisticsHUD.html. No events or totals are stored here. */
final class FightHudLayout {
    static final int MINIMAL = 0, VERSUS = 1, DETAILED = 2;
    static final int WIDTH = 276, HEADER = 41, ROW = 23, EXTRA = 6, PADDING = 16;
    static final int MINI_PAD = 13, MINI_GAP = 15, MINI_ICON = 15, MINI_SPACE = 6;
    static final int TOTEMS = 4;
    private static final String[] LABELS = {"Удары", "Ср. дальность", "Урон", "Макс. комбо", "Тотемы"};
    private static final String DASH = "—";

    private FightHudLayout() {}

    static String label(int i) { return LABELS[i]; }

    /** Preview and missing measurements use the same unknown marker, never example scores. */
    record Duel(String opponentId, String name, Side self, Side opponent, long seconds, Outcome result) {
        static final Duel EMPTY = new Duel(null, "Соперник", null, null, -1, null);

        static Duel read(Fight fight, boolean complete, Function<String, Side> against) {
            if (fight == null) return EMPTY;
            Opponent peer = fight.opponents().isEmpty() ? null : fight.opponents().getFirst();
            Side mine = peer == null ? fight.self() : against.apply(peer.id());
            // Never compare the sum across all players with just the most recent player.
            if (mine == null && fight.opponents().size() == 1) mine = fight.self();
            return new Duel(peer == null ? null : peer.id(),
                    peer == null ? "Соперник" : peer.name(), mine, peer == null ? null : peer.side(),
                    fight.durationMs() / 1000, complete ? fight.outcome() : null);
        }

        Side side(boolean local) { return local ? self : opponent; }

        String title(boolean time) {
            if (result == null) return time ? clock(seconds) : "";
            return switch (result) {
                case WIN -> "Победа";
                case LOSS -> "Поражение";
                case UNKNOWN -> "Завершён";
            };
        }
    }

    static String clock(long seconds) {
        if (seconds < 0) return "—:—";
        long minutes = seconds / 60;
        return (minutes < 10 ? "0" : "") + minutes + (seconds % 60 < 10 ? ":0" : ":") + seconds % 60;
    }

    static double value(Side side, int metric) {
        if (side == null) return Double.NaN;
        double v = switch (metric) {
            case 0 -> side.hits();
            case 1 -> side.rangeCount() > 0 ? side.rangeSum() / side.rangeCount() : Double.NaN;
            case 2 -> side.damage();
            case 3 -> side.maxCombo();
            case TOTEMS -> side.totems();
            default -> Double.NaN;
        };
        return Double.isFinite(v) && v >= 0 ? v : Double.NaN;
    }

    static String text(Side side, int metric) {
        double number = value(side, metric);
        if (!Double.isFinite(number)) return DASH;
        if (metric == 1 || metric == 2) {
            boolean estimate = metric == 1 ? side.estimatedRange() : side.estimatedDamage();
            String numberText = BigDecimal.valueOf(number).setScale(metric == 1 ? 2 : 1, RoundingMode.HALF_UP)
                    .toPlainString().replace('.', ',');
            return (estimate ? "≈ " : "") + numberText + (metric == 1 ? " м" : "");
        }
        return Long.toString((long) number);
    }

    static int split(Side left, Side right, int metric, int length) {
        double a = value(left, metric), b = value(right, metric);
        if (!Double.isFinite(a + b)) return -1;
        return a + b == 0 ? length / 2 : (int) Math.round(length * (a / (a + b)));
    }

    static int height(int style, int count, boolean header) {
        return style == MINIMAL ? 36 : (header ? HEADER : 0) + 5 + count * (ROW + (style == DETAILED ? EXTRA : 0)) + 7;
    }

    /** Vanilla 1.21.11: 39 above bottom, overlapping extra heart rows, then armor. */
    static int reserve(int screenHeight, double health, double absorption, boolean armor, boolean air, boolean riding) {
        int rows = Math.clamp((long) Math.ceil((health + Math.ceil(absorption)) / 20), 1, 1024);
        int left = 39 + (rows - 1) * Math.max(3, 12 - rows) + (armor ? 10 : 0);
        int right = 39 + (air ? 10 : 0) + (riding ? 20 : 0);
        int preferred = Math.min(88, Math.round(88 * screenHeight / 600f));
        return Math.max(preferred, Math.max(left, right) + 8);
    }

    static float fit(int width, int height, int sw, int sh, int reserve, float scale) {
        int available = sh - 4;
        if (reserve > 0) {
            // At a high GUI scale, avoid putting the default card directly over the crosshair.
            int belowCrosshair = sh - sh / 2 - reserve - 14;
            available = Math.min(available, Math.max(1, belowCrosshair));
        }
        return Math.min(1f, Math.min(Math.max(1, sw - 4) / (width * scale), Math.max(1, available) / (height * scale)));
    }
}
