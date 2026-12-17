package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.gui.statistics.CenterData.Outcome;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.entity.player.SkinTextures;

import java.util.UUID;

import static com.he.cheatclient.module.render.FightHudLayout.*;

/** One renderer for gameplay, the five-second result and the HUD editor. */
final class FightHudRenderer {
    private static final UiFont NUMBER = UiFont.CENTER_13_BOLD, LABEL = UiFont.TAB, NAME = UiFont.NAME_BOLD;
    private static final StatisticsHudIcon[] ICON = {
            StatisticsHudIcon.SWORD, StatisticsHudIcon.RANGE, StatisticsHudIcon.HEART,
            StatisticsHudIcon.BOLT, StatisticsHudIcon.TOTEM
    };
    private static final int VALUE_MAX = 78, NAME_PAD = 12, FACE = 22, FACE_GAP = 7;

    private final FightTracker owner;
    private Duel duel;
    private UUID peer;
    private String title;
    private final String[] own = new String[5], other = new String[5];

    FightHudRenderer(FightTracker owner) {
        this.owner = owner;
        display(Duel.EMPTY);
    }

    /** Format only changed immutable comparisons, not every frame or geometry query. */
    void display(Duel next) {
        if (next.equals(duel)) return;
        duel = next;
        title = next.title(true);
        peer = null;
        if (next.opponentId() != null) {
            try { peer = UUID.fromString(next.opponentId()); }
            catch (IllegalArgumentException ignored) { /* absent skin: draw a neutral avatar */ }
        }
        for (int i = 0; i < ICON.length; i++) {
            own[i] = text(next.self(), i);
            other[i] = text(next.opponent(), i);
        }
    }

    private int mask() {
        int mask = 0;
        for (int i = 0; i < owner.rows.length; i++) if (owner.rows[i].get()) mask |= 1 << i;
        // A config with no visible rows must still leave a selectable card.
        return mask == 0 ? 1 : mask;
    }

    private String heading() { return owner.time.get() || duel.result() != null ? title : ""; }

    private int color(boolean local, int alpha) {
        return Theme.alpha(local ? owner.selfColor.get() : owner.opponentColor.get(), alpha);
    }

    private int headingColor(int alpha) {
        int rgb = duel.result() == Outcome.WIN ? 0xff71eeb6
                : duel.result() == Outcome.LOSS ? owner.opponentColor.get() : 0xfff9f9ff;
        return Theme.alpha(rgb, alpha);
    }

    private String number(boolean local, int metric) {
        return NUMBER.trim(null, (local ? own : other)[metric], VALUE_MAX);
    }

    private static int digitAdvance(UiFont font) {
        int step=0;
        for (char digit='0';digit<='9';digit++)
            step=Math.max(step,font.width(null,Character.toString(digit)));
        return step;
    }

    private static int tabularWidth(UiFont font,String value) {
        int digits=digitAdvance(font), result=0;
        for (int i=0;i<value.length();) {
            int cp=value.codePointAt(i);
            result+=cp>='0'&&cp<='9'?digits:font.width(null,Character.toString(cp));
            i+=Character.charCount(cp);
        }
        return result;
    }

    private static int tabular(DrawContext c,UiFont font,String value,int x,int baseline,int color) {
        int digits=digitAdvance(font);
        for (int i=0;i<value.length();) {
            int cp=value.codePointAt(i);
            String glyph=Character.toString(cp);
            int measured=font.width(null,glyph);
            int advance=cp>='0'&&cp<='9'?digits:measured;
            font.drawBaseline(c,null,glyph,x+(advance-measured)/2,baseline,color);
            x+=advance;
            i+=Character.charCount(cp);
        }
        return x;
    }

    private boolean header() { return owner.heads.get() || owner.names.get() || !heading().isEmpty(); }

