package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.module.render.HUD;
import com.he.cheatclient.util.Lang;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Single-window ClickGUI modelled on design/mockup.html: titlebar, sidebar,
 * tabs, module cards, account/HUD tabs and a status bar. Chrome is laid out in
 * real GUI pixels so text stays native-size at every GUI scale.
 */
public class ClickGuiScreen extends Screen {
    private static final int BASE_W = 980;
    private static final int BASE_H = 600;

    private final Screen parent;
    private final long openedAt = System.currentTimeMillis();
    private final Map<Module, ModuleCard> cards = new HashMap<>();
    private final List<Hit> hits = new ArrayList<>();
    private final List<Module> shown = new ArrayList<>();
    private final Anim[] navHover = new Anim[Category.values().length];
    private final Anim[] navActive = new Anim[Category.values().length];
    private final Anim[] tabHover = new Anim[Tab.values().length];
    private final Anim[] tabActive = new Anim[Tab.values().length];

    private Tab tab = Tab.MODULES;
    private Category category = Category.COMBAT;
    private String searchText = "";
    private boolean searchFocused;
    private int scroll;
    private int maxScroll;
    private float scrollSmooth;
    private int scrollPx;
    private long scrollNanos = System.nanoTime();
    private float openEase;
    private Rect searchRect = new Rect(0, 0, 0, 0);
    private String toast = "";
    private long toastAt;
    private ModuleCard hudCard;
    private boolean hudInitialized;

    private int wx;
    private int wy;
    private int ww;
    private int wh;
    private int titleH;
    private int tabsH;
    private int statusH;
    private int statusY;
    private int sideW;
    private int contentX;
    private int contentY;
    private int contentW;
    private int contentH;
    private int contentPad;
    private int listTop;
    private int listBottom;
    private int actionBottom;
    private GuiMetrics m = GuiMetrics.of(1f);

    public ClickGuiScreen() {
        this(null);
    }

    public ClickGuiScreen(Screen parent) {
        super(Text.literal("cheatclient"));
        this.parent = parent;
        for (int i = 0; i < navHover.length; i++) {
            navHover[i] = new Anim(0f, 120f);
            navActive[i] = new Anim(0f, 150f);
        }
        for (int i = 0; i < tabHover.length; i++) {
            tabHover[i] = new Anim(0f, 120f);
            tabActive[i] = new Anim(0f, 150f);
        }
    }

    @Override
    protected void init() {
        searchFocused = false;
    }

    private void layout() {
        // shortcut: no "enlarge window" fallback below s*guiScale 0.8; all accepted windows stay above it.
        float scale = Math.min(1f, Math.min((width - 8) / (float) BASE_W,
                (height - 8) / (float) BASE_H));
        ww = Math.max(2, Math.round(BASE_W * scale));
        wh = Math.max(2, Math.round(BASE_H * scale));
        wx = (width - ww) / 2;
        wy = (height - wh) / 2;

        m = GuiMetrics.of(scale);
        UiFont.setScale(m.u);
        float openT = Math.min(1f, (System.currentTimeMillis() - openedAt) / 150f);
        openEase = 1f - (1f - openT) * (1f - openT) * (1f - openT);
        wy += Math.round((1f - openEase) * m.dp(10));
        titleH = m.titleH;
        tabsH = m.tabsH;
        statusH = m.statusH;
        sideW = m.sideW;
        statusY = wy + wh - statusH;
        contentX = wx + sideW;
        contentY = wy + titleH + tabsH;
        contentW = ww - sideW;
        contentH = statusY - contentY;
        contentPad = m.pad + m.dp(2);
        listTop = contentY + m.pad + m.sectionH;
        listBottom = statusY;
        actionBottom = listBottom;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        hits.clear();
        layout();

        context.fill(0, 0, width, height,
                Theme.alpha(0x000000, Math.round(0xB4 * openEase)));
        Theme.panel(context, wx, wy, ww, wh, m.radius(Theme.RADIUS + 4), Theme.BACKGROUND);

        drawTitlebar(context, mouseX, mouseY);
        drawSidebar(context, mouseX, mouseY);
        drawTabs(context, mouseX, mouseY);
        switch (tab) {
            case MODULES -> drawModules(context, mouseX, mouseY);
            case ACCOUNTS -> drawAccounts(context, mouseX, mouseY);
            case HUD -> drawHudTab(context, mouseX, mouseY);
        }
        drawStatusbar(context);
        drawToast(context);
        UiFont.setScale(1f);
    }

