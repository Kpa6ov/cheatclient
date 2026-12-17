package com.he.cheatclient.gui.statistics;

import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

import static com.he.cheatclient.gui.statistics.CenterShellLayout.Rect;

/** Vanilla editing, shortcuts and clipboard, with pointer and selection measured in Inter. */
final class CenterShellField extends TextFieldWidget {
    private static final UiFont FONT = UiFont.NAME;
    private static final int LIMIT = 80;
    private final TextRenderer renderer;
    private Consumer<String> changed;
    private int anchor, offset;
    private long blink;
    private Rect textBox;
    private float scale;

    CenterShellField(TextRenderer renderer, String label) {
        super(renderer, 0, 0, 170, 36, Text.literal(label));
        this.renderer = renderer;
        setDrawsBackground(false);
        setMaxLength(LIMIT);
        setTextPredicate(s -> s.codePoints().noneMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT || Character.getType(c) == Character.SURROGATE));
        setChangedListener(s -> {
            blink = System.nanoTime();
            if (changed != null) changed.accept(s);
        });
    }

    @Override public void write(String value) {
        if (value.length() <= LIMIT - getText().length() + getSelectedText().length()) super.write(value);
    }

    @Override public void setSelectionEnd(int index) {
        super.setSelectionEnd(index);
        anchor = Math.clamp(index, 0, getText().length());
    }

    private int advance(int i) {
        return FONT.width(renderer, getText().substring(0, Math.clamp(i, 0, getText().length())));
    }

    void point(Click click, boolean selecting, boolean twice) {
        if (textBox == null) return;
        float old = UiFont.scale();
        UiFont.setScale(scale);
        try {
            String value = getText();
            double at = click.x() - textBox.x() + offset;
            int i = 0, prev = 0;
            while (i < value.length()) {
                int next = value.offsetByCodePoints(i, 1);
                int advance = advance(next);
                if (at < (prev + advance) / 2.0) break;
                prev = advance;
                i = next;
            }
            setCursor(i, selecting || click.hasShift());
            if (twice) {
                int start = getWordSkipPosition(-1), end = getWordSkipPosition(1);
                setCursor(start, false);
                setCursor(end, true);
            }
            blink = System.nanoTime();
        } finally { UiFont.setScale(old); }
    }

    void paint(CenterUi ui, Rect r, String value, String placeholder, Consumer<String> setter) {
        if (!value.equals(getText())) {
            changed = null;
            setText(value);
        }
        changed = setter;
        scale = ui.scale();
        int bg = isFocused() || ui.hover(r.x(), r.y(), r.w(), r.h()) ? Theme.ACCENT : Theme.SLIDER_BG;
        ui.box(r.x(), r.y(), r.w(), r.h(), 9, bg);
        ui.box(r.x()+1, r.y()+1, r.w()-2, r.h()-2, 8, Theme.alpha(Theme.SURFACE_ALT, 255));
        UiFont.CROSS_ICON.drawCenteredY(ui.context(), renderer, "\ue8b6", ui.x(r.x()+21), ui.y(r.cy()), Theme.TEXT_DIM);
        textBox = new Rect(ui.x(r.x()+38), ui.y(r.y()+1),
                ui.x(r.right()-10) - ui.x(r.x()+38), ui.y(r.bottom()-1) - ui.y(r.y()+1));
        if (textBox.w() <= 0 || textBox.h() <= 0) return;
        int caret = advance(getCursor());
        int max = Math.max(0, Math.max(caret, advance(getText().length())) - textBox.w() + 1);
        offset = Math.clamp(offset, Math.max(0, caret - textBox.w() + 1), Math.min(max, caret));
        int baseline = FONT.baselineInBox(textBox.y(), textBox.h());
        int top = baseline - Math.round(FONT.ascent()), bottom = baseline + Math.round(FONT.descent());
        int left = textBox.x() - offset;
        DrawContext context = ui.context();
        context.enableScissor(textBox.x(), textBox.y(), textBox.right(), textBox.bottom());
        try {
            if (isFocused() && anchor != getCursor()) {
                int other = advance(anchor);
                context.fill(left + Math.min(caret, other), top, left + Math.max(caret, other), bottom,
                        Theme.alpha(Theme.ACCENT, 70));
            }
            boolean empty = getText().isEmpty();
            FONT.drawBaseline(context, renderer, empty ? FONT.trim(renderer, placeholder, textBox.w()) : getText(),
                    left, baseline, empty ? Theme.TEXT_DIM : Theme.TEXT);
            if (isFocused() && (System.nanoTime() - blink) / 500_000_000L % 2 == 0)
                context.fill(left + caret, top, left + caret + 1, bottom, Theme.ACCENT);
        } finally { context.disableScissor(); }
    }
}
