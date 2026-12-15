package com.he.cheatclient.gui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.cursor.StandardCursors;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

/** Vanilla editing, shortcuts and selection with the same metrics for painting and hit testing. */
final class ClientChatField extends TextFieldWidget {
    private static final UiFont FONT = UiFont.NAME;
    private final TextRenderer renderer;
    private final Consumer<String> error;
    private final float scale;
    private int anchor;
    private int offset;
    private long blink = System.nanoTime();

    ClientChatField(TextRenderer renderer, int x, int y, int width, int height, float scale,
                    Consumer<String> error, Runnable onEdit) {
        super(renderer, x, y, width, height, Text.literal("Сообщение"));
        this.renderer = renderer;
        this.error = error;
        this.scale = scale;
        setDrawsBackground(false);
        setMaxLength(ClientChatFormatting.LIMIT);
        setChangedListener(ignored -> {
            blink = System.nanoTime();
            onEdit.run();
        });
    }

    @Override public void write(String value) {
        int available = ClientChatFormatting.LIMIT - getText().length() + getSelectedText().length();
        if (value.length() > available) {
            error.accept("Текст не вставлен: максимум 256 символов вместе с кодами");
            return;
        }
        if (!ClientChatFormatting.allowed(value)) {
            error.accept("Текст не вставлен: уберите переносы и скрытые символы");
            return;
        }
        super.write(value);
    }

    @Override public void setSelectionEnd(int index) {
        super.setSelectionEnd(index);
        anchor = Math.clamp(index, 0, getText().length());
    }

    private int widthTo(int index) {
        return FONT.width(renderer, getText().substring(0, index));
    }

    private int hit(Click click) {
        float old = UiFont.scale();
        UiFont.setScale(scale);
        try {
            double at = click.x() - getX() + offset;
            String s = getText();
            int i = 0, prev = 0;
            while (i < s.length()) {
                int next = s.offsetByCodePoints(i, 1);
                int advance = widthTo(next);
                if (at < (prev + advance) / 2.0) break;
                i = next;
                prev = advance;
            }
            return i;
        } finally {
            UiFont.setScale(old);
        }
    }

    @Override public void onClick(Click click, boolean doubled) {
        int position = hit(click);
        if (doubled) {
            setCursor(position, false);
            int left = getWordSkipPosition(-1), right = getWordSkipPosition(1);
            setCursor(left, false);
            setCursor(right, true);
        } else setCursor(position, click.hasShift());
    }

    @Override protected void onDrag(Click click, double dx, double dy) {
        setCursor(hit(click), true);
    }

    @Override public void renderWidget(DrawContext ctx, int mx, int my, float delta) {
        int x = getX(), y = getY(), h = getHeight(), w = getWidth();
        int caret = widthTo(getCursor());
        int maxOffset = Math.max(0, Math.max(caret, widthTo(getText().length())) - w + 1);
        offset = Math.clamp(offset, Math.max(0, caret - w + 1), Math.min(maxOffset, caret));
        int baseline = FONT.baselineInBox(y, h);
        int top = baseline - Math.round(FONT.ascent());
        int bottom = baseline + Math.round(FONT.descent());
        ctx.enableScissor(x, y, x + w, y + h);
        try {
            if (anchor != getCursor()) {
                int other = widthTo(anchor);
                ctx.fill(x - offset + Math.min(caret, other), top,
                         x - offset + Math.max(caret, other), bottom, Theme.alpha(Theme.ACCENT, 75));
            }
            if (getText().isEmpty()) {
                FONT.drawBaseline(ctx, renderer, FONT.trim(renderer, "Напишите сообщение…", w),
                        x, baseline, Theme.TEXT_DIM);
            } else {
                FONT.drawBaseline(ctx, renderer, getText(), x - offset, baseline, Theme.TEXT);
            }
            if (isFocused() && (System.nanoTime() - blink) / 500_000_000L % 2 == 0) {
                ctx.fill(x - offset + caret, top, x - offset + caret + 1, bottom, Theme.ACCENT);
            }
        } finally {
            ctx.disableScissor();
        }
        if (isHovered()) ctx.setCursor(StandardCursors.IBEAM);
    }
}
