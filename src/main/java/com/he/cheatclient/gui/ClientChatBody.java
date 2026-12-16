package com.he.cheatclient.gui;

import net.minecraft.client.MinecraftClient;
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
    private static final int[][] OUTLINE = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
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

    private static boolean needsOutline(Style style) {
        return switch (style.color()) {
            case 0, 1, 4, 5, 8 -> true;
            default -> false;
        };
    }

    void draw(DrawContext ctx, Row row, int x, int baseline) {
        // Draw all contours first so a later run cannot paint over a neighbor's ink.
        // Freeze the obfuscation phase for both passes.
        int phase = (int) (System.nanoTime() / 120_000_000L);
        for (Run run : row.runs()) {
            if (needsOutline(run.style())) {
                float pixel = 1f / MinecraftClient.getInstance().getWindow().getScaleFactor();
                drawPass(ctx, row, x, baseline, phase, pixel);
                break;
            }
        }
        drawPass(ctx, row, x, baseline, phase, 0f);
    }

    private void drawPass(DrawContext ctx, Row row, int x, int baseline, int phase, float edge) {
        for (Run run : row.runs()) {
            Style style = run.style();
            int w = width(run.text(), style);
            if (edge > 0f && !needsOutline(style)) {
                x += w;
                continue;
            }
            int color = style.color() < 0 ? Theme.TEXT : PALETTE[style.color()];
            UiFont font = font(style);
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
                    int column = 0;
                    for (int i = 0; i < run.text().length(); column++) {
                        int cp = run.text().codePointAt(i);
                        if (!Character.isWhitespace(cp)) {
                            int glyph = (phase + cp + column * 7) & 15;
                            drawGlyphs(ctx, font, MAGIC.substring(glyph, glyph + 1),
                                    x + column * advance, baseline, color, edge);
                        }
                        i += Character.charCount(cp);
                    }
                } else {
                    drawGlyphs(ctx, font, run.text(), x, baseline, color, edge);
                }
            } finally {
                if (style.has('o')) ctx.getMatrices().popMatrix();
            }
            if (edge == 0f && style.has('m')) {
                float cap = font.capHeight();
                int top = baseline - Math.round(cap);
                int y = top + Math.round(cap / 2);
                ctx.fill(x, y, x + w, y + 1, color);
            }
            if (edge == 0f && style.has('n')) {
                int y = baseline + Math.max(1, Math.round(font.descent() / 2));
                ctx.fill(x, y, x + w, y + 1, color);
            }
            x += w;
        }
    }

    // Reuse the glyph mask for a one-physical-pixel contour. Spaces stay transparent,
    // and neither the glyph advance nor the wrapping budget includes the outline.
    private void drawGlyphs(DrawContext ctx, UiFont font, String text, int x, int baseline, int color, float edge) {
        if (edge == 0f) {
            font.drawBaseline(ctx, renderer, text, x, baseline, color);
        } else {
            var matrices = ctx.getMatrices();
            for (int[] offset : OUTLINE) {
                matrices.pushMatrix();
                try {
                    matrices.translate(offset[0] * edge, offset[1] * edge);
                    font.drawBaseline(ctx, renderer, text, x, baseline, Theme.TEXT);
                } finally {
                    matrices.popMatrix();
                }
            }
        }
    }
}