    private void drawTitlebar(DrawContext context, int mouseX, int mouseY) {
        context.fill(wx + 1, wy + titleH, wx + ww - 1, wy + titleH + 1, Theme.BORDER);
        int titleBaseline = UiFont.BODY.baselineInBox(wy, titleH);

        int logo = m.dp(24);
        int logoX = wx + m.pad;
        int logoY = wy + (titleH - logo) / 2;
        Theme.rounded(context, logoX, logoY, logo, logo, m.radius(Theme.RADIUS - 2), Theme.ACCENT);
        UiFont.TAB_BOLD.drawCenteredY(context, textRenderer, "cc",
                logoX + logo / 2, logoY + logo / 2, 0xFF0B0C0F);

        int brandCap = Math.round(UiFont.TITLE_BOLD.capHeight());
        int subtitleCap = Math.round(UiFont.BODY.capHeight());
        int brandGap = m.dp(2);
        int brandTop = wy + (titleH - (brandCap + brandGap + subtitleCap)) / 2;
        int brandBaseline = brandTop + brandCap;
        int subtitleBaseline = brandBaseline + brandGap + subtitleCap;
        int brandX = logoX + logo + m.dp(10);
        String subtitleText = m.u >= 0.9f
                ? "v1.0 · Fabric 1.21.11 · " + Theme.preset.label
                : "v1.0 · " + Theme.preset.label;
        int brandW = Math.max(UiFont.TITLE_BOLD.width(textRenderer, "cheatclient"),
                UiFont.BODY.width(textRenderer, subtitleText));
        brandW = GuiMetrics.clamp(brandW, m.dp(58), m.dp(230));

        int closeW = m.dp(12);
        int closeX = wx + ww - m.pad - closeW;
        int closeY = wy + (titleH - closeW) / 2;
        boolean closeHover = inside(mouseX, mouseY, closeX, closeY, closeW, closeW);
        UiFont.CLOSE.drawCenteredY(context, textRenderer, "×", closeX + closeW / 2,
                closeY + closeW / 2, closeHover ? Theme.TEXT : Theme.TEXT_DIM);
        hits.add(new Hit(new Rect(closeX, closeY, closeW, closeW), this::close));

        int rightCursor = closeX - m.dp(10);
        if (ww >= m.dp(520)) {
            String closeHint = "закрыть";
            int closeHintW = UiFont.BODY.width(textRenderer, closeHint);
            UiFont.BODY.drawRightBaseline(context, textRenderer, closeHint, rightCursor,
                    titleBaseline, Theme.TEXT_DIM);
            rightCursor -= closeHintW + m.dp(10);
        }

        String key = "RShift";
        int keyW = UiFont.BODY.width(textRenderer, key) + m.dp(8);
        int keyH = m.dp(16);
        int keyX = rightCursor - keyW;
        int keyY = wy + (titleH - keyH) / 2;
        Theme.rounded(context, keyX, keyY, keyW, keyH, m.radius(2), Theme.SURFACE);
        Theme.border(context, keyX, keyY, keyW, keyH, m.radius(2), Theme.BORDER);
        context.fill(keyX + 1, keyY + keyH - 2, keyX + keyW - 1, keyY + keyH - 1, Theme.BORDER);
        UiFont.BODY.drawBaseline(context, textRenderer, key, keyX + m.dp(4),
                titleBaseline, Theme.TEXT_DIM);
        rightCursor = keyX - m.dp(10);

        int searchX = brandX + brandW + m.dp(28);
        int searchY = wy + (titleH - m.searchH) / 2;
        int searchW = Math.min(m.dp(300), rightCursor - searchX);
        if (searchW < m.dp(64)) {
            searchW = Math.max(m.dp(44), rightCursor - searchX);
            searchX = Math.max(brandX + Math.min(m.dp(48), brandW), rightCursor - searchW);
        }
        searchW = Math.max(m.dp(40), Math.min(searchW, wx + ww - m.pad - searchX));
        searchRect = new Rect(searchX, searchY, searchW, m.searchH);

        int brandMax = Math.max(m.dp(40), searchX - brandX - m.dp(6));
        String brand = UiFont.TITLE_BOLD.trim(textRenderer, "cheatclient", brandMax);
        UiFont.TITLE_BOLD.drawBaseline(context, textRenderer, brand, brandX, brandBaseline, Theme.TEXT);
        String subtitle = UiFont.BODY.trim(textRenderer, subtitleText, brandMax);
        int subtitleW = UiFont.BODY.width(textRenderer, subtitle);
        int subtitleTop = subtitleBaseline - subtitleCap;
        int subtitleH = Math.round(UiFont.BODY.lineHeight());
        boolean subtitleHover = inside(mouseX, mouseY, brandX, subtitleTop, subtitleW, subtitleH);
        UiFont.BODY.drawBaseline(context, textRenderer, subtitle, brandX, subtitleBaseline,
                subtitleHover ? Theme.TEXT : Theme.TEXT_DIM);
        hits.add(new Hit(new Rect(brandX, subtitleTop, subtitleW, subtitleH), this::openTheme));

        int searchBorder = searchFocused ? Theme.ACCENT : Theme.BORDER;
        Theme.rounded(context, searchX, searchY, searchW, m.searchH,
                m.radius(Theme.RADIUS - 2), searchBorder);
        Theme.rounded(context, searchX + 1, searchY + 1, searchW - 2, m.searchH - 2,
                m.radius(Theme.RADIUS - 3), Theme.SURFACE);

        int iconX = searchX + m.dp(10);
        int iconY = searchY + m.searchH / 2 - m.dp(3);
        Theme.circle(context, iconX + 3 * m.u, iconY + 3 * m.u, 3.4f * m.u, Theme.TEXT_DIM);
        Theme.circle(context, iconX + 3 * m.u, iconY + 3 * m.u, 2.2f * m.u, Theme.SURFACE);
        context.fill(iconX + m.dp(5), iconY + m.dp(6), iconX + m.dp(8), iconY + m.dp(7), Theme.TEXT_DIM);
        context.fill(iconX + m.dp(6), iconY + m.dp(5), iconX + m.dp(7), iconY + m.dp(6), Theme.TEXT_DIM);

        int textX = searchX + m.dp(30);
        int textMax = Math.max(m.dp(10), searchW - (textX - searchX) - m.dp(8));
        int searchBaseline = UiFont.TAB.baselineInBox(searchY, m.searchH);
        String visible = searchText.isEmpty() ? "Поиск модулей..." : UiFont.TAB.tail(textRenderer, searchText, textMax);
        int textColor = searchText.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT;
        UiFont.TAB.drawBaseline(context, textRenderer, visible, textX, searchBaseline, textColor);
        if (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) {
            int caretX = textX + UiFont.TAB.width(textRenderer, visible) + 1;
            caretX = Math.min(caretX, searchX + searchW - m.dp(4));
            int caretTop = Math.round(searchBaseline - UiFont.TAB.ascent());
            int caretBottom = Math.round(searchBaseline + UiFont.TAB.descent());
            context.fill(caretX, caretTop, caretX + 1, caretBottom, Theme.ACCENT);
        }
        hits.add(new Hit(searchRect, () -> searchFocused = true));

    }