    private int naturalWidth(int style, int mask) {
        if (style != MINIMAL) return WIDTH;
        int w = MINI_PAD * 2 - MINI_GAP;
        if (!heading().isEmpty()) w += MINI_GAP + tabularWidth(NAME,heading());
        for (int i = 0; i < ICON.length; i++) if ((mask & (1 << i)) != 0) {
            w += MINI_GAP + MINI_ICON + 2 * MINI_SPACE
                    + tabularWidth(NUMBER,number(true,i)) + tabularWidth(NUMBER,number(false,i));
        }
        return w;
    }

    private float fitScale(int w, int h) {
        var client = MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) return 1f;
        var window = client.getWindow();
        return fit(w, h, window.getScaledWidth(), window.getScaledHeight(), owner.reserveForFit(), owner.renderScale());
    }

    int width() {
        int mask = mask(), style = owner.layout.index();
        int w = naturalWidth(style, mask), h = FightHudLayout.height(style, Integer.bitCount(mask), header());
        return Math.max(1, Math.round(w * fitScale(w, h)));
    }

    int height() {
        int mask = mask(), style = owner.layout.index();
        int w = naturalWidth(style, mask), h = FightHudLayout.height(style, Integer.bitCount(mask), header());
        return Math.max(1, Math.round(h * fitScale(w, h)));
    }

    void draw(DrawContext c, int alpha, float progress) {
        int mask = mask(), style = owner.layout.index();
        int w = naturalWidth(style, mask), h = FightHudLayout.height(style, Integer.bitCount(mask), header());
        float fit = fitScale(w, h);
        var matrices = c.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(owner.screenX(), owner.screenY());
            matrices.scale(fit, fit);
            owner.appearance.draw(c, 0, 0, w, h, alpha);
            boolean left = !owner.swapped.get();
            if (style == MINIMAL) compact(c, alpha, mask, left);
            else {
                if (header()) header(c, alpha, left);
                int y = (header() ? HEADER : 0) + 5;
                for (int i = 0; i < ICON.length; i++) if ((mask & (1 << i)) != 0) {
                    row(c, y, i, alpha, left, style == DETAILED);
                    y += ROW + (style == DETAILED ? EXTRA : 0);
                }
            }
            int edge = owner.appearance.radius.get().intValue() / 2;
            int end = Math.min(w - edge, Math.round(w * progress));
            if (end > edge) c.fill(edge, h - 2, end, h, Theme.alpha(Theme.ACCENT, alpha));
        } finally {
            matrices.popMatrix();
        }
    }

    private void compact(DrawContext c, int alpha, int mask, boolean left) {
        int x = MINI_PAD;
        int baseline = NUMBER.baselineInBox(0, 36);
        if (!heading().isEmpty()) {
            x=tabular(c,NAME,heading(),x,baseline,headingColor(alpha))+MINI_GAP;
        }
        int gold = Theme.alpha(owner.totemColor.get(), alpha);
        for (int i = 0; i < ICON.length; i++) if ((mask & (1 << i)) != 0) {
            String a = number(left, i), b = number(!left, i);
            x=tabular(c,NUMBER,a,x,baseline,i==TOTEMS?gold:color(left,alpha))+MINI_SPACE;
            ICON[i].draw(c, x, (36 - MINI_ICON) / 2, MINI_ICON, i == TOTEMS ? gold : Theme.alpha(0xffd6d7e4, alpha));
            x += MINI_ICON + MINI_SPACE;
            x=tabular(c,NUMBER,b,x,baseline,i==TOTEMS?gold:color(!left,alpha))+MINI_GAP;
        }
    }

    private void header(DrawContext c, int alpha, boolean left) {
        int radius = owner.appearance.radius.get().intValue();
        int tint = Math.round(alpha * owner.appearance.opacity.get().floatValue() / 100);
        Theme.gradient(c, 0, 0, WIDTH / 2, HEADER, radius, color(left, tint), 36, 0, true);
        Theme.gradient(c, WIDTH / 2, 0, WIDTH / 2, HEADER, radius, color(!left, tint), 0, 36, true);
        UiFont clock = duel.result() == null ? NUMBER : NAME;
        String heading = clock.trim(null, heading(), 94);
        int baseline = clock.baselineInBox(0, HEADER);
        if (!heading.isEmpty()) clock.drawCenteredBaseline(c, null, heading, WIDTH / 2, baseline, headingColor(alpha));
        int available = (WIDTH - clock.width(null, heading)) / 2 - NAME_PAD - 7;
        identity(c, left, true, baseline, available, alpha);
        identity(c, !left, false, baseline, available, alpha);
    }

    private void identity(DrawContext c, boolean local, boolean left, int baseline, int available, int alpha) {
        int x = left ? NAME_PAD : WIDTH - NAME_PAD;
        int color = color(local, alpha);
        if (owner.heads.get()) {
            int faceX = left ? x : x - FACE;
            int y = (HEADER - FACE + 1) / 2;
            SkinTextures skin = skin(local);
            if (skin != null) PlayerSkinDrawer.draw(c, skin, faceX, y, FACE, Theme.alpha(0xffffffff, alpha));
            else {
                Theme.rounded(c, faceX, y, FACE, FACE, 4, Theme.alpha(color, alpha / 5));
                Theme.circle(c, faceX + FACE / 2f, y + 8, 3.5f, color);
                Theme.rounded(c, faceX + 4, y + 13, FACE - 8, 6, 3, color);
            }
            x += (left ? 1 : -1) * (FACE + FACE_GAP);
            available -= FACE + FACE_GAP;
        }
        if (!owner.names.get()) return;
        String name = NAME.trim(null, local ? "Ты" : duel.name(), available);
        if (left) NAME.drawBaseline(c, null, name, x, baseline, color);
        else NAME.drawRightBaseline(c, null, name, x, baseline, color);
    }

    private SkinTextures skin(boolean local) {
        var client = MinecraftClient.getInstance();
        if (local) return client.player == null ? null : client.player.getSkin();
        var network = client.getNetworkHandler();
        if (peer == null || network == null) return null;
        var entry = network.getPlayerListEntry(peer);
        return entry == null ? null : entry.getSkinTextures();
    }

    private void row(DrawContext c, int y, int i, int alpha, boolean left, boolean detailed) {
        int baseline = NUMBER.baselineInBox(y, ROW);
        int gold = Theme.alpha(owner.totemColor.get(), alpha);
        int first = i == TOTEMS ? gold : color(left, alpha), last = i == TOTEMS ? gold : color(!left, alpha);
        NUMBER.drawBaseline(c, null, number(left, i), PADDING, baseline, first);
        NUMBER.drawRightBaseline(c, null, number(!left, i), WIDTH - PADDING, baseline, last);
        int icon = i == TOTEMS ? 17 : 0;
        String label = LABEL.trim(null, label(i), WIDTH - 2 * (PADDING + VALUE_MAX + 3) - icon);
        int x = (WIDTH - LABEL.width(null, label) - icon) / 2;
        if (icon > 0) ICON[i].draw(c, x, y + (ROW - 13) / 2, 13, gold);
        LABEL.drawBaseline(c, null, label, x + icon, baseline, i == TOTEMS ? gold : Theme.alpha(0xffd6d7e4, alpha));
        if (!detailed) return;
        int length = WIDTH - 2 * PADDING - 3;
        int split = split(duel.side(left), duel.side(!left), i, length);
        if (split < 0) return; // unavailable is not a zero-length side
        // Solid spans instead of width-keyed cached masks for continuously changing ratios.
        if (split > 0) bar(c, PADDING, y + ROW, split, first);
        if (split < length) bar(c, PADDING + split + 3, y + ROW, length - split,
                i == TOTEMS ? Theme.alpha(gold, Math.round(.7f * alpha)) : last);
    }

    private static void bar(DrawContext c, int x, int y, int length, int color) {
        c.fill(x, y + 1, x + length, y + 2, color);
        if (length > 2) {
            c.fill(x + 1, y, x + length - 1, y + 1, color);
            c.fill(x + 1, y + 2, x + length - 1, y + 3, color);
        }
    }
}
