package com.he.cheatclient.gui.statistics;

/**
 * Design coordinates from StatisticsCenter.html. Keep the 1101 px chart/table column stable
 * while docking the sidebar above the page in narrow windows. Only the body scrolls.
 */
record CenterShellLayout(boolean compact, int w, int h, float scale, int ox, int oy) {
    static final int BODY_WIDTH = 1101, FULL_HEIGHT = 868;
    private static final int[] NAV = {165, 259, 384, 527, 652, 777};
    private static final int[] PERIOD = {0, 63, 135, 219};

    record Rect(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        int cx() { return x + w / 2; }
        int cy() { return y + h / 2; }
        boolean contains(double a, double b) {
            return a >= x && b >= y && a < right() && b < bottom();
        }
    }

    static CenterShellLayout fit(int width, int height, int guiScale, float zoom) {
        int density = Math.max(1, guiScale);
        int desktopMargin = Math.min(Math.max(0, Math.min(width, height) / 8),
                Math.clamp(Math.round(width * .021f), 1, 38));
        float fullDensity = Math.min(1f, Math.min((width-2f*desktopMargin)/1370,
                (height-2f*desktopMargin)/620))*density;
        // Switching to the desktop composition must not make a larger window unusable.
        boolean compact = (long) width * density <= 1120 || fullDensity < .7999f;
        int w = compact ? 1133 : 1370;
        int minH = compact ? 570 : 620;
        // Respect the HTML body padding at standard resolutions. Keep the entire navigation
        // visible on short displays rather than cutting the bottom of the sidebar off.
        int margin = Math.min(Math.max(0, Math.min(width, height) / 8),
                compact ? Math.round(10f / density) : Math.clamp(Math.round(width * .021f), 1, 38));
        float fit = Math.min(1f, Math.min((width - 2f * margin) / w, (height - 2f * margin) / minH));
        float scale = Math.max(.001f, Math.min(fit, Math.max(.8f / density, fit * Math.clamp(zoom, .8f, 1f))));
        int h = Math.clamp((int) Math.floor((height - 2f * margin) / scale), minH, FULL_HEIGHT);
        return new CenterShellLayout(compact, w, h, scale, (width - Math.round(w * scale)) / 2,
                (height - Math.round(h * scale)) / 2);
    }

    CenterShellLayout offset(int y) {
        return y == 0 ? this : new CenterShellLayout(compact, w, h, scale, ox, oy + y);
    }

    int x(int design) { return ox + Math.round(design * scale); }
    int y(int design) { return oy + Math.round(design * scale); }
    double dx(double logical) { return (logical - ox) / scale; }
    double dy(double logical) { return (logical - oy) / scale; }

    Rect logical(Rect b) {
        return new Rect(x(b.x), y(b.y), x(b.right()) - x(b.x), y(b.bottom()) - y(b.y));
    }

    int bodyX() { return compact ? 16 : 242; }
    int bodyY() { return compact ? 145 : 99; }
    int bodyH() { return h - bodyY() - 19; }
    Rect body() { return new Rect(bodyX(), bodyY(), BODY_WIDTH, bodyH()); }
    Rect nav(int i) {
        return compact ? new Rect(NAV[i], 15, NAV[i+1] - NAV[i] - 3, 36)
                : new Rect(16, 110 + 47 * i, 184, 42);
    }
    Rect export() { return compact ? new Rect(794, 15, 113, 36) : new Rect(16, h - 187, 184, 42); }
    Rect profile() { return compact ? new Rect(925, 15, 155, 36) : new Rect(21, h - 57, 175, 36); }
    Rect closeButton() { return compact ? new Rect(w - 42, 20, 26, 26) : new Rect(w - 40, 5, 26, 26); }
    Rect segment() { return new Rect(bodyX() + BODY_WIDTH - 227, bodyY() - 66, 227, 37); }
    Rect period(int i) {
        Rect b = segment();
        return new Rect(b.x + 4 + PERIOD[i], b.y + 4, PERIOD[i+1] - PERIOD[i] - (i == 2 ? 0 : 2), 29);
    }
    Rect server() {
        Rect b = segment();
        return new Rect(b.x - 137, b.y, 128, 36);
    }
    Rect menu() {
        Rect b = server();
        return new Rect(b.right() - 268, b.bottom() + 6, 268, 8 + 34 * 8);
    }

    /** The thumb and inverse use matching travel; drag is anchored where the user grabbed it. */
    Rect thumb(int contentH, int position) {
        int travel = bodyH(), max = Math.max(0, contentH - travel);
        int size = max == 0 ? 0 : Math.max(32, Math.round(travel * (float) travel / contentH));
        int offset = max == 0 ? 0 : Math.round((travel - size) * (float) Math.clamp(position, 0, max) / max);
        return new Rect(bodyX() + BODY_WIDTH + (compact ? 5 : 10), bodyY() + offset, 5, size);
    }
    int drag(int contentH, double y, int grab) {
        int range = bodyH() - thumb(contentH, 0).h;
        if (range == 0 || contentH <= bodyH()) return 0;
        return (int) Math.round(Math.clamp((y - bodyY() - grab) / range, 0, 1) * (contentH - bodyH()));
    }
}