    private void drawSidebar(DrawContext context, int mouseX, int mouseY) {
        context.fill(wx + sideW - 1, wy + titleH, wx + sideW, wy + wh, Theme.BORDER);

        int sidePad = m.dp(10);
        int inset = m.dp(8);
        int labelY = wy + titleH + sidePad + m.dp(2);
        int navTop = labelY + m.dp(18);
        int labelBaseline = labelY + Math.round(UiFont.SMALL_BOLD.capHeight());
        UiFont.SMALL_BOLD.drawBaselineTracked(context, textRenderer, "КАТЕГОРИИ",
                wx + sidePad + inset - 1, labelBaseline, Theme.TEXT_DIM, 1);

        int rowX = wx + sidePad;
        int rowW = sideW - 2 * sidePad;
        int dot = m.dp(6);
        int gap = m.dp(2);
        int textX = rowX + inset + dot + m.dp(9);
        int rowY = navTop;
        for (Category value : Category.values()) {
            boolean active = tab == Tab.MODULES && value == category && searchText.isEmpty();
            boolean hovered = inside(mouseX, mouseY, rowX, rowY, rowW, m.navH);
            int index = value.ordinal();
            navHover[index].target(hovered ? 1f : 0f);
            navActive[index].target(active ? 1f : 0f);
            float hv = navHover[index].value();
            float av = navActive[index].value();
            int navRadius = m.radius(Theme.RADIUS - 3);
            if (av > 0.001f) {
                Theme.rounded(context, rowX, rowY, rowW, m.navH,
                        navRadius, Theme.alpha(Theme.ACCENT, Math.round(36f * av)));
                Theme.rounded(context, rowX, rowY, m.dp(2), m.navH, m.radius(1),
                        Theme.alpha(Theme.ACCENT, Math.round(255f * av)));
            }
            if (hv > 0.001f && av < 0.999f) {
                int baseAlpha = (Theme.MODULE_HOVER >>> 24) & 0xFF;
                Theme.rounded(context, rowX, rowY, rowW, m.navH, navRadius,
                        Theme.alpha(Theme.MODULE_HOVER,
                                Math.round(baseAlpha * hv * (1f - av))));
            }
            int navBaseline = UiFont.NAV.baselineInBox(rowY, m.navH);
            Theme.circle(context, rowX + inset + dot / 2f, rowY + m.navH / 2f, dot / 2f,
                    Theme.categoryColor(value.color));
            UiFont.NAV.drawBaseline(context, textRenderer, value.label, textX, navBaseline,
                    Theme.mix(Theme.TEXT_DIM, Theme.TEXT, Math.max(av, hv * 0.25f)));
            String count = String.valueOf(CheatClient.MODULES.byCategory(value).size());
            UiFont.BODY.drawRightBaseline(context, textRenderer, count,
                    rowX + rowW - inset, navBaseline, Theme.mix(Theme.TEXT_DIM, Theme.ACCENT, av));
            Category picked = value;
            hits.add(new Hit(new Rect(rowX, rowY, rowW, m.navH), () -> {
                category = picked;
                tab = Tab.MODULES;
                searchText = "";
                searchFocused = false;
                resetScroll();
                Theme.uiSound();
            }));
            rowY += m.navH + gap;
        }

        int lineY = wy + wh - sidePad - m.dp(12);
        int chipH = m.dp(46);
        int chipX = wx + sidePad;
        int chipW = sideW - 2 * sidePad;
        int chipY = lineY - m.dp(10) - chipH;
        boolean chipHover = inside(mouseX, mouseY, chipX, chipY, chipW, chipH);
        Theme.rounded(context, chipX, chipY, chipW, chipH, m.radius(Theme.RADIUS - 2),
                chipHover ? Theme.SURFACE_ALT : Theme.SURFACE);
        Theme.border(context, chipX, chipY, chipW, chipH, m.radius(Theme.RADIUS - 2), Theme.BORDER);

        int avatar = Math.max(2, Math.min(chipH - m.dp(10), m.dp(28)));
        int avatarX = chipX + inset;
        int avatarY = chipY + (chipH - avatar) / 2;
        String account = activeAccountName();
        Theme.rounded(context, avatarX, avatarY, avatar, avatar, m.radius(Theme.RADIUS - 3), Theme.ACCENT);
        String letter = account.isEmpty() ? "?" : account.substring(0, 1).toUpperCase(Locale.ROOT);
        UiFont.NAME_BOLD.drawCenteredY(context, textRenderer, letter, avatarX + avatar / 2,
                avatarY + avatar / 2, 0xFF0B0C0F);

        int textXAccount = avatarX + avatar + m.dp(8);
        int textW = Math.max(m.dp(20), chipX + chipW - m.dp(12) - textXAccount);
        String name = UiFont.TAB_BOLD.trim(textRenderer, account, textW);
        int nameCap = Math.round(UiFont.TAB_BOLD.capHeight());
        int stateCap = Math.round(UiFont.BODY.capHeight());
        int nameGap = m.dp(2);
        int nameTop = chipY + (chipH - (nameCap + nameGap + stateCap)) / 2;
        int nameBaseline = nameTop + nameCap;
        int stateBaseline = nameBaseline + nameGap + stateCap;
        UiFont.TAB_BOLD.drawBaseline(context, textRenderer, name, textXAccount, nameBaseline, Theme.TEXT);
        String state = accountState();
        UiFont.BODY.drawBaseline(context, textRenderer, UiFont.BODY.trim(textRenderer, state, textW),
                textXAccount, stateBaseline, Theme.TEXT_DIM);
        Theme.circle(context, chipX + chipW - m.dp(10), chipY + chipH / 2f, 3 * m.u,
                client.player == null ? Theme.TEXT_DIM : Theme.ACCENT);

        hits.add(new Hit(new Rect(chipX, chipY, chipW, chipH), () -> {
            tab = Tab.ACCOUNTS;
            resetScroll();
            Theme.uiSound();
        }));

        int[] counts = accountCounts();
        String line = counts[0] + accountsWord(counts[0]) + " · " + counts[1] + " онлайн";
        int lineX = wx + sidePad + m.dp(2);
        int lineBaseline = lineY + Math.round(UiFont.SMALL.capHeight());
        Theme.circle(context, lineX + 2 * m.u, lineBaseline - UiFont.SMALL.capHeight() / 2f,
                2 * m.u, Theme.ACCENT);
        UiFont.SMALL.drawBaseline(context, textRenderer, line, lineX + m.dp(8), lineBaseline, Theme.TEXT_DIM);
    }

