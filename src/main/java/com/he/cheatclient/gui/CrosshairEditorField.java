package com.he.cheatclient.gui;

import com.he.cheatclient.gui.CrosshairEditorLayout.Box;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

/** Vanilla navigation and clipboard, with pointer/caret positions measured in the actual Inter font. */
final class CrosshairEditorField extends TextFieldWidget {
    private static final UiFont FONT = UiFont.NAME;
    private final TextRenderer renderer;
    private final String placeholder;
    private final int limit;
    private final Consumer<String> error;
    private int anchor, offset;
    private long blink = System.nanoTime();

    CrosshairEditorField(TextRenderer renderer, String label, int limit,
                         Consumer<String> changed, Consumer<String> error) {
        super(renderer, 0, 0, 324, 38, Text.literal(label));
        this.renderer = renderer;
        this.limit = limit;
        this.error = error;
        this.placeholder = label;
        setDrawsBackground(false);
        setMaxLength(limit);
        setTextPredicate(s -> s.codePoints().noneMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT || Character.getType(c) == Character.SURROGATE));
        setChangedListener(s -> {
            blink = System.nanoTime();
            changed.accept(s);
        });
        setFocused(true);
    }

    @Override public void write(String value) {
        if (value.length() > limit - getText().length() + getSelectedText().length()) {
            error.accept("Максимум " + limit + " символов");
            return;
        }
        super.write(value);
    }

    @Override public void setSelectionEnd(int index) {
        super.setSelectionEnd(index);
        anchor = Math.clamp(index, 0, getText().length());
    }

    private int widthTo(int i) {
        return FONT.width(renderer, getText().substring(0, Math.clamp(i, 0, getText().length())));
    }

    void point(Box b, float scale, Click click, boolean selecting, boolean twice) {
        float old = UiFont.scale();
        UiFont.setScale(scale);
        try {
            String s = getText();
            double at = click.x() - b.x() + offset;
            int i = 0, last = 0;
            while (i < s.length()) {
                int next = s.offsetByCodePoints(i, 1);
                int advance = widthTo(next);
                if (at < (last + advance) / 2.0) break;
                last = advance;
                i = next;
            }
            setCursor(i, selecting || click.hasShift());
            if (twice) {
                int left = getWordSkipPosition(-1), right = getWordSkipPosition(1);
                setCursor(left, false);
                setCursor(right, true);
            }
            blink = System.nanoTime();
        } finally { UiFont.setScale(old); }
    }

    void paint(DrawContext c, Box b) {
        int caret = widthTo(getCursor());
        int max = Math.max(0, Math.max(caret, widthTo(getText().length())) - b.w() + 1);
        offset = Math.clamp(offset, Math.max(0, caret - b.w() + 1), Math.min(max, caret));
        int baseline = FONT.baselineInBox(b.y(), b.h());
        int top = baseline - Math.round(FONT.ascent()), bottom = baseline + Math.round(FONT.descent());
        int left = b.x() - offset;
        c.enableScissor(b.x(), b.y(), b.right(), b.bottom());
        try {
            if (anchor != getCursor()) {
                int other = widthTo(anchor);
                c.fill(left + Math.min(caret, other), top, left + Math.max(caret, other), bottom,
                        Theme.alpha(Theme.ACCENT, 70));
            }
            boolean empty = getText().isEmpty();
            FONT.drawBaseline(c, renderer, empty ? placeholder : getText(), left, baseline,
                    empty ? Theme.TEXT_DIM : Theme.TEXT);
            if (isFocused() && (System.nanoTime() - blink) / 500_000_000L % 2 == 0)
                c.fill(left + caret, top, left + caret + 1, bottom, Theme.ACCENT);
        } finally { c.disableScissor(); }
    }
}
