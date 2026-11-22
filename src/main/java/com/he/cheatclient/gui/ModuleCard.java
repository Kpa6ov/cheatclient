package com.he.cheatclient.gui;

import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.Setting;
import com.he.cheatclient.util.Lang;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Mockup module card: bar, name, tag, toggle, description and expandable settings. */
final class ModuleCard {
    private final Module module;
    private final List<SettingRow> rows = new ArrayList<>();

    private int x;
    private int y;
    private int w;
    private int h;
    private int pad;
    private int headH;
    private int nameX;
    private int toggleX;
    private int toggleY;
    private int toggleW;
    private int toggleH;
    private int descY;
    private int settingsTop;
    private boolean expanded;
    private final Anim hover = new Anim(0f, 120f);
    private final Anim toggle = new Anim(0f, 160f);
    private final Anim expand = new Anim(0f, 180f);
    private boolean laidOut;
    private GuiMetrics m = GuiMetrics.of(1f);

    ModuleCard(Module module) {
        this.module = module;
        for (Setting<?> setting : module.settings.all()) {
            rows.add(new SettingRow(setting));
        }
    }

    Module module() {
        return module;
    }

    boolean isExpanded() {
        return expanded;
    }

    void setExpanded(boolean value) {
        expanded = value;
    }

    int height() {
        return h;
    }

    void layout(GuiMetrics m, int x, int y, int w) {
        this.m = m;
        this.x = x;
        this.y = y;
        this.w = w;
        this.pad = m.cardPad;
        int inset = pad + m.dp(1);
        int topPad = Math.max(m.dp(1), pad - m.dp(1));
        this.headH = m.headH;
        this.nameX = x + inset + m.dp(2) + m.dp(8);
        this.toggleW = m.dp(32);
        this.toggleH = m.dp(17);
        this.toggleX = x + w - inset - toggleW;
        this.toggleY = y + topPad + (headH - toggleH) / 2;
        this.descY = y + topPad + headH + m.dp(3);

        int baseBottom = descY + m.dp(11) + pad;
        settingsTop = descY + m.dp(10) + Math.max(m.dp(4), m.rowGap + m.dp(3));
        int rowX = x + pad + m.dp(23);
        int rowW = Math.max(m.dp(40), w - (rowX - x) - pad - m.dp(3));
        int cursor = settingsTop;
        for (SettingRow row : rows) {
            row.layout(rowX, cursor, rowW, m);
            cursor += row.height(m) + m.rowGap;
        }
        int closedH = baseBottom - y;
        int fullH = cursor + pad - y;

        if (!laidOut) {
            expand.snap(expanded ? 1f : 0f);
            laidOut = true;
        }
        expand.target(expanded ? 1f : 0f);
        h = Math.round(closedH + (fullH - closedH) * expand.value());
    }

    void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        boolean on = module.isEnabled();
        int chromeH = Math.max(2, Math.round(h / 2f) * 2);
        boolean headerHover = inside(mouseX, mouseY, x, y, w, pad + headH);
        boolean cardHover = inside(mouseX, mouseY, x, y, w, chromeH);
        hover.target(headerHover || cardHover ? 1f : 0f);
        float hoverValue = hover.value();
        toggle.target(on ? 1f : 0f);
        float toggleValue = toggle.value();
        int radius = m.radius(Theme.RADIUS - 3);

        if (on) {
            Theme.gradient(context, x + 1, y + 1, Math.max(4, Math.round((w - 2) * 0.72f)), chromeH - 2,
                    Math.max(0, radius - 1), Theme.ACCENT, 36, 0, true);
            Theme.border(context, x, y, w, chromeH, radius, Theme.alpha(Theme.ACCENT, 46));
        } else if (hoverValue > 0.01f) {
            Theme.border(context, x, y, w, chromeH, radius,
                    Theme.alpha(Theme.BORDER, Math.round(255f * hoverValue)));
        }

        int barH = m.dp(18);
        if (on) {
            Theme.rounded(context, x + pad + m.dp(1), y + pad + (headH - barH) / 2,
                    m.dp(2), barH, m.radius(1), Theme.ACCENT);
        }

        String tag = module.tag.label.toUpperCase(Locale.ROOT);
        int tagCap = Math.round(UiFont.SMALL.capHeight());
        int tagW = UiFont.SMALL.width(textRenderer, tag) + m.dp(8);
        int gap = m.dp(8);
        int topPad = Math.max(m.dp(1), pad - m.dp(1));
        int headBaseline = UiFont.NAME_BOLD.baselineInBox(y + topPad, headH);
        int maxName = Math.max(m.dp(18), toggleX - nameX - tagW - gap - m.dp(6));
        String name = UiFont.NAME_BOLD.trim(textRenderer, module.name, maxName);
        UiFont.NAME_BOLD.drawBaseline(context, textRenderer, name, nameX, headBaseline, Theme.TEXT);