    private void drawTabs(DrawContext context, int mouseX, int mouseY) {
        context.fill(contentX, wy + titleH + tabsH, wx + ww, wy + titleH + tabsH + 1, Theme.BORDER);

        int tabY = wy + titleH + (tabsH - m.tabH) / 2;
        int tabBaseline = UiFont.TAB.baselineInBox(tabY, m.tabH);
        int cursor = contentX + contentPad;
        for (Tab value : Tab.values()) {
            int tabW = UiFont.TAB.width(textRenderer, value.label) + m.dp(18);
            boolean active = value == tab;
            boolean hovered = inside(mouseX, mouseY, cursor, tabY, tabW, m.tabH);
            int index = value.ordinal();
            tabHover[index].target(hovered ? 1f : 0f);
            tabActive[index].target(active ? 1f : 0f);
            float hv = tabHover[index].value();
            float av = tabActive[index].value();
            if (av > 0.001f) {
                Theme.rounded(context, cursor, tabY, tabW, m.tabH,
                        m.radius(Theme.RADIUS - 2),
                        Theme.alpha(Theme.SURFACE_ALT, Math.round(255f * av)));
            }
            if (hv > 0.001f && av < 0.999f) {
                int baseAlpha = (Theme.MODULE_HOVER >>> 24) & 0xFF;
                Theme.rounded(context, cursor, tabY, tabW, m.tabH,
                        m.radius(Theme.RADIUS - 2),
                        Theme.alpha(Theme.MODULE_HOVER,
                                Math.round(baseAlpha * hv * (1f - av))));
            }
            UiFont.TAB.drawBaseline(context, textRenderer, value.label,
                    cursor + m.dp(9), tabBaseline,
                    Theme.mix(Theme.TEXT_DIM, Theme.TEXT, Math.max(av, hv * 0.25f)));
            Tab picked = value;
            hits.add(new Hit(new Rect(cursor, tabY, tabW, m.tabH), () -> {
                tab = picked;
                resetScroll();
                searchFocused = false;
                Theme.uiSound();
            }));
            cursor += tabW + m.dp(4);
        }

        String hint = switch (tab) {
            case MODULES -> "ЛКМ — включить · ПКМ — настройки";
            case ACCOUNTS -> "ЛКМ — действия с аккаунтом";
            case HUD -> "Настройки HUD и превью";
        };
        if (UiFont.BODY.width(textRenderer, hint) > contentX + contentW - contentPad - cursor - m.dp(8)) {
            hint = tab == Tab.MODULES ? "ЛКМ · ПКМ" : "";
        }
        if (!hint.isEmpty()) {
            UiFont.BODY.drawRightBaseline(context, textRenderer, hint, contentX + contentW - contentPad,
                    tabBaseline, Theme.TEXT_DIM);
        }
    }

    private void drawModules(DrawContext context, int mouseX, int mouseY) {
        List<Module> modules = filteredModules();
        String section = searchText.isEmpty() ? category.label.toUpperCase(Locale.ROOT) : "ПОИСК";
        String count = searchText.isEmpty() ? moduleCount(modules.size()) : modules.size() + " найдено";
        drawSection(context, section, count);

        shown.clear();
        shown.addAll(modules);
        int cardX = contentX + contentPad;
        int cardW = Math.max(80, contentW - 2 * contentPad);
        int gap = m.dp(3);
        int total = 0;
        for (Module module : modules) {
            ModuleCard card = card(module);
            card.layout(m, 0, 0, cardW);
            total += card.height() + gap;
        }
        int listH = listBottom - listTop;
        maxScroll = Math.max(0, total - gap - listH);
        scroll = GuiMetrics.clamp(scroll, 0, maxScroll);
        scrollPx = smoothScroll();

        int y = listTop - scrollPx;
        context.enableScissor(contentX + 1, listTop, wx + ww - 1, listBottom);
        for (Module module : modules) {
            ModuleCard card = card(module);
            card.layout(m, cardX, y, cardW);
            card.render(context, mouseX, mouseY, textRenderer);
            y += card.height() + gap;
        }
        context.disableScissor();

        if (modules.isEmpty()) {
            int emptyCenter = listTop + Math.max(m.dp(20), listH / 3)
                    + Math.round(UiFont.BODY.capHeight() / 2f);
            UiFont.BODY.drawCenteredY(context, textRenderer, "Ничего не найдено",
                    contentX + contentW / 2, emptyCenter, Theme.TEXT_DIM);
            UiFont.SMALL.drawCenteredY(context, textRenderer, "Попробуй другое название или описание",
                    contentX + contentW / 2, emptyCenter + m.dp(14), Theme.TEXT_DIM);
        }
        drawScrollbar(context);
    }

