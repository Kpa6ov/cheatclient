package com.he.cheatclient.gui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import static com.he.cheatclient.gui.ClientChatFormatting.*;

/** Draw data-only runs, never interactive game Text. Caller owns the scissor. */
final class ClientChatBody {
    // Protocol colors, not theme colors: &0 ... &f have standard Minecraft values.
    static final int[] PALETTE = {
        0xff000000, 0xff0000aa, 0xff00aa00, 0xff00aaaa,
        0xffaa0000, 0xffaa00aa, 0xffffaa00, 0xffaaaaaa,
        0xff555555, 0xff5555ff, 0xff55ff55, 0xff55ffff,
        0xffff5555, 0xffff55ff, 0xffffff55, 0xffffffff
    };
    private static final String MAGIC = "0123456789ABCDEF";
    private final TextRenderer renderer;

    ClientChatBody(TextRenderer renderer) {
        this.renderer = renderer;
    }

    private static UiFont font(Style style) {
        return style.has('l') ? UiFont.NAME_BOLD : UiFont.NAME;
    }

    int width(String text, Style style) {
        UiFont font = font(style);
        int advance = style.has('k')
                ? Math.max(1, font.width(renderer, "A")) * text.codePointCount(0, text.length())
                : font.width(renderer, text);
        return advance + (style.has('o') ? Math.round(font.capHeight() * .23f) : 0);
    }

    void draw(DrawContext ctx, Row row, int x, int baseline) {
        for (Run run : row.runs()) {
            Style style = run.style();
            int color = style.color() < 0 ? Theme.TEXT : PALETTE[style.color()];
            UiFont font = font(style);
            int w = width(run.text(), style);
            float cap = font.capHeight();
            int top = baseline - Math.round(cap);
            // Maintain legibility for black / navy / dark red on dark themes.
            if (style.color() == 0 || style.color() == 1 || style.color() == 4 || style.color() == 5 || style.color() == 8) {
                ctx.fill(x, baseline - Math.round(font.ascent()), x + w,
                        baseline + Math.round(font.descent()), Theme.TEXT);
            }
            if (style.has('o')) {
                var m = ctx.getMatrices();
                m.pushMatrix();
                m.translate(0f, baseline);
                m.shearX(-.21f);
                m.translate(0f, -baseline);
            }
            try {
                if (style.has('k')) {
                    // A fixed alphabet and cell width keep both geometry and glyph cache bounded.
                    int advance = Math.max(1, font.width(renderer, "A"));
                    int phase = (int) (System.nanoTime() / 120_000_000L);
                    int column = 0;
                    for (int i = 0; i < run.text().length(); column++) {
                        int cp = run.text().codePointAt(i);
                        if (!Character.isWhitespace(cp)) {
                            int glyph = (phase + cp + column * 7) & 15;
                            font.drawBaseline(ctx, renderer, MAGIC.substring(glyph, glyph + 1),
                                    x + column * advance, baseline, color);
                        }
                        i += Character.charCount(cp);
                    }
                } else {
                    font.drawBaseline(ctx, renderer, run.text(), x, baseline, color);
                }
            } finally {
                if (style.has('o')) ctx.getMatrices().popMatrix();
            }
            if (style.has('m')) {
                int y = top + Math.round(cap / 2);
                ctx.fill(x, y, x + w, y + 1, color);
            }
            if (style.has('n')) {
                int y = baseline + Math.max(1, Math.round(font.descent() / 2));
                ctx.fill(x, y, x + w, y + 1, color);
            }
            x += w;
        }
    }
}
