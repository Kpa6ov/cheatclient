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
    private final java.util.Map<SettingRow, String> rowGroups = new java.util.HashMap<>();

    private int x;
    private int y;
    private int w;
    private int h;
    private int pad;
    private int headH;
    private int panelRowsTop;
    boolean favorite;
    String query = "";
    private int starX, starY;
    boolean starHit(double mx, double my) {
        int r = Math.max(4, m.dp(8));
        return inside(mx, my, starX - r, starY - r, 2 * r, 2 * r);
    }
    private int nameX;
    private int toggleX;
    private int toggleY;
    private int toggleW;
    private int toggleH;
    private int descY;
    private int descTextW;
    private boolean descTruncated;
    private boolean descHovered;
    private String fullDescription = "";
    private int settingsTop;
    private boolean expanded;
    private final Anim hover = new Anim(0f, 160f);
    private final Anim toggle = new Anim(0f, 160f);
    private final Anim expand = new Anim(0f, 160f);
    private boolean laidOut;
    private GuiMetrics m = GuiMetrics.of(1f);

    ModuleCard(Module module) {
        this.module = module;
        for (Setting<?> setting : module.settings.all()) {
            rows.add(new SettingRow(module, setting));
        }
        if (module instanceof com.he.cheatclient.module.render.PlayerESP
                || module instanceof com.he.cheatclient.module.extras.Nametags) {
            rows.add(new SettingRow(module, new OverheadSettingsLink()));
        }
        if (module instanceof com.he.cheatclient.module.render.Crosshair) {
            rows.add(new SettingRow(module, new CrosshairSettingsLink()));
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

    boolean contains(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, x, y, w, h);
    }

    boolean expanded() {
        return expanded;
    }

    /** Closes the card; only one module keeps its settings open at a time. */
    void collapse() {
        expanded = false;
    }

    /** Lays the settings out inside the right-hand panel and returns their height. */
    int layoutRowsAt(GuiMetrics metrics, int x, int y, int w) {
        this.m = metrics;
        int pad = metrics.cardPad;
        int rowX = x + pad + metrics.dp(23);
        int rowW = Math.max(metrics.dp(40), w - (rowX - x) - pad - metrics.dp(3));
        int cursor = y;
        String currentGroup = null;
        rowGroups.clear();
        for (SettingRow row : rows) {
            if (!row.visible()) {
                continue;
            }
            String group = groupOf(row.setting().name);
            if (group != null && !group.equals(currentGroup)) {
                cursor += groupHeaderHeight();
                currentGroup = group;
                rowGroups.put(row, group);
            }
            row.layout(rowX, cursor, rowW, metrics);
            cursor += row.height(metrics) + metrics.rowGap;
        }
        panelRowsTop = y;
        return cursor - y;
    }

    /** Draws the settings rows only, used by the right-hand panel. */
    void renderRows(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer) {
        for (SettingRow row : rows) {
            if (!row.visible()) {
                continue;
            }
            String group = rowGroups.get(row);
            if (group != null) {
                int headerY = row.top() - groupHeaderHeight();
                UiFont.SMALL_BOLD.draw(context, textRenderer, group,
                        x + pad + m.dp(23), headerY + m.dp(2), Theme.TEXT_DIM);
                context.fill(x + pad + m.dp(23)
                                + UiFont.SMALL_BOLD.width(textRenderer, group) + m.dp(6),
                        headerY + m.dp(6), x + w - pad, headerY + m.dp(7),
                        Theme.alpha(Theme.BORDER, 190));
            }
            row.render(context, mouseX, mouseY, textRenderer);
        }
    }

    int settingsTop() {
        return settingsTop;
    }

    /** Routes a click to the rows when they live in the side panel. */
    boolean clickRows(double mouseX, double mouseY, int button) {
        for (SettingRow row : rows) {
            if (row.visible() && row.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        return false;
    }

    boolean dragRows(double mouseX, double mouseY) {
        for (SettingRow row : rows) {
            if (row.visible() && row.mouseDragged(mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    /** First setting hint under the cursor; used by the tooltip layer. */
    SettingHints.Hint hintAt(double mouseX, double mouseY) {
        for (SettingRow row : rows) {
            if (!row.visible()) {
                continue;
            }
            SettingHints.Hint hint = row.hintAt(mouseX, mouseY);
            if (hint != null) {
                return hint;
            }
        }
        return null;
    }

    void releaseRows() {
        for (SettingRow row : rows) {
            row.mouseReleased();
        }
    }

    void keyRows(net.minecraft.client.input.KeyInput input) {
        for (SettingRow row : rows) {
            if (row.visible() && row.keyPressed(input)) {
                return;
            }
        }
    }

    void charRows(net.minecraft.client.input.CharInput input) {
        for (SettingRow row : rows) {
            if (row.visible() && row.charTyped(input)) {
                return;
            }
        }
    }

    private int groupHeaderHeight() {
        return m.dp(15);
    }

    /**
     * A short heading above a run of related settings, so a card with twenty rows
     * reads as blocks instead of a wall of sliders.
     */
    private static String groupOf(String name) {
        return switch (name) {
            case "FOV", "Range", "Sort", "Priority Manual", "Ignore Walls" -> "TARGET";
            case "Players", "Mobs", "Animals", "Villagers", "Hostiles", "Only Angry Hostiles",
                 "Antibot", "Ignore Invisible", "Ignore Named", "Ignore Team",
                 "Ignore Creative", "Ignore Naked", "Ignore Vanished" -> "FILTERS";
            case "Attack Chance", "Min CPS", "Max CPS", "Randomize Delay", "Old Delay" -> "TIMING";
            case "Silent Aim", "Trigger Lock", "Lock Angle" -> "AIM";
            default -> null;
        };
    }

    /** Collapsed layout for the list: the card keeps its closed height even when open. */
    void layoutCollapsed(GuiMetrics metrics, int x, int y, int w) {
        this.m = metrics;
        this.x = x;
        this.y = y;
        this.w = w;
        this.pad = metrics.cardPad;
        int inset = pad + metrics.dp(1);
        int topPad = Math.max(metrics.dp(1), pad - metrics.dp(1));
        this.headH = metrics.headH;
        this.nameX = x + inset + metrics.dp(2) + metrics.dp(8);
        this.toggleW = metrics.dp(32);
        this.toggleH = metrics.dp(17);
        this.toggleX = x + w - inset - toggleW;
        this.toggleY = y + topPad + (headH - toggleH) / 2;
        this.descY = y + topPad + headH + metrics.dp(3);
        this.settingsTop = descY + metrics.dp(10) + Math.max(metrics.dp(4), metrics.rowGap + metrics.dp(3));
        this.h = descY + metrics.dp(11) + pad - y;
        expand.snap(expanded ? 1f : 0f);
        laidOut = true;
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
        String currentGroup = null;
        rowGroups.clear();
        for (SettingRow row : rows) {
            if (!row.visible()) {
                continue;
            }
            String group = groupOf(row.setting().name);
            if (group != null && !group.equals(currentGroup)) {
                cursor += groupHeaderHeight();
                currentGroup = group;
                rowGroups.put(row, group);
            }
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
        render(context, mouseX, mouseY, textRenderer, true);
    }

    /**
     * {@code drawSettings} false keeps the card collapsed in the list while the
     * settings live in the right-hand panel.
     */
    void render(DrawContext context, int mouseX, int mouseY, TextRenderer textRenderer,
                boolean drawSettings) {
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
        int maxName = Math.max(m.dp(18), toggleX - nameX - tagW - gap - m.dp(26));
        String name = UiFont.NAME_BOLD.trim(textRenderer, module.name, maxName);
        starX = toggleX - m.dp(12);
        starY = y + topPad + headH / 2;
        UiFont.ICONS.drawCenteredY(context, textRenderer, favorite ? "\uE838" : "\uE83A", starX, starY,
                favorite || starHit(mouseX, mouseY) ? Theme.ACCENT : Theme.TEXT_DIM);
        int match = name.toLowerCase(Locale.ROOT).indexOf(query);
        if (!query.isEmpty() && match >= 0 && match + query.length() <= name.length()) {
            int left = nameX + UiFont.NAME_BOLD.width(textRenderer, name.substring(0, match));
            int right = nameX + UiFont.NAME_BOLD.width(textRenderer, name.substring(0, match + query.length()));
            context.fill(left, y + topPad, right, y + topPad + headH, Theme.alpha(Theme.ACCENT, 85));
        }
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
        int descMax = Math.max(m.dp(20), w - (nameX - x) - pad - m.dp(2));
        int descLineH = Math.max(m.dp(8), Math.round(UiFont.BODY.lineHeight()));
        int descX = nameX + m.dp(2);
        descTruncated = UiFont.BODY.width(textRenderer, desc) > descMax;
        fullDescription = desc;
        String visibleDesc = descTruncated ? UiFont.BODY.trim(textRenderer, desc, descMax) : desc;
        descTextW = UiFont.BODY.width(textRenderer, visibleDesc);
        descHovered = descTruncated && inside(mouseX, mouseY, descX, descY - m.dp(1),
                Math.max(m.dp(4), descTextW), descLineH + m.dp(2));
        UiFont.BODY.drawBaseline(context, textRenderer, visibleDesc, descX,
                descY + Math.round(UiFont.BODY.capHeight()),
                descHovered ? Theme.TEXT : Theme.TEXT_DIM);
        if (descHovered) {
            context.fill(descX, descY + descLineH - 1, descX + descTextW, descY + descLineH,
                    Theme.alpha(Theme.ACCENT, 140));
        }

        float expandValue = drawSettings ? expand.value() : 0f;
        if (expandValue > 0.001f) {
            int clipTop = Math.max(settingsTop, y + 1);
            int clipBottom = y + h - 1;
            if (clipBottom > clipTop) {
                context.enableScissor(x + 1, clipTop, x + w - 1, clipBottom);
                for (SettingRow row : rows) {
                    if (!row.visible()) {
                        continue;
                    }
                    String group = rowGroups.get(row);
                    if (group != null) {
                        int headerY = row.top() - groupHeaderHeight();
                        UiFont.SMALL_BOLD.draw(context, textRenderer, group,
                                x + pad + m.dp(23), headerY + m.dp(2), Theme.TEXT_DIM);
                        context.fill(x + pad + m.dp(23) + UiFont.SMALL_BOLD.width(textRenderer, group) + m.dp(6),
                                headerY + m.dp(6), x + w - pad, headerY + m.dp(7),
                                Theme.alpha(Theme.BORDER, 190));
                    }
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

    record DescTip(String title, String tag, String text, int x, int y, int cardTop, int lineH) {
    }

    /** Full description for the hover popover, only when the inline line is clipped. */
    DescTip descriptionTip() {
        if (!descHovered || fullDescription.isEmpty()) {
            return null;
        }
        return new DescTip(module.name, module.tag.label.toUpperCase(Locale.ROOT), fullDescription,
                nameX + m.dp(2), descY, y,
                Math.max(m.dp(8), Math.round(UiFont.BODY.lineHeight())));
    }

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!inside(mouseX, mouseY, x, y, w, h)) {
            return false;
        }
        if (mouseY < settingsTop) {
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
                if (row.visible() && row.mouseClicked(mouseX, mouseY, button)) {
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
            if (row.visible() && row.mouseDragged(mouseX, mouseY)) {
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

    boolean keyPressed(KeyInput input) {
        if (!expanded) {
            return false;
        }
        for (SettingRow row : rows) {
            if (row.visible() && row.keyPressed(input)) {
                return true;
            }
        }
        return false;
    }

    /** Routes typed characters into an inline number editor, if one is open. */
    boolean charTyped(net.minecraft.client.input.CharInput input) {
        if (!expanded) {
            return false;
        }
        for (SettingRow row : rows) {
            if (row.visible() && row.charTyped(input)) {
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