    private void drawAccounts(DrawContext context, int mouseX, int mouseY) {
        Multiacc multiacc = CheatClient.MODULES.get(Multiacc.class);
        List<String> roster = multiacc == null ? List.of() : multiacc.accounts.get();
        drawSection(context, "АККАУНТЫ", roster.size() + " из 5");

        int gap = m.rowGap;
        int pad = m.dp(8);
        int chipH = m.dp(18);
        int nameCap = Math.round(UiFont.TAB_BOLD.capHeight());
        int bodyCap = Math.round(UiFont.BODY.capHeight());
        int lineH = Math.max(chipH, bodyCap);
        int rowBlock = nameCap + m.dp(4) + lineH;
        int rowH = Math.max(m.dp(48), rowBlock + pad * 2);

        int manageH = m.dp(24);
        int manageGap = m.dp(8);
        int manageY = listBottom - manageH;
        int accountsBottom = manageY - manageGap;
        actionBottom = accountsBottom;
        int total = Math.max(0, roster.size() * (rowH + gap) - gap);
        int viewH = accountsBottom - listTop;
        maxScroll = Math.max(0, total - viewH);
        scroll = GuiMetrics.clamp(scroll, 0, maxScroll);
        scrollPx = smoothScroll();

        int cardX = contentX + contentPad;
        int cardW = Math.max(80, contentW - 2 * contentPad);
        int textX = cardX + pad + m.dp(12);

        context.enableScissor(contentX + 1, listTop, wx + ww - 1, accountsBottom);
        if (roster.isEmpty()) {
            int emptyH = pad * 2 + bodyCap + m.dp(4) + Math.round(UiFont.SMALL.capHeight());
            int firstBaseline = listTop + pad + bodyCap;
            int secondBaseline = firstBaseline + m.dp(4) + Math.round(UiFont.SMALL.capHeight());
            Theme.rounded(context, cardX, listTop, cardW, emptyH, m.radius(3), Theme.SURFACE);
            Theme.border(context, cardX, listTop, cardW, emptyH, m.radius(3), Theme.BORDER);
            UiFont.BODY.drawBaseline(context, textRenderer, "Список аккаунтов пуст",
                    textX, firstBaseline, Theme.TEXT);
            UiFont.SMALL.drawBaseline(context, textRenderer, "Добавь ники в меню аккаунтов (Правый Ctrl)",
                    textX, secondBaseline, Theme.TEXT_DIM);
        }

        int y = listTop - scrollPx;
        for (String name : roster) {
            GameSession session = multiacc == null ? null : multiacc.manager().find(name);
            boolean playable = session != null && session.playable();
            boolean active = playable && session == multiacc.manager().active();
            Theme.rounded(context, cardX, y, cardW, rowH, m.radius(3), Theme.SURFACE);
            Theme.border(context, cardX, y, cardW, rowH, m.radius(3), Theme.BORDER);

            int dotColor = session == null ? Multiacc.OFFLINE_COLOR
                    : !playable ? Multiacc.OTHER_SERVER_COLOR
                    : multiacc.colorOf(session);
            int top = y + (rowH - rowBlock) / 2;
            int nameBaseline = top + nameCap;
            int lineTop = nameBaseline + m.dp(4);
            int actionBaseline = UiFont.BODY.baselineInBox(lineTop, lineH);
            int chipY = lineTop + (lineH - chipH) / 2;
            Theme.circle(context, cardX + pad + m.dp(4), nameBaseline - nameCap / 2f,
                    2.5f * m.u, dotColor);

            String status = session == null ? "офлайн" : !playable ? "подключение..." : active ? "активен" : "онлайн";
            int statusColor = session == null ? Theme.TEXT_DIM
                    : !playable ? Theme.WARNING
                    : active ? Theme.ACCENT : dotColor;
            int statusW = UiFont.BODY.width(textRenderer, status);
            int nameMax = cardX + cardW - pad - statusW - m.dp(8) - textX;
            String displayName = UiFont.TAB_BOLD.trim(textRenderer, name, Math.max(m.dp(24), nameMax));
            UiFont.TAB_BOLD.drawBaseline(context, textRenderer, displayName, textX, nameBaseline, Theme.TEXT);
            UiFont.BODY.drawRightBaseline(context, textRenderer, status,
                    cardX + cardW - pad, nameBaseline, statusColor);

            String address = session == null || session.address == null || session.address.isBlank()
                    ? "не подключён"
                    : session.address;
            List<RowAction> actions = rowActions(multiacc, name, session, playable, active);
            int actionsW = 0;
            for (RowAction action : actions) {
                actionsW += UiFont.BODY.width(textRenderer, action.label) + m.dp(16);
            }
            actionsW += Math.max(0, actions.size() - 1) * m.dp(4);
            int actionsX = cardX + cardW - pad - actionsW;
            int addressMax = Math.max(m.dp(20), actionsX - m.dp(8) - textX);
            UiFont.BODY.drawBaseline(context, textRenderer,
                    UiFont.BODY.trim(textRenderer, address, addressMax),
                    textX, actionBaseline, Theme.TEXT_DIM);

            int cx = actionsX;
            for (RowAction action : actions) {
                int w = UiFont.BODY.width(textRenderer, action.label) + m.dp(16);
                drawRowChip(context, textRenderer, action, cx, chipY, w, chipH, mouseX, mouseY);
                cx += w + m.dp(4);
            }
            y += rowH + gap;
        }
        context.disableScissor();

        String manage = "Управление аккаунтами";
        int manageW = Math.min(cardW, Math.max(m.dp(140),
                UiFont.BODY.width(textRenderer, manage) + m.dp(24)));
        int manageX = cardX + (cardW - manageW) / 2;
        int manageBaseline = UiFont.BODY.baselineInBox(manageY, manageH);
        boolean manageHover = inside(mouseX, mouseY, manageX, manageY, manageW, manageH);
        Theme.rounded(context, manageX, manageY, manageW, manageH, m.radius(3),
                manageHover ? Theme.SURFACE_ALT : Theme.SURFACE);
        Theme.border(context, manageX, manageY, manageW, manageH, m.radius(3),
                manageHover ? Theme.ACCENT : Theme.BORDER);
        UiFont.BODY.drawCenteredBaseline(context, textRenderer, manage, manageX + manageW / 2,
                manageBaseline, manageHover ? Theme.TEXT : Theme.TEXT_DIM);
        hits.add(new Hit(new Rect(manageX, manageY, manageW, manageH),
                () -> client.setScreen(new MultiaccScreen(this))));

        drawScrollbar(context);
    }

    private void drawHudTab(DrawContext context, int mouseX, int mouseY) {
        HUD hud = CheatClient.MODULES.get(HUD.class);
        drawSection(context, "HUD", hud == null ? "нет модуля" : "1 модуль");
        if (hud == null) {
            UiFont.BODY.drawBaseline(context, textRenderer, "Модуль HUD не найден",
                    contentX + m.pad, listTop + m.dp(12) + Math.round(UiFont.BODY.capHeight()),
                    Theme.TEXT_DIM);
            return;
        }

        ModuleCard card = card(hud);
        hudCard = card;
        if (!hudInitialized) {
            card.setExpanded(true);
            hudInitialized = true;
        }
        int cardX = contentX + contentPad;
        int cardW = Math.max(80, contentW - 2 * contentPad);
        int previewH = m.dp(100);
        int gap = m.dp(6);
        card.layout(m, 0, 0, cardW);
        int total = card.height() + gap + previewH;
        int listH = listBottom - listTop;
        maxScroll = Math.max(0, total - listH);
        scroll = GuiMetrics.clamp(scroll, 0, maxScroll);
        scrollPx = smoothScroll();

        int y = listTop - scrollPx;
        context.enableScissor(contentX + 1, listTop, wx + ww - 1, listBottom);
        card.layout(m, cardX, y, cardW);
        card.render(context, mouseX, mouseY, textRenderer);
        y += card.height() + gap;
        drawHudPreview(context, cardX, y, cardW, previewH, hud);
        context.disableScissor();
        drawScrollbar(context);
    }