        int actualName = UiFont.NAME_BOLD.width(textRenderer, name);
        int tagX = nameX + actualName + m.dp(12);
        int tagH = tagCap + m.dp(4);
        int tagY = headBaseline - tagCap - m.dp(2);
        if (tagX + tagW < toggleX - m.dp(3)) {
            Theme.border(context, tagX, tagY, tagW, tagH, m.radius(3), Theme.BORDER);
            UiFont.SMALL.drawBaseline(context, textRenderer, tag, tagX + m.dp(4),
                    headBaseline, Theme.TEXT_DIM);
        }

        drawToggle(context, toggleValue);

        String desc = description();
        desc = UiFont.BODY.trim(textRenderer, desc, Math.max(m.dp(20), w - (nameX - x) - pad - m.dp(2)));
        UiFont.BODY.drawBaseline(context, textRenderer, desc, nameX + m.dp(2),
                descY + Math.round(UiFont.BODY.capHeight()), Theme.TEXT_DIM);

        float expandValue = expand.value();
        if (expandValue > 0.001f) {
            int clipTop = Math.max(settingsTop, y + 1);
            int clipBottom = y + h - 1;
            if (clipBottom > clipTop) {
                context.enableScissor(x + 1, clipTop, x + w - 1, clipBottom);
                for (SettingRow row : rows) {
                    row.render(context, mouseX, mouseY, textRenderer);
                }
                context.disableScissor();
            }
            int lineBottom = y + h - pad;
            if (lineBottom > settingsTop) {
                context.fill(x + pad + m.dp(12), settingsTop,
                        x + pad + m.dp(13), lineBottom, Theme.BORDER);
            }
        }
    }

    private void drawToggle(DrawContext context, float value) {
        boolean square = Theme.RADIUS <= 2;
        int track = Theme.mix(Theme.SLIDER_BG, Theme.ACCENT, value);
        if (square) {
            Theme.rounded(context, toggleX, toggleY, toggleW, toggleH, m.radius(2), track);
            if (value < 0.99f) {
                Theme.border(context, toggleX, toggleY, toggleW, toggleH, m.radius(2),
                        Theme.alpha(Theme.BORDER, Math.round(255f * (1f - value))));
            }
        } else {
            Theme.pill(context, toggleX, toggleY, toggleW, toggleH, track);
            if (value < 0.99f) {
                Theme.border(context, toggleX, toggleY, toggleW, toggleH,
                        Math.min(toggleW, toggleH) / 2,
                        Theme.alpha(Theme.BORDER, Math.round(255f * (1f - value))));
            }
        }
        int knob = Math.max(2, toggleH - m.dp(6));
        int left = toggleX + m.dp(2);
        int right = toggleX + toggleW - knob - m.dp(2);
        int knobX = Math.round(left + (right - left) * value);
        int knobY = toggleY + (toggleH - knob) / 2;
        int knobColor = Theme.mix(Theme.TEXT_DIM, 0xFF0B0C0F, value);
        if (square) {
            Theme.rounded(context, knobX, knobY, knob, knob, m.radius(1), knobColor);
        } else {
            Theme.circle(context, knobX + knob / 2f, knobY + knob / 2f, knob / 2f, knobColor);
        }
    }

    private String description() {
        String hint = Lang.hint(module.name);
        if (hint == null || hint.isBlank()) {
            return module.description;
        }
        int cut = hint.length();
        int semicolon = hint.indexOf(';');
        if (semicolon > 0) {
            cut = Math.min(cut, semicolon);
        }
        int sentence = hint.indexOf(". ");
        if (sentence > 0) {
            cut = Math.min(cut, sentence);
        }
        return hint.substring(0, cut).trim();
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!inside(mouseX, mouseY, x, y, w, h)) {
            return false;
        }
        if (mouseY < y + pad + headH) {
            if (button == 0) {
                module.toggle();
                Theme.uiSound();
            } else if (button == 1) {
                expanded = !expanded;
                Theme.uiSound();
            }
            return true;
        }
        if (expanded && expand.value() > 0.9f) {
            for (SettingRow row : rows) {
                if (row.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
        }
        return true;
    }

    boolean mouseDragged(double mouseX, double mouseY) {
        if (!expanded) {
            return false;
        }
        for (SettingRow row : rows) {
            if (row.mouseDragged(mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    void mouseReleased() {
        for (SettingRow row : rows) {
            row.mouseReleased();
        }
    }

    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!expanded) {
            return false;
        }
        for (SettingRow row : rows) {
            if (row.mouseScrolled(mouseX, mouseY, amount)) {
                return true;
            }
        }
        return false;
    }

    boolean keyPressed(KeyInput input) {
        if (!expanded) {
            return false;
        }
        for (SettingRow row : rows) {
            if (row.keyPressed(input)) {
                return true;
            }
        }
        return false;
    }

    void cancelInteractions() {
        for (SettingRow row : rows) {
            row.cancelInteractions();
        }
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