    private void drawHudPreview(DrawContext context, int x, int y, int w, int h, HUD hud) {
        context.fill(x, y, x + w, y + h, 0x66000000);
        Theme.border(context, x, y, w, h, m.radius(3), Theme.BORDER);
        UiFont.SMALL_BOLD.drawBaselineTracked(context, textRenderer, "ПРЕВЬЮ HUD", x + m.dp(7),
                y + m.dp(5) + Math.round(UiFont.SMALL_BOLD.capHeight()), Theme.TEXT_DIM, 1);

        int accent = hud.color.get();
        if (hud.watermark.get()) {
            int markW = UiFont.TAB.width(textRenderer, "cheatclient") + m.dp(6);
            context.fill(x + m.dp(7), y + m.dp(18), x + m.dp(7) + markW, y + m.dp(30), 0xA0000000);
            context.fill(x + m.dp(7), y + m.dp(18), x + m.dp(7) + m.dp(2), y + m.dp(30), accent);
            UiFont.TAB.drawBaseline(context, textRenderer, "cheatclient", x + m.dp(11),
                    y + m.dp(20) + Math.round(UiFont.TAB.capHeight()), accent);
        }
        if (hud.arrayList.get()) {
            String[] samples = {"KillAura", "Velocity", "HUD"};
            int lineY = y + m.dp(18);
            for (String sample : samples) {
                int sampleW = UiFont.BODY.width(textRenderer, sample);
                int sx = x + w - m.dp(7) - sampleW;
                context.fill(sx - m.dp(2), lineY - m.dp(1), x + w - m.dp(7), lineY + m.dp(10), 0x50000000);
                UiFont.BODY.drawBaseline(context, textRenderer, sample, sx,
                        lineY + Math.round(UiFont.BODY.capHeight()), accent);
                lineY += m.dp(11);
            }
        }
        String roster = "1 Kpa6ov *";
        UiFont.SMALL.drawBaseline(context, textRenderer, roster, x + m.dp(7),
                y + h - m.dp(13) + Math.round(UiFont.SMALL.capHeight()), Theme.TEXT_DIM);
    }

    private void drawSection(DrawContext context, String title, String count) {
        int y = contentY + m.pad + m.dp(2);
        int x = contentX + contentPad + m.dp(4);
        int baseline = y + Math.round(UiFont.NAME_BOLD.capHeight());
        int titleW = UiFont.NAME_BOLD.trackedWidth(textRenderer, title, 1);
        UiFont.NAME_BOLD.drawBaselineTracked(context, textRenderer, title, x, baseline, Theme.TEXT, 1);
        if (count != null && !count.isEmpty()) {
            UiFont.BODY.drawBaseline(context, textRenderer, count,
                    x + titleW + m.dp(8), baseline, Theme.TEXT_DIM);
        }
    }

    private void drawStatusbar(DrawContext context) {
        context.fill(contentX, statusY, wx + ww - 1, statusY + 1, Theme.BORDER);

        int[] counts = accountCounts();
        int statusBaseline = UiFont.SMALL.baselineInBox(statusY, statusH);
        int cursor = contentX + m.pad;
        Theme.circle(context, cursor + m.dp(2), statusBaseline - UiFont.SMALL.capHeight() / 2f,
                2.5f * m.u, Theme.ACCENT);
        cursor += m.dp(16);
        cursor = statusText(context, counts[0] + accountsWord(counts[0]), cursor, statusBaseline, Theme.TEXT_DIM);
        cursor = statusText(context, " · ", cursor, statusBaseline, Theme.TEXT_DIM);
        cursor = statusText(context, counts[1] + " онлайн", cursor, statusBaseline, Theme.ACCENT);
        if (counts[2] > 0) {
            cursor = statusText(context, " · ", cursor, statusBaseline, Theme.TEXT_DIM);
            statusText(context, counts[2] + " другой сервер", cursor, statusBaseline, Theme.WARNING);
        }

        String tps = "TPS —";
        String ping = ping() >= 0 ? ping() + " ms" : "— ms";
        String fps = "FPS " + client.getCurrentFps();
        int separator = UiFont.SMALL.width(textRenderer, " · ");
        int total = UiFont.SMALL.width(textRenderer, tps) + UiFont.SMALL.width(textRenderer, ping)
                + UiFont.SMALL.width(textRenderer, fps) + separator * 2;
        int right = wx + ww - m.pad - total;
        right = statusText(context, tps, right, statusBaseline, Theme.TEXT_DIM);
        right = statusText(context, " · ", right, statusBaseline, Theme.TEXT_DIM);
        right = statusText(context, ping, right, statusBaseline, Theme.TEXT_DIM);
        right = statusText(context, " · ", right, statusBaseline, Theme.TEXT_DIM);
        statusText(context, fps, right, statusBaseline, Theme.TEXT_DIM);
    }

    private int statusText(DrawContext context, String value, int x, int baseline, int color) {
        UiFont.SMALL.drawBaseline(context, textRenderer, value, x, baseline, color);
        return x + UiFont.SMALL.width(textRenderer, value);
    }

    private static String accountsWord(int count) {
        int mod100 = count % 100;
        int mod10 = count % 10;
        if (mod10 == 1 && mod100 != 11) {
            return " аккаунт";
        }
        if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) {
            return " аккаунта";
        }
        return " аккаунтов";
    }

    private int smoothScroll() {
        long now = System.nanoTime();
        float dt = Math.min(50f, (now - scrollNanos) / 1_000_000f);
        scrollNanos = now;
        float k = 1f - (float) Math.exp(-dt / 60f);
        scrollSmooth += (scroll - scrollSmooth) * k;
        scrollSmooth = Math.max(0f, Math.min(maxScroll, scrollSmooth));
        if (Math.abs(scroll - scrollSmooth) < 0.5f) {
            scrollSmooth = scroll;
        }
        return Math.round(scrollSmooth);
    }

    private void resetScroll() {
        scroll = 0;
        scrollSmooth = 0f;
        scrollNanos = System.nanoTime();
    }

    private void drawScrollbar(DrawContext context) {
        int listH = listBottom - listTop;
        if (maxScroll <= 0 || listH <= 0) {
            return;
        }
        int barH = Math.max(m.dp(16), listH * listH / (listH + maxScroll));
        int shown = Math.round(scrollSmooth);
        int barY = listTop + (int) ((long) shown * (listH - barH) / maxScroll);
        Theme.rounded(context, wx + ww - m.dp(5), barY, m.dp(2), barH, m.radius(1),
                Theme.alpha(Theme.TEXT_DIM, 95));
    }

    private void drawToast(DrawContext context) {
        if (toast.isEmpty()) {
            return;
        }
        long age = System.currentTimeMillis() - toastAt;
        if (age > 7000) {
            toast = "";
            return;
        }
        float in = Math.min(1f, age / 200f);
        float out = Math.min(1f, (7000f - age) / 200f);
        float alpha = Math.max(0f, Math.min(in, out));
        int slide = Math.round((1f - in) * m.dp(6));
        String text = UiFont.BODY.trim(textRenderer, toast, Math.max(m.dp(120), ww * 2 / 3));
        int textW = UiFont.BODY.width(textRenderer, text);
        int boxW = textW + m.dp(16);
        int boxH = m.dp(16);
        int boxX = wx + (ww - boxW) / 2;
        int boxY = statusY - boxH - m.dp(5) + slide;
        int surfaceAlpha = (Theme.SURFACE_ALT >>> 24) & 0xFF;
        Theme.rounded(context, boxX, boxY, boxW, boxH, m.radius(3),
                Theme.alpha(Theme.SURFACE_ALT, Math.round(surfaceAlpha * alpha)));
        Theme.border(context, boxX, boxY, boxW, boxH, m.radius(3),
                Theme.alpha(Theme.ACCENT, Math.round(255f * alpha)));
        UiFont.BODY.drawBaseline(context, textRenderer, text, boxX + m.dp(8),
                UiFont.BODY.baselineInBox(boxY, boxH),
                Theme.alpha(Theme.TEXT, Math.round(255f * alpha)));
    }

    private List<RowAction> rowActions(Multiacc multiacc, String name,
                                       GameSession session, boolean playable, boolean active) {
        if (multiacc == null) {
            return List.of();
        }
        if (!multiacc.isEnabled()) {
            return List.of(new RowAction("Включить", true, true, () -> {
                multiacc.setEnabled(true);
                toast("Multiacc включён");
                Theme.uiSound();
            }));
        }
        if (session == null) {
            return List.of(
                    new RowAction("Войти", true, true, () -> {
                        toast(multiacc.connectAndSwitch(name));
                        Theme.uiSound();
                    }),
                    new RowAction("В фон", false, true, () -> {
                        toast(multiacc.connect(name));
                        Theme.uiSound();
                    }));
        }
        if (!playable) {
            return List.of(
                    new RowAction("Ожидание", false, false, null),
                    new RowAction("Стоп", false, true, () -> {
                        toast(multiacc.stop(name));
                        Theme.uiSound();
                    }));
        }
        if (active) {
            return List.of(
                    new RowAction("Активен", true, false, null),
                    new RowAction("Стоп", false, true, () -> {
                        toast(multiacc.stop(name));
                        Theme.uiSound();
                    }));
        }
        return List.of(
                new RowAction("Переключить", true, true, () -> {
                    toast(multiacc.switchAccount(name));
                    Theme.uiSound();
                }),
                new RowAction("Стоп", false, true, () -> {
                    toast(multiacc.stop(name));
                    Theme.uiSound();
                }));
    }

    private void drawRowChip(DrawContext context, TextRenderer textRenderer, RowAction action,
                             int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean hovered = action.enabled && inside(mouseX, mouseY, x, y, w, h);
        int fill;
        int border;
        int text;
        if (action.primary) {
            fill = Theme.alpha(Theme.ACCENT, hovered ? 70 : 42);
            border = Theme.alpha(Theme.ACCENT, 120);
            text = action.enabled ? Theme.ACCENT : Theme.alpha(Theme.ACCENT, 150);
        } else {
            fill = hovered ? Theme.SURFACE_ALT : Theme.SURFACE;
            border = Theme.BORDER;
            text = action.enabled ? Theme.TEXT : Theme.TEXT_DIM;
        }
        Theme.rounded(context, x, y, w, h, m.radius(2), fill);
        Theme.border(context, x, y, w, h, m.radius(2), border);
        UiFont.BODY.drawCenteredBaseline(context, textRenderer, action.label,
                x + w / 2, UiFont.BODY.baselineInBox(y, h), text);
        if (action.enabled && action.action != null
                && y >= listTop && y + h <= actionBottom) {
            hits.add(new Hit(new Rect(x, y, w, h), action.action));
        }
    }

    private List<Module> filteredModules() {
        String query = searchText.toLowerCase(Locale.ROOT).trim();
        if (query.isEmpty()) {
            return CheatClient.MODULES.byCategory(category);
        }
        List<Module> result = new ArrayList<>();
        for (Module module : CheatClient.MODULES.all()) {
            if (module.name.toLowerCase(Locale.ROOT).contains(query)
                    || module.description.toLowerCase(Locale.ROOT).contains(query)
                    || module.category.label.toLowerCase(Locale.ROOT).contains(query)
                    || Lang.hint(module.name).toLowerCase(Locale.ROOT).contains(query)) {
                result.add(module);
            }
        }
        return result;
    }

    private ModuleCard card(Module module) {
        return cards.computeIfAbsent(module, ModuleCard::new);
    }

    private String moduleCount(int count) {
        int mod100 = count % 100;
        int mod10 = count % 10;
        String word;
        if (mod100 >= 11 && mod100 <= 14) {
            word = "модулей";
        } else if (mod10 == 1) {
            word = "модуль";
        } else if (mod10 >= 2 && mod10 <= 4) {
            word = "модуля";
        } else {
            word = "модулей";
        }
        return count + " " + word;
    }

    private int[] accountCounts() {
        int[] out = new int[3];
        Multiacc multiacc = CheatClient.MODULES.get(Multiacc.class);
        if (multiacc == null) {
            return out;
        }
        out[0] = multiacc.accounts.get().size();
        for (String name : multiacc.accounts.get()) {
            GameSession session = multiacc.manager().find(name);
            if (session != null && session.playable()) {
                out[1]++;
                if (multiacc.colorOf(session) == Multiacc.OTHER_SERVER_COLOR) {
                    out[2]++;
                }
            }
        }
        return out;
    }

    private String activeAccountName() {
        if (client.getSession() != null && client.getSession().getUsername() != null
                && !client.getSession().getUsername().isBlank()) {
            return client.getSession().getUsername();
        }
        Multiacc multiacc = CheatClient.MODULES.get(Multiacc.class);
        if (multiacc != null && multiacc.manager().active() != null) {
            return multiacc.manager().active().name;
        }
        return "нет аккаунта";
    }

    private String accountState() {
        if (client.player == null) {
            return "меню";
        }
        int ping = ping();
        if (sideW < 100) {
            return ping >= 0 ? ping + " ms" : "world";
        }
        return ping >= 0 ? ping + " ms · world" : "world";
    }

    private int ping() {
        if (client.getNetworkHandler() == null) {
            return -1;
        }
        PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(client.getSession().getUuidOrNull());
        return entry == null ? -1 : entry.getLatency();
    }

    private void toast(String value) {
        toast = value == null ? "" : value;
        toastAt = System.currentTimeMillis();
    }

    private void openTheme() {
        CheatClient.CONFIG.save();
        client.setScreen(new ThemeScreen(this));
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mouseX = click.x();
        double mouseY = click.y();
        if (!inside(mouseX, mouseY, searchRect.x(), searchRect.y(), searchRect.w(), searchRect.h())) {
            searchFocused = false;
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (inside(mouseX, mouseY, hit.rect().x(), hit.rect().y(), hit.rect().w(), hit.rect().h())) {
                hit.action().run();
                return true;
            }
        }
        if (tab == Tab.MODULES) {
            for (int i = shown.size() - 1; i >= 0; i--) {
                if (mouseY >= listTop && mouseY < listBottom
                        && card(shown.get(i)).mouseClicked(mouseX, mouseY, click.button())) {
                    return true;
                }
            }
        } else if (tab == Tab.HUD && hudCard != null && mouseY >= listTop && mouseY < listBottom
                && hudCard.mouseClicked(mouseX, mouseY, click.button())) {
            return true;
        }
        return super.mouseClicked(click, doubled) || inside(mouseX, mouseY, wx, wy, ww, wh);
    }

    @Override
    public boolean mouseReleased(Click click) {
        for (ModuleCard card : cards.values()) {
            card.mouseReleased();
        }
        if (hudCard != null) {
            hudCard.mouseReleased();
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        for (ModuleCard card : cards.values()) {
            if (card.mouseDragged(click.x(), click.y())) {
                return true;
            }
        }
        if (hudCard != null && hudCard.mouseDragged(click.x(), click.y())) {
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseX < contentX || mouseX >= wx + ww || mouseY < listTop || mouseY >= listBottom) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        if (tab == Tab.MODULES) {
            for (Module module : shown) {
                if (card(module).mouseScrolled(mouseX, mouseY, verticalAmount)) {
                    return true;
                }
            }
        } else if (tab == Tab.HUD && hudCard != null
                && hudCard.mouseScrolled(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        if (maxScroll <= 0) {
            return true;
        }
        scroll = GuiMetrics.clamp(scroll - (int) Math.round(verticalAmount * Math.max(m.dp(18), m.rowH * 2)),
                0, maxScroll);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == GLFW.GLFW_KEY_F2 || key == GLFW.GLFW_KEY_F11) {
            return super.keyPressed(input);
        }
        if (searchFocused) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) {
                searchFocused = false;
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (!searchText.isEmpty()) {
                    searchText = searchText.substring(0, searchText.length() - 1);
                    resetScroll();
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_V && (input.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0) {
                String clipboard = client.keyboard.getClipboard();
                if (clipboard != null) {
                    clipboard = clipboard.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
                    int room = 32 - searchText.length();
                    if (room > 0) {
                        searchText += clipboard.substring(0, Math.min(room, clipboard.length()));
                        resetScroll();
                    }
                }
                return true;
            }
            return true;
        }
        for (ModuleCard card : cards.values()) {
            if (card.keyPressed(input)) {
                return true;
            }
        }
        if (hudCard != null && hudCard.keyPressed(input)) {
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        // The key that opened the screen is also dispatched to it; ignore that same press.
        if (key == GLFW.GLFW_KEY_RIGHT_SHIFT && System.currentTimeMillis() - openedAt > 250) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (!searchFocused) {
            return super.charTyped(input);
        }
        String typed = input.asString();
        if (typed.length() == 1 && typed.charAt(0) >= 32 && typed.charAt(0) != 127
                && searchText.length() < 32) {
            searchText += typed;
            resetScroll();
        }
        return true;
    }

    @Override
    public void close() {
        CheatClient.CONFIG.save();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private enum Tab {
        MODULES("Модули"),
        ACCOUNTS("Аккаунты"),
        HUD("HUD");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private record Rect(int x, int y, int w, int h) {
    }

    private record Hit(Rect rect, Runnable action) {
    }

    private record RowAction(String label, boolean primary, boolean enabled, Runnable action) {
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
