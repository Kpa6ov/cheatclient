package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.config.ProfileService;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.ModuleManager;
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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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
    private static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getModContainer("cheatclient").orElseThrow().getMetadata().getVersion().getFriendlyString();
    private static final java.nio.file.Path STARS = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("cheatclient-favorites.txt");
    private final java.util.Set<String> favorites = new java.util.LinkedHashSet<>();
    private boolean favoritesOnly;
    private final Anim marker = new Anim(0, 160);
    private boolean markerReady;

    private void star(Module module) {
        if (!favorites.remove(module.name)) favorites.add(module.name);
        try {
            java.nio.file.Files.write(STARS, favorites);
        } catch (java.io.IOException ex) {
            showToast("Не удалось сохранить избранное");
            CheatClient.LOGGER.warn("Saving favorites", ex);
        }
    }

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
    private Rect panelRect = new Rect(0, 0, 0, 0);
    private Module hoveredModule;
    private Module panelModule;
    private float panelScroll;
    private float panelMaxScroll;

    // Configs tab: the profile card grid and its three overlays.
    private final List<ProfileCard> profileCards = new ArrayList<>();
    private final List<Anim> profileHovers = new ArrayList<>();
    private int profileGridClipTop;
    private int profileGridClipBottom;
    private boolean profileMenuOpen;
    private String profileMenuTarget;
    private int profileMenuX;
    private int profileMenuY;
    /** Profile name whose "Удалить" entry is waiting for the confirming second click. */
    private String profileDeleteArmed;
    private String profileRenaming;
    private final StringBuilder profileRenameBuffer = new StringBuilder();
    private boolean profileRenameReplaceAll;
    private Rect profileRenameRect = new Rect(0, 0, 0, 0);
    private String profileViewName;
    private int profileViewScroll;
    private int profileViewMaxScroll;
    private Rect profileViewRect = new Rect(0, 0, 0, 0);
    /** Dashed "+ Новый" cards of both sections while the page is drawn. */
    private final List<ProfileCreateCard> profileCreateCards = new ArrayList<>();

    private String toast = "";
    private long toastAt;
    private ModuleCard hudCard;
    private boolean hudInitialized;
    private final Anim tooltipAnim = new Anim(0f, 120f);
    private ModuleCard.DescTip lastTooltip;
    private long tipHoverAt;
    private String tipHoverKey = "";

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
        try {
            if (java.nio.file.Files.isRegularFile(STARS)) favorites.addAll(java.nio.file.Files.readAllLines(STARS));
        } catch (java.io.IOException ex) {
            CheatClient.LOGGER.warn("Loading favorites", ex);
        }
        this.parent = parent;
        for (int i = 0; i < navHover.length; i++) {
            navHover[i] = new Anim(0f, 120f);
            navActive[i] = new Anim(0f, 150f);
        }
        for (int i = 0; i < tabHover.length; i++) {
            tabHover[i] = new Anim(0f, 120f);
            tabActive[i] = new Anim(0f, 150f);
        }
        // Reopen on the last used tab/category instead of always Combat.
        tab = tabByName(CheatClient.CONFIG == null ? null : CheatClient.CONFIG.guiTab());
        category = categoryByName(CheatClient.CONFIG == null ? null : CheatClient.CONFIG.guiCategory());
    }

    @Override
    protected void init() {
        searchFocused = false;
        resetTooltip();
        resetProfileOverlays();
        // Saved category may have lost all its modules after a re-sort.
        if (CheatClient.MODULES != null && clickGuiCategory(category).isEmpty()) {
            category = Category.COMBAT;
        }
    }

    private void layout() {
        // shortcut: no "enlarge window" fallback below s*guiScale 0.8; all accepted windows stay above it.
        float fit = Math.min(1f, Math.min((width - 8) / (float) BASE_W,
                (height - 8) / (float) BASE_H));
        // User zoom rides on top of the fit factor but never exceeds the screen.
        float scale = Math.min(fit, fit * Theme.uiScale);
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
            case CONFIGS -> drawProfilesPage(context, mouseX, mouseY);
        }
        drawStatusbar(context);
        drawToast(context);
        HudEditor.render(context, mouseX, mouseY, m);
        drawSettingHint(context, mouseX, mouseY);
        drawProfileOverlays(context, mouseX, mouseY);
        UiFont.setScale(1f);
        // The media player is not drawn here any more: its floating panel covered the
        // GUI's own header, search field and tabs, which the user never asked for. The
        // widget itself skips the HUD pass while this screen is open (see
        // MediaPlayer.renderWidget), so the player only exists on world/container screens.
    }

    /** Tooltip for the setting under the cursor, drawn last so nothing clips it. */
    private void drawSettingHint(DrawContext context, int mouseX, int mouseY) {
        if (tab != Tab.MODULES) {
            return;
        }
        SettingHints.Hint hint = null;
        // Only the open module's rows live in the panel; rows of collapsed cards keep
        // stale rectangles from the last layout and used to answer for other modules.
        if (panelModule != null) {
            hint = card(panelModule).hintAt(mouseX, mouseY);
        }
        if (hint == null) {
            return;
        }
        int pad = m.dp(7);
        int maxW = Math.min(m.dp(300), ww - 2 * m.dp(16));
        String body = hint.text();
        int textW = Math.min(maxW - pad * 2, UiFont.SMALL.width(textRenderer, body));
        List<String> lines = wrapDescription(body, textW);
        int boxW = 0;
        for (String line : lines) {
            boxW = Math.max(boxW, UiFont.SMALL.width(textRenderer, line));
        }
        boxW = Math.max(boxW, UiFont.SMALL_BOLD.width(textRenderer, hint.name())) + pad * 2;
        int lineH = Math.round(UiFont.SMALL.lineHeight());
        int boxH = pad * 2 + lineH + m.dp(2) + lines.size() * lineH;
        int boxX = mouseX + m.dp(12);
        int boxY = mouseY + m.dp(12);
        if (boxX + boxW > wx + ww - m.dp(6)) {
            boxX = mouseX - boxW - m.dp(12);
        }
        if (boxY + boxH > statusY - m.dp(4)) {
            boxY = mouseY - boxH - m.dp(10);
        }
        boxX = Math.max(wx + m.dp(6), boxX);
        boxY = Math.max(wy + m.dp(6), boxY);
        Theme.panel(context, boxX, boxY, boxW, boxH, m.radius(Theme.RADIUS - 2), Theme.SURFACE_ALT);
        UiFont.SMALL_BOLD.draw(context, textRenderer, hint.name(), boxX + pad, boxY + pad, Theme.ACCENT);
        int lineY = boxY + pad + lineH + m.dp(2);
        for (String line : lines) {
            UiFont.SMALL.draw(context, textRenderer, line, boxX + pad, lineY, Theme.TEXT_DIM);
            lineY += lineH;
        }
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
                ? "v" + VERSION + " · Fabric 1.21.11 · " + Theme.preset.label
                : "v" + VERSION + " · " + Theme.preset.label;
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
        int searchW = Math.min(m.dp(300), rightCursor - searchX - m.dp(44));
        if (searchW < m.dp(64)) {
            searchW = Math.max(m.dp(44), rightCursor - searchX);
            searchX = Math.max(brandX + Math.min(m.dp(48), brandW), rightCursor - searchW);
        }
        searchW = Math.max(m.dp(40), Math.min(searchW, wx + ww - m.pad - searchX));
        searchRect = new Rect(searchX, searchY, searchW, m.searchH);
        HudEditor.drawButton(context, textRenderer, m, searchRect.x() + searchRect.w() + m.dp(6), searchRect.y(), m.dp(38), searchRect.h(), mouseX, mouseY);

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
        int dot = m.dp(13);
        int gap = m.dp(2);
        int textX = rowX + inset + dot + m.dp(9);
        int rowY = navTop;
        for (Category value : Category.values()) {
            // A category with nothing in it is noise; Extras emptied out when its
            // modules were sorted into real categories.
            if (CheatClient.MODULES != null && clickGuiCategory(value).isEmpty()) {
                continue;
            }
            boolean active = tab == Tab.MODULES && !favoritesOnly && value == category && searchText.isEmpty();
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
            }
            if (hv > 0.001f && av < 0.999f) {
                int baseAlpha = (Theme.MODULE_HOVER >>> 24) & 0xFF;
                Theme.rounded(context, rowX, rowY, rowW, m.navH, navRadius,
                        Theme.alpha(Theme.MODULE_HOVER,
                                Math.round(baseAlpha * hv * (1f - av))));
            }
            int navBaseline = UiFont.NAV.baselineInBox(rowY, m.navH);
            if (active) moveMarker(context, rowX, rowY, navTop);
            String icon = switch (value) {
                case COMBAT -> "\uE32A";
                case MOVEMENT -> "\uE9E4";
                case RENDER -> "\uE30C";
                case WORLD -> "\uE80B";
                case MISC -> "\uE8B8";
                case MULTIACC -> "\uE7FD";
                default -> "\uE8EF";
            };
            UiFont.ICONS.drawCenteredY(context, textRenderer, icon, rowX + inset + dot / 2,
                    rowY + m.navH / 2, active ? Theme.ACCENT : hovered ? Theme.TEXT : Theme.TEXT_DIM);
            UiFont.NAV.drawBaseline(context, textRenderer, value.label, textX, navBaseline,
                    Theme.mix(Theme.TEXT_DIM, Theme.TEXT, Math.max(av, hv * 0.25f)));
            String count = String.valueOf(clickGuiCategory(value).size());
            UiFont.BODY.drawRightBaseline(context, textRenderer, count,
                    rowX + rowW - inset, navBaseline, Theme.mix(Theme.TEXT_DIM, Theme.ACCENT, av));
            Category picked = value;
            hits.add(new Hit(new Rect(rowX, rowY, rowW, m.navH), () -> {
                favoritesOnly = false;
                category = picked;
                tab = Tab.MODULES;
                rememberSelection();
                searchText = "";
                searchFocused = false;
                resetScroll();
                Theme.uiSound();
            }));
            rowY += m.navH + gap;
        }

        boolean starred = favoritesOnly && tab == Tab.MODULES && searchText.isEmpty();
        if (starred) moveMarker(context, rowX, rowY, navTop);
        boolean over = inside(mouseX, mouseY, rowX, rowY, rowW, m.navH);
        if (starred || over) Theme.rounded(context, rowX, rowY, rowW, m.navH, m.radius(6),
                Theme.alpha(Theme.ACCENT, starred ? 36 : 17));
        UiFont.ICONS.drawCenteredY(context, textRenderer, "\uE838", rowX + inset + dot / 2,
                rowY + m.navH / 2, starred ? Theme.ACCENT : Theme.TEXT_DIM);
        UiFont.NAV.drawBaseline(context, textRenderer, "Избранное", textX,
                UiFont.NAV.baselineInBox(rowY, m.navH), starred ? Theme.TEXT : Theme.TEXT_DIM);
        hits.add(new Hit(new Rect(rowX, rowY, rowW, m.navH), () -> {
            favoritesOnly = true;
            tab = Tab.MODULES;
            searchText = "";
            searchFocused = false;
            resetScroll();
            Theme.uiSound();
        }));

        int lineY = wy + wh - sidePad - m.dp(12);
        int chipH = m.dp(46);
        int chipX = wx + sidePad;
        int chipW = sideW - 2 * sidePad;
        int chipY = lineY - m.dp(10) - chipH;
        int galleryY = rowY + m.navH + gap;
        if (galleryY + m.navH <= chipY - gap) {
            boolean galleryHover = inside(mouseX, mouseY, rowX, galleryY, rowW, m.navH);
            if (galleryHover) Theme.rounded(context, rowX, galleryY, rowW, m.navH, m.radius(6),
                    Theme.alpha(Theme.ACCENT, 17));
            UiFont.ICONS.drawCenteredY(context, textRenderer, "\uE43E", rowX + inset + dot / 2,
                    galleryY + m.navH / 2, galleryHover ? Theme.ACCENT : Theme.TEXT_DIM);
            String gallery = UiFont.NAV.trim(textRenderer, "Галерея", Math.max(0, rowX + rowW - inset - textX));
            UiFont.NAV.drawBaseline(context, textRenderer, gallery, textX,
                    UiFont.NAV.baselineInBox(galleryY, m.navH), galleryHover ? Theme.TEXT : Theme.TEXT_DIM);
            hits.add(new Hit(new Rect(rowX, galleryY, rowW, m.navH), () -> {
                Theme.uiSound();
                com.he.cheatclient.gallery.GalleryRuntime.open(this, null);
            }));
        }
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
            rememberSelection();
            resetScroll();
            Theme.uiSound();
        }));

    }

    private void moveMarker(DrawContext context, int x, int y, int top) {
        int span = Category.values().length * (m.navH + m.dp(2));
        float position = (y - top) / (float) Math.max(1, span);
        if (!markerReady) marker.snap(position);
        markerReady = true;
        marker.target(position);
        Theme.rounded(context, x, top + Math.round(marker.value() * span), Math.max(1, m.dp(2)),
                m.navH, m.radius(1), Theme.ACCENT);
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
                rememberSelection();
                resetScroll();
                searchFocused = false;
                resetTooltip();
                Theme.uiSound();
            }));
            cursor += tabW + m.dp(4);
        }

        String hint = switch (tab) {
            case MODULES -> "ЛКМ — включить · ПКМ — настройки";
            case ACCOUNTS -> "ЛКМ — действия с аккаунтом";
            case CONFIGS -> "ЛКМ — применить · ПКМ — меню";
            case HUD -> "Настройки HUD и превью";
        };
        if (UiFont.BODY.width(textRenderer, hint) > contentX + contentW - contentPad - cursor - m.dp(8)) {
            hint = switch (tab) {
                case MODULES, CONFIGS -> "ЛКМ · ПКМ";
                default -> "";
            };
        }
        if (!hint.isEmpty()) {
            UiFont.BODY.drawRightBaseline(context, textRenderer, hint, contentX + contentW - contentPad,
                    tabBaseline, Theme.TEXT_DIM);
        }
    }

    /**
     * Right-hand column: settings of the opened module, or a hint for the hovered
     * one when nothing is open. The column never changes size, so nothing jumps.
     */
    private void drawSidePanel(DrawContext context, int mouseX, int mouseY, List<Module> modules,
                               int px, int py, int pw, int ph) {
        panelRect = new Rect(px, py, pw, ph);
        Theme.panel(context, px, py, pw, ph, m.radius(Theme.RADIUS - 2), Theme.SURFACE);

        ModuleCard expandedCard = null;
        Module expandedModule = null;
        Module hovered = null;
        for (Module module : modules) {
            ModuleCard card = card(module);
            if (card.expanded() && expandedCard == null) {
                expandedCard = card;
                expandedModule = module;
            }
            if (hovered == null && card.contains(mouseX, mouseY)) {
                hovered = module;
            }
        }
        hoveredModule = hovered;
        if (panelModule != expandedModule) {
            panelScroll = 0f;
        }
        panelModule = expandedModule;

        int pad = m.dp(10);
        int innerX = px + pad;
        int innerW = Math.max(m.dp(60), pw - pad * 2);
        int top = py + pad;

        if (expandedCard != null) {
            UiFont.NAME_BOLD.draw(context, textRenderer, expandedModule.name, innerX, top, Theme.TEXT);
            top += Math.round(UiFont.NAME_BOLD.capHeight()) + m.dp(4);
            String desc = UiFont.BODY.trim(textRenderer, expandedModule.description, innerW);
            UiFont.SMALL.draw(context, textRenderer, desc, innerX, top, Theme.TEXT_DIM);
            top += Math.round(UiFont.SMALL.capHeight()) + m.dp(8);
            context.fill(innerX, top, innerX + innerW, top + 1, Theme.BORDER);
            top += m.dp(8);
            // Profile cards live in the Configs tab now; this panel keeps only the
            // module's own rows.
            int rowsTop = top;
            int visible = py + ph - m.dp(6) - top;
            int height = (rowsTop - top)
                    + expandedCard.layoutRowsAt(m, px, rowsTop - Math.round(panelScroll), pw);
            panelMaxScroll = Math.max(0, height - visible);
            panelScroll = Math.max(0f, Math.min(panelMaxScroll, panelScroll));
            if (panelScroll > 0.5f) {
                expandedCard.layoutRowsAt(m, px, rowsTop - Math.round(panelScroll), pw);
            }
            context.enableScissor(px + 1, top, px + pw - 1, py + ph - 1);
            expandedCard.renderRows(context, mouseX, mouseY, textRenderer);
            context.disableScissor();
            if (panelMaxScroll > 0.5f) {
                drawPanelScrollbar(context, px + pw - m.dp(4), top, py + ph - 1);
            }
            return;
        }
        panelScroll = 0f;
        panelMaxScroll = 0f;

        if (hovered == null) {
            UiFont.SMALL.drawCentered(context, textRenderer, "наведись на модуль",
                    px + pw / 2, py + ph / 2 - 4, Theme.TEXT_DIM);
            return;
        }

        UiFont.NAME_BOLD.draw(context, textRenderer, hovered.name, innerX, top, Theme.ACCENT);
        top += Math.round(UiFont.NAME_BOLD.capHeight()) + m.dp(4);
        for (String line : wrapDescription(hovered.description, innerW)) {
            UiFont.SMALL.draw(context, textRenderer, line, innerX, top, Theme.TEXT_DIM);
            top += Math.round(UiFont.SMALL.lineHeight());
        }
        top += m.dp(6);
        context.fill(innerX, top, innerX + innerW, top + 1, Theme.BORDER);
        top += m.dp(8);
        int shownCount = 0;
        for (var setting : hovered.settings.all()) {
            if (!setting.visible() || setting instanceof com.he.cheatclient.setting.KeybindSetting) {
                continue;
            }
            if (shownCount >= 5) {
                break;
            }
            UiFont.SMALL.draw(context, textRenderer, setting.name, innerX, top, Theme.TEXT_DIM);
            String value = UiFont.SMALL.trim(textRenderer, setting.displayValue(), innerW / 2);
            UiFont.SMALL.drawRight(context, textRenderer, value, innerX + innerW, top, Theme.TEXT);
            top += Math.round(UiFont.SMALL.lineHeight()) + m.dp(3);
            shownCount++;
        }
        top += m.dp(6);
        UiFont.SMALL.draw(context, textRenderer, "ЛКМ — включить · ПКМ — открыть", innerX, top, Theme.TEXT_DIM);
    }

    private void drawPanelScrollbar(DrawContext context, int x, int top, int bottom) {
        int trackH = bottom - top;
        if (trackH <= 4) {
            return;
        }
        int barH = Math.max(m.dp(14), Math.round(trackH * (trackH / (trackH + panelMaxScroll))));
        int travel = Math.max(0, trackH - barH);
        int barY = top + Math.round(travel * (panelScroll / Math.max(1f, panelMaxScroll)));
        Theme.rounded(context, x, top, m.dp(2), trackH, m.radius(1), Theme.alpha(Theme.BORDER, 120));
        Theme.rounded(context, x, barY, m.dp(2), barH, m.radius(1), Theme.alpha(Theme.ACCENT, 150));
    }

    // ------------------------------------------------------------------
    // Configs tab: full-width profile grid, context menu, rename and preview.
    // ------------------------------------------------------------------

    private static final int PROFILE_COLUMNS = 3;
    /** Fixed card height; the width is derived from the work area so exactly three fit. */
    private static final int PROFILE_CARD_H = 110;
    private static final int PROFILE_GAP = 10;
    /** Breathing room between the "БОЕВЫЕ" and "HUD" sections. */
    private static final int PROFILE_SECTION_GAP = 14;
    /** Square slot for a profile thumbnail/icon in the card's left column. */
    private static final int PROFILE_THUMB = 46;
    private static final int PROFILE_CARD_PAD = 12;
    private static final int PROFILE_CARD_FILL = 0xCC15171D;
    private static final int PROFILE_CARD_BORDER = 0x22FFFFFF;
    /** Material Icons "person" glyph: the placeholder in the thumbnail slot. */
    private static final String PROFILE_ICON = "\uE7FD";
    private static final DateTimeFormatter PROFILE_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private record ProfileCard(String name, ProfileService.Kind kind, Rect rect) {
    }

    /** Dashed "+ Новый" card of one section; the kind decides what the new profile holds. */
    private record ProfileCreateCard(ProfileService.Kind kind, Rect rect) {
    }

    private Anim profileHover(int index) {
        while (profileHovers.size() <= index) {
            profileHovers.add(new Anim(0f, 120f));
        }
        return profileHovers.get(index);
    }

    /**
     * The whole content area of the Configs tab: two stacked sections, "БОЕВЫЕ" (PVP)
     * and "HUD". Each section has its own three-column card grid, its own counter, its
     * own dashed "+ Новый" card and an empty hint; both share the same scroll and one
     * scrollbar. Cards carry a PVP/HUD corner badge so the kind is visible at a glance.
     */
    private void drawProfilesPage(DrawContext context, int mouseX, int mouseY) {
        profileCards.clear();
        profileCreateCards.clear();
        profileGridClipTop = listTop;
        profileGridClipBottom = listBottom;
        ProfileService profiles = ProfileService.INSTANCE;
        List<ProfileService.ProfileInfo> infos = profiles == null ? List.of() : profiles.profileInfos();
        drawSection(context, "КОНФИГИ", profilesWord(infos.size()));
        if (profiles == null) {
            UiFont.BODY.drawBaseline(context, textRenderer, "Сервис профилей не найден",
                    contentX + contentPad + m.dp(4),
                    listTop + m.dp(12) + Math.round(UiFont.BODY.capHeight()), Theme.TEXT_DIM);
            return;
        }

        // Two independent card lists; the kind comes from the profile file root.
        List<ProfileService.ProfileInfo> combat = profilesOf(infos, ProfileService.Kind.COMBAT);
        List<ProfileService.ProfileInfo> hud = profilesOf(infos, ProfileService.Kind.HUD);

        int gap = m.dp(PROFILE_GAP);
        int cardH = m.dp(PROFILE_CARD_H);
        int innerW = Math.max(1, contentW - 2 * contentPad);
        // Exactly three cards per row: the width is the work area minus the two
        // gaps, split three ways, so no ragged fourth column can ever appear.
        int cardW = Math.max(1, (innerW - (PROFILE_COLUMNS - 1) * gap) / PROFILE_COLUMNS);
        int gridW = PROFILE_COLUMNS * cardW + (PROFILE_COLUMNS - 1) * gap;
        int gridX = contentX + contentPad + Math.max(0, (innerW - gridW) / 2);
        int viewH = listBottom - listTop;
        int totalH = m.dp(2) + profileSectionHeight(combat, cardH, gap)
                + profileSectionHeight(hud, cardH, gap) + 2 * m.dp(PROFILE_SECTION_GAP)
                + m.dp(10) + Math.round(UiFont.SMALL.capHeight());
        maxScroll = Math.max(0, totalH - viewH);
        scroll = GuiMetrics.clamp(scroll, 0, maxScroll);
        scrollPx = smoothScroll();

        boolean pageHovered = inside(mouseX, mouseY, contentX, listTop, contentW, viewH);
        int cursorY = listTop + m.dp(2) - scrollPx;
        context.enableScissor(contentX + 1, listTop, wx + ww - 1, listBottom);
        cursorY = drawProfileSection(context, ProfileService.Kind.COMBAT, "БОЕВЫЕ", combat,
                cursorY, gridX, cardW, gap, cardH, 0, mouseX, mouseY, pageHovered);
        cursorY = drawProfileSection(context, ProfileService.Kind.HUD, "HUD", hud,
                cursorY, gridX, cardW, gap, cardH, combat.size() + 1, mouseX, mouseY, pageHovered);
        int legendBaseline = cursorY + m.dp(10) + Math.round(UiFont.SMALL.capHeight());
        String keys = "Следующий " + keyLabel(profiles.nextKey()) + " · Предыдущий " + keyLabel(profiles.previousKey());
        UiFont.SMALL.drawRightBaseline(context, textRenderer,
                UiFont.SMALL.trim(textRenderer, keys, Math.max(m.dp(40), innerW)),
                contentX + contentW - contentPad - m.dp(4), legendBaseline, Theme.TEXT_DIM);
        context.disableScissor();
        drawScrollbar(context);
    }

    private static List<ProfileService.ProfileInfo> profilesOf(List<ProfileService.ProfileInfo> infos,
                                                               ProfileService.Kind kind) {
        List<ProfileService.ProfileInfo> section = new ArrayList<>();
        for (ProfileService.ProfileInfo info : infos) {
            if (info.kind() == kind) {
                section.add(info);
            }
        }
        return section;
    }

    /** Height of one section: header + optional empty hint + its card grid (create card included). */
    private int profileSectionHeight(List<ProfileService.ProfileInfo> section, int cardH, int gap) {
        int rows = (section.size() + PROFILE_COLUMNS) / PROFILE_COLUMNS;
        int gridH = rows * cardH + Math.max(0, rows - 1) * gap;
        int hintH = section.isEmpty() ? Math.round(UiFont.SMALL.capHeight()) + m.dp(6) : 0;
        return m.sectionH + hintH + m.dp(2) + gridH;
    }

    /**
     * Draws one section from {@code top} down and returns the y where the next section
     * starts. Order inside a section: header + counter, empty hint, profile cards,
     * dashed "+ Новый" card. Everything is inside the shared scissor of the page.
     */
    private int drawProfileSection(DrawContext context, ProfileService.Kind kind, String title,
                                   List<ProfileService.ProfileInfo> section,
                                   int top, int gridX, int cardW, int gap, int cardH,
                                   int hoverBase, int mouseX, int mouseY, boolean pageHovered) {
        int x = contentX + contentPad + m.dp(4);
        int headerBaseline = top + Math.round(UiFont.NAME_BOLD.capHeight());
        int titleW = UiFont.NAME_BOLD.trackedWidth(textRenderer, title, 1);
        UiFont.NAME_BOLD.drawBaselineTracked(context, textRenderer, title, x, headerBaseline, Theme.TEXT, 1);
        UiFont.BODY.drawBaseline(context, textRenderer, profilesWord(section.size()),
                x + titleW + m.dp(8), headerBaseline, Theme.TEXT_DIM);
        int cursorY = top + m.sectionH;
        if (section.isEmpty()) {
            // The section keeps its own "+ Новый" card, so the hint can point at it.
            int hintBaseline = cursorY + Math.round(UiFont.SMALL.capHeight());
            UiFont.SMALL.drawBaseline(context, textRenderer,
                    UiFont.SMALL.trim(textRenderer, "Профилей нет — нажми + Новый",
                            Math.max(m.dp(40), contentW - 2 * contentPad)),
                    x, hintBaseline, Theme.TEXT_DIM);
            cursorY = hintBaseline + m.dp(6);
        }

        int gridY = cursorY + m.dp(2);
        for (int index = 0; index < section.size(); index++) {
            ProfileService.ProfileInfo info = section.get(index);
            int column = index % PROFILE_COLUMNS;
            int row = index / PROFILE_COLUMNS;
            int cardX = gridX + column * (cardW + gap);
            int cardY = gridY + row * (cardH + gap);
            boolean visible = cardY + cardH > listTop && cardY < listBottom;
            boolean hovered = visible && pageHovered
                    && inside(mouseX, mouseY, cardX, cardY, cardW, cardH);
            Anim anim = profileHover(hoverBase + index);
            anim.target(hovered ? 1f : 0f);
            float hoverValue = anim.value();
            profileCards.add(new ProfileCard(info.name(), kind, new Rect(cardX, cardY, cardW, cardH)));
            drawProfileCard(context, info, cardX, cardY, cardW, cardH, hovered, hoverValue);
        }
        // The dashed "+ Новый" card closes this section's grid; it creates a profile
        // of this section's kind only.
        int createIndex = section.size();
        int createColumn = createIndex % PROFILE_COLUMNS;
        int createRow = createIndex / PROFILE_COLUMNS;
        int createX = gridX + createColumn * (cardW + gap);
        int createY = gridY + createRow * (cardH + gap);
        boolean createVisible = createY + cardH > listTop && createY < listBottom;
        boolean createHovered = createVisible && pageHovered
                && inside(mouseX, mouseY, createX, createY, cardW, cardH);
        Anim createAnim = profileHover(hoverBase + createIndex);
        createAnim.target(createHovered ? 1f : 0f);
        Rect createRect = drawProfileCreateCard(context, createX, createY, cardW, cardH,
                createHovered, createAnim.value());
        profileCreateCards.add(new ProfileCreateCard(kind, createRect));
        int rows = (section.size() + 1 + PROFILE_COLUMNS - 1) / PROFILE_COLUMNS;
        return gridY + rows * cardH + Math.max(0, rows - 1) * gap + m.dp(PROFILE_SECTION_GAP);
    }

    /** One profile card: thumbnail, name/count/date block and the PVP/HUD corner badge. */
    private void drawProfileCard(DrawContext context, ProfileService.ProfileInfo info,
                                 int cardX, int cardY, int cardW, int cardH,
                                 boolean hovered, float hoverValue) {
        ProfileService profiles = ProfileService.INSTANCE;
        boolean active = profiles != null && profiles.isActive(info.name());
        boolean renaming = info.name().equals(profileRenaming);
        int pad = m.dp(PROFILE_CARD_PAD);

        int radius = m.radius(Theme.RADIUS - 3);
        Theme.rounded(context, cardX, cardY, cardW, cardH, radius, PROFILE_CARD_FILL);
        if (hoverValue > 0.01f && !active) {
            Theme.rounded(context, cardX + 1, cardY + 1, cardW - 2, cardH - 2,
                    Math.max(1, radius - 1), Theme.alpha(Theme.ACCENT, Math.round(20f * hoverValue)));
        }
        int border = active ? Theme.alpha(Theme.ACCENT, 170)
                : hovered || renaming ? Theme.ACCENT : PROFILE_CARD_BORDER;
        Theme.border(context, cardX, cardY, cardW, cardH, radius, border);

        if (active) {
            Theme.rounded(context, cardX + m.dp(5), cardY + m.dp(14),
                    m.dp(2), cardH - m.dp(28), m.radius(1), Theme.ACCENT);
        }

        // Kind badge in the empty top-right corner, above the text block.
        drawProfileBadge(context, info.kind(), cardX + cardW - pad, cardY + pad);

        // Thumbnail slot: a tinted square with the avatar glyph, centred vertically.
        int thumb = m.dp(PROFILE_THUMB);
        int thumbX = cardX + pad;
        int thumbY = cardY + (cardH - thumb) / 2;
        int thumbRadius = m.radius(8);
        Theme.rounded(context, thumbX, thumbY, thumb, thumb, thumbRadius,
                active ? Theme.alpha(Theme.ACCENT, 26) : 0x14FFFFFF);
        Theme.border(context, thumbX, thumbY, thumb, thumb, thumbRadius,
                active ? Theme.alpha(Theme.ACCENT, 120) : 0x22FFFFFF);
        String profileGlyph = info.kind() == ProfileService.Kind.HUD ? "\uE30C" : "\uE32A";
        int iconX = thumbX + (thumb - UiFont.ICONS.width(textRenderer, profileGlyph)) / 2;
        float iconBaseline = thumbY + thumb / 2f
                + (UiFont.ICONS.ascent() - UiFont.ICONS.descent()) / 2f;
        UiFont.ICONS.drawBaseline(context, textRenderer, profileGlyph, iconX, iconBaseline,
                active ? Theme.ACCENT : Theme.alpha(Theme.TEXT_DIM, 210));

        // Name / module count / date share the text column to the right of the
        // thumbnail and are centred as one three-line block in the card.
        int textX = thumbX + thumb + m.dp(10);
        int textW = Math.max(m.dp(16), cardX + cardW - pad - textX);
        float nameCap = UiFont.NAME_BOLD.capHeight();
        float smallCap = UiFont.SMALL.capHeight();
        float lineGap = m.dp(3);
        float blockH = nameCap + lineGap + smallCap + m.dp(5) + smallCap;
        float nameBaseline = cardY + (cardH - blockH) / 2f + nameCap;
        float countBaseline = nameBaseline + lineGap + smallCap;
        float dateBaseline = countBaseline + m.dp(5) + smallCap;
        UiFont.NAME_BOLD.drawBaseline(context, textRenderer,
                UiFont.NAME_BOLD.trim(textRenderer, info.name(), textW), textX, nameBaseline,
                active ? Theme.ACCENT : Theme.TEXT);
        UiFont.SMALL.drawBaseline(context, textRenderer,
                UiFont.SMALL.trim(textRenderer,
                        ProfileService.modulesLabel(info.enabledModules()), textW),
                textX, countBaseline, active ? Theme.alpha(Theme.ACCENT, 190) : Theme.TEXT_DIM);
        String date = profileDate(info.modifiedAt());
        if (!date.isEmpty()) {
            UiFont.SMALL.drawBaseline(context, textRenderer,
                    UiFont.SMALL.trim(textRenderer, date, textW),
                    textX, dateBaseline, Theme.TEXT_DIM);
        }
    }

    /** Border-only corner badge: accent {@code PVP} for combat, warning {@code HUD} for widgets. */
    private void drawProfileBadge(DrawContext context, ProfileService.Kind kind, int right, int top) {
        String label = kind.badge();
        int color = kind == ProfileService.Kind.HUD ? Theme.WARNING : Theme.ACCENT;
        int badgeH = Math.round(UiFont.SMALL.capHeight()) + m.dp(4);
        int badgeW = UiFont.SMALL.width(textRenderer, label) + m.dp(8);
        int badgeX = right - badgeW;
        Theme.border(context, badgeX, top, badgeW, badgeH, m.radius(3), Theme.alpha(color, 170));
        UiFont.SMALL.drawBaseline(context, textRenderer, label, badgeX + m.dp(4),
                top + (badgeH + UiFont.SMALL.capHeight()) / 2f, color);
    }

    private static String profilesWord(int count) {
        int mod100 = count % 100;
        int mod10 = count % 10;
        if (mod10 == 1 && mod100 != 11) {
            return count + " профиль";
        }
        if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) {
            return count + " профиля";
        }
        return count + " профилей";
    }

    private static String profileDate(long modifiedAt) {
        if (modifiedAt <= 0L) {
            return "";
        }
        return PROFILE_DATE.format(Instant.ofEpochMilli(modifiedAt).atZone(ZoneId.systemDefault()));
    }

    private static String keyLabel(int key) {
        return switch (key) {
            case GLFW.GLFW_KEY_RIGHT_BRACKET -> "]";
            case GLFW.GLFW_KEY_LEFT_BRACKET -> "[";
            case GLFW.GLFW_KEY_UNKNOWN -> "—";
            default -> GLFW.glfwGetKeyName(key, 0) == null ? "?" : GLFW.glfwGetKeyName(key, 0).toUpperCase(Locale.ROOT);
        };
    }

    /** Dashed last card of a section; the only element with a dashed border in the GUI. */
    private Rect drawProfileCreateCard(DrawContext context, int cardX, int cardY, int cardW,
                                       int cardH, boolean hovered, float hoverValue) {
        Rect rect = new Rect(cardX, cardY, cardW, cardH);
        Theme.rounded(context, cardX, cardY, cardW, cardH, m.radius(4), PROFILE_CARD_FILL);
        if (hoverValue > 0.01f) {
            Theme.rounded(context, cardX + 1, cardY + 1, cardW - 2, cardH - 2,
                    m.radius(3), Theme.alpha(Theme.ACCENT, Math.round(18f * hoverValue)));
        }
        drawDashedBorder(context, cardX, cardY, cardW, cardH,
                hovered ? Theme.ACCENT : Theme.alpha(Theme.TEXT_DIM, 170));
        String label = UiFont.TAB_BOLD.trim(textRenderer, "+ Новый", cardW - m.dp(16));
        UiFont.TAB_BOLD.drawCenteredBaseline(context, textRenderer, label,
                cardX + cardW / 2, cardY + cardH / 2f + UiFont.TAB_BOLD.capHeight() / 2f,
                hovered ? Theme.ACCENT : Theme.TEXT);
        return rect;
    }

    /** 1px dashed rectangle: equal dash/gap steps along all four edges. */
    private void drawDashedBorder(DrawContext context, int x, int y, int width, int height,
                                  int color) {
        int dash = Math.max(2, m.dp(3));
        int step = dash + Math.max(2, m.dp(3));
        for (int offset = 0; offset < width; offset += step) {
            int length = Math.min(dash, width - offset);
            context.fill(x + offset, y, x + offset + length, y + 1, color);
            context.fill(x + offset, y + height - 1, x + offset + length, y + height, color);
        }
        for (int offset = 0; offset < height; offset += step) {
            int length = Math.min(dash, height - offset);
            context.fill(x, y + offset, x + 1, y + offset + length, color);
            context.fill(x + width - 1, y + offset, x + width, y + offset + length, color);
        }
    }

    /**
     * Left click on a section's "+ Новый": create a profile of that section's kind
     * holding the module defaults (everything of the kind off, settings at their
     * defaults) instead of copying the live state, and apply it right away.
     */
    private void createProfileCard(ProfileService profiles, ProfileService.Kind kind) {
        showToast(profiles.createEmptyProfile(profiles.nextProfileName(), kind));
        Theme.uiSound();
    }

    private Rect profileCardRect(String name) {
        for (ProfileCard card : profileCards) {
            if (card.name().equals(name)) {
                return card.rect();
            }
        }
        return null;
    }

    private void openProfileMenu(String name, double mouseX, double mouseY) {
        profileMenuTarget = name;
        profileMenuX = (int) mouseX;
        profileMenuY = (int) mouseY;
        profileMenuOpen = true;
        profileDeleteArmed = null;
    }

    private void activateProfileMenuItem(int index) {
        String target = profileMenuTarget;
        if (target == null) {
            profileMenuOpen = false;
            profileDeleteArmed = null;
            return;
        }
        ProfileService profiles = ProfileService.INSTANCE;
        if (profiles == null) {
            profileMenuOpen = false;
            profileMenuTarget = null;
            return;
        }
        switch (index) {
            case 0 -> {
                closeProfileMenu();
                beginProfileRename(target);
            }
            case 1 -> {
                closeProfileMenu();
                showToast(profiles.saveCurrent(target));
                Theme.uiSound();
            }
            case 2 -> {
                closeProfileMenu();
                profileViewName = target;
                profileViewScroll = 0;
                profileViewMaxScroll = 0;
                Theme.uiSound();
            }
            case 3 -> {
                if (target.equals(profileDeleteArmed)) {
                    // Second click on the same card's "Удалить" is the confirmation.
                    showToast(profiles.deleteProfile(target));
                    if (target.equals(profileRenaming)) {
                        cancelProfileRename();
                    }
                    profileViewName = null;
                    closeProfileMenu();
                    Theme.uiSound();
                } else {
                    // Arm the entry and keep the menu open for the confirming click.
                    profileDeleteArmed = target;
                    Theme.uiSound();
                }
            }
            default -> closeProfileMenu();
        }
    }

    private void closeProfileMenu() {
        profileMenuOpen = false;
        profileMenuTarget = null;
        profileDeleteArmed = null;
    }

    /** Right-click menu next to the card: rename, overwrite, preview, delete. */
    private void drawProfileMenu(DrawContext context, int mouseX, int mouseY) {
        if (!profileMenuOpen || profileMenuTarget == null) {
            return;
        }
        boolean armed = profileMenuTarget.equals(profileDeleteArmed);
        List<String> items = List.of("Переименовать", "Сохранить текущее", "Просмотр",
                armed ? "Удалить? Ещё раз" : "Удалить");
        int itemH = m.dp(20);
        int pad = m.dp(4);
        int width = m.dp(120);
        for (String item : items) {
            width = Math.max(width, UiFont.SMALL.width(textRenderer, item) + m.dp(24));
        }
        int boxH = items.size() * itemH + pad * 2;
        int x = GuiMetrics.clamp(profileMenuX, wx + m.dp(8), wx + ww - m.dp(8) - width);
        int y = GuiMetrics.clamp(profileMenuY, wy + titleH + tabsH,
                statusY - m.dp(8) - boxH);
        Theme.panel(context, x, y, width, boxH, m.radius(Theme.RADIUS - 2), Theme.SURFACE_ALT);
        int itemY = y + pad;
        for (int index = 0; index < items.size(); index++) {
            String item = items.get(index);
            boolean hovered = inside(mouseX, mouseY, x + pad, itemY, width - pad * 2, itemH);
            if (hovered) {
                Theme.rounded(context, x + pad, itemY, width - pad * 2, itemH,
                        m.radius(2), Theme.alpha(index == 3 ? Theme.DANGER : Theme.ACCENT, 30));
            }
            int color = index == 3 ? Theme.DANGER : hovered ? Theme.ACCENT : Theme.TEXT;
            UiFont.SMALL.draw(context, textRenderer, item, x + m.dp(10), itemY + m.dp(6), color);
            int picked = index;
            hits.add(new Hit(new Rect(x + pad, itemY, width - pad * 2, itemH),
                    () -> activateProfileMenuItem(picked)));
            itemY += itemH;
        }
    }

    private void beginProfileRename(String name) {
        profileRenaming = name;
        profileRenameBuffer.setLength(0);
        profileRenameBuffer.append(name);
        profileRenameReplaceAll = true;
        profileViewName = null;
        profileDeleteArmed = null;
        Theme.uiSound();
    }

    private void commitProfileRename() {
        String from = profileRenaming;
        profileRenaming = null;
        profileRenameReplaceAll = false;
        String to = profileRenameBuffer.toString().trim();
        profileRenameBuffer.setLength(0);
        if (from == null || to.isEmpty() || to.equalsIgnoreCase(from)) {
            return;
        }
        ProfileService profiles = ProfileService.INSTANCE;
        if (profiles == null) {
            return;
        }
        showToast(profiles.renameProfile(from, to));
        if (profileViewName != null && profileViewName.equalsIgnoreCase(from)) {
            profileViewName = null;
        }
        Theme.uiSound();
    }

    private void cancelProfileRename() {
        profileRenaming = null;
        profileRenameReplaceAll = false;
        profileRenameBuffer.setLength(0);
        Theme.uiSound();
    }

    /** Inline keyboard editor anchored under the card being renamed. */
    private void drawProfileRename(DrawContext context, int mouseX, int mouseY) {
        if (profileRenaming == null) {
            return;
        }
        int boxW = m.dp(220);
        int boxH = m.dp(66);
        Rect card = profileCardRect(profileRenaming);
        int x = card == null ? wx + (ww - boxW) / 2 : card.x() + card.w() / 2 - boxW / 2;
        int y = card == null ? wy + wh / 3 : card.y() + card.h() + m.dp(6);
        x = GuiMetrics.clamp(x, wx + m.dp(10), wx + ww - m.dp(10) - boxW);
        y = GuiMetrics.clamp(y, wy + titleH + tabsH + m.dp(4), statusY - m.dp(8) - boxH);
        profileRenameRect = new Rect(x, y, boxW, boxH);
        Theme.panel(context, x, y, boxW, boxH, m.radius(Theme.RADIUS - 2), Theme.SURFACE_ALT);
        int pad = m.dp(7);
        UiFont.SMALL_BOLD.drawBaselineTracked(context, textRenderer, "ИМЯ ПРОФИЛЯ",
                x + pad, y + pad + Math.round(UiFont.SMALL_BOLD.capHeight()), Theme.TEXT_DIM, 1);
        int fieldY = y + m.dp(24);
        int fieldH = m.dp(20);
        int fieldW = boxW - pad * 2;
        Theme.rounded(context, x + pad, fieldY, fieldW, fieldH, m.radius(3), Theme.SURFACE);
        Theme.border(context, x + pad, fieldY, fieldW, fieldH, m.radius(3), Theme.ACCENT);
        String shown = profileRenameBuffer.isEmpty() ? "новое имя" : profileRenameBuffer.toString();
        int textX = x + pad + m.dp(6);
        int fieldBaseline = UiFont.SMALL.baselineInBox(fieldY, fieldH);
        String visible = UiFont.SMALL.tail(textRenderer, shown,
                Math.max(m.dp(12), fieldW - m.dp(12)));
        UiFont.SMALL.drawBaseline(context, textRenderer, visible, textX, fieldBaseline,
                profileRenameBuffer.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT);
        if ((System.currentTimeMillis() / 500) % 2 == 0) {
            int caretX = Math.min(textX + UiFont.SMALL.width(textRenderer, visible) + 1,
                    x + pad + fieldW - m.dp(3));
            context.fill(caretX, fieldY + m.dp(4), caretX + 1, fieldY + fieldH - m.dp(4), Theme.ACCENT);
        }
        UiFont.SMALL.drawBaseline(context, textRenderer,
                UiFont.SMALL.trim(textRenderer, "Enter — сохранить · Esc — отмена", fieldW),
                x + pad, y + boxH - m.dp(6), Theme.TEXT_DIM);
    }

    /** Read-only popover: only the enabled modules of the snapshot, with key settings. */
    private static Integer profileOffset(ProfileService.ProfileModule entry, String key) {
        for (var setting : entry.settings()) if (setting.label().equals(key)) {
            try { return Math.round(Float.parseFloat(setting.value())); }
            catch (NumberFormatException ignored) { return null; }
        }
        return null;
    }

    private void drawProfileView(DrawContext context, int mouseX, int mouseY) {
        if (profileViewName == null) {
            return;
        }
        ProfileService profiles = ProfileService.INSTANCE;
        if (profiles == null || CheatClient.CONFIG == null) {
            profileViewName = null;
            return;
        }
        ProfileService.ProfileDetail detail = profiles.detailOf(profileViewName);
        boolean hud = profileCards.stream().anyMatch(card -> card.name().equals(profileViewName)
                && card.kind() == ProfileService.Kind.HUD);
        int width = Math.min(m.dp(340), Math.max(m.dp(220), contentW - 2 * contentPad));
        int height = Math.min(m.dp(340), Math.max(m.dp(120), listBottom - contentY - 2 * m.pad));
        // The preview is a popover centred in the work area (between sidebar and
        // the status bar), not attached to the old module side panel.
        int x = contentX + Math.max(0, (contentW - width) / 2);
        int y = contentY + Math.max(0, (contentH - height) / 2);
        x = GuiMetrics.clamp(x, wx + m.dp(8), wx + ww - m.dp(8) - width);
        y = GuiMetrics.clamp(y, contentY + m.dp(4), statusY - m.dp(8) - height);
        profileViewRect = new Rect(x, y, width, height);
        Theme.panel(context, x, y, width, height, m.radius(Theme.RADIUS - 2), Theme.SURFACE_ALT);

        int pad = m.dp(10);
        int headerBaseline = y + pad + Math.round(UiFont.TAB_BOLD.capHeight());
        int closeSize = m.dp(14);
        int closeX = x + width - pad - closeSize;
        int closeY = y + pad - m.dp(3);
        UiFont.TAB_BOLD.drawBaseline(context, textRenderer,
                UiFont.TAB_BOLD.trim(textRenderer, profileViewName,
                        width - pad * 2 - closeSize - m.dp(8)),
                x + pad, headerBaseline, Theme.ACCENT);
        boolean closeHovered = inside(mouseX, mouseY, closeX, closeY, closeSize, closeSize);
        UiFont.BODY.drawCenteredY(context, textRenderer, "×", closeX + closeSize / 2,
                closeY + closeSize / 2, closeHovered ? Theme.TEXT : Theme.TEXT_DIM);
        hits.add(new Hit(new Rect(closeX, closeY, closeSize, closeSize), () -> {
            profileViewName = null;
            Theme.uiSound();
        }));
        int subtitleBaseline = headerBaseline + m.dp(3) + Math.round(UiFont.SMALL.capHeight());
        UiFont.SMALL.drawBaseline(context, textRenderer,
                hud ? "HUD · активных элементов " + detail.enabledModules() : "Включено " + ProfileService.modulesLabel(detail.enabledModules()),
                x + pad, subtitleBaseline, Theme.TEXT_DIM);
        int dividerY = subtitleBaseline + m.dp(4);
        context.fill(x + pad, dividerY, x + width - pad, dividerY + 1, Theme.BORDER);

        int contentTop = dividerY + m.dp(7);
        if (hud && !detail.modules().isEmpty()) {
            int mapW = width - 2*pad, mapH = m.dp(84);
            Theme.rounded(context, x+pad, contentTop, mapW, mapH, m.radius(4), Theme.BACKGROUND);
            context.fill(x+width/2, contentTop, x+width/2+1, contentTop+mapH, Theme.BORDER);
            context.fill(x+pad, contentTop+mapH/2, x+pad+mapW, contentTop+mapH/2+1, Theme.BORDER);
            for (var entry : detail.modules()) {
                Integer dx = profileOffset(entry, "Offset X"), dy = profileOffset(entry, "Offset Y");
                if (dx == null || dy == null) continue;
                HudAnchor point = null;
                for (var setting : entry.settings()) if (setting.label().equals(HudAnchor.SETTING))
                    point = HudAnchor.fromLabel(setting.value());
                if (point == null && entry.name().equals("MediaPlayer")) {
                    Integer scale = profileOffset(entry, "Scale");
                    dx = HudAnchor.legacyMediaX(dx);
                    dy = HudAnchor.legacyMediaY(dy, scale == null ? 75 : scale);
                }
                if (point == null && entry.name().equals("TargetHUD"))
                    dy += com.he.cheatclient.module.extras.TargetHUD.CENTER_OFFSET_Y;
                if (point == null && entry.name().equals("HudStats")) dx -= 60;
                // Plot the saved anchor, not an assumed center-relative top-left.
                float ax = point == null ? 0.5f : point.column() / 2f;
                float ay = point == null ? 0.5f : point.row() / 2f;
                int px = Math.clamp(Math.round(mapW*(ax+dx/(float)this.width)), 3, mapW-4);
                int py = Math.clamp(Math.round(mapH*(ay+dy/(float)this.height)), 3, mapH-4);
                Theme.circle(context, x+pad+px, contentTop+py, Math.max(1,m.dp(2)), Theme.ACCENT);
            }
            contentTop += mapH + m.dp(7);
        }
        int contentBottom = y + height - pad;
        int viewH = Math.max(0, contentBottom - contentTop);
        int lineH = Math.round(UiFont.SMALL.lineHeight()) + m.dp(2);
        int nameH = Math.round(UiFont.TAB_BOLD.capHeight()) + m.dp(5);
        int blockGap = m.dp(6);
        int total = 0;
        for (ProfileService.ProfileModule module : detail.modules()) {
            total += nameH + module.settings().size() * lineH + blockGap;
        }
        profileViewMaxScroll = Math.max(0, total - viewH);
        profileViewScroll = GuiMetrics.clamp(profileViewScroll, 0, profileViewMaxScroll);
        if (profileViewMaxScroll > 0) {
            int trackH = contentBottom - contentTop;
            int barH = Math.max(m.dp(14), Math.round(trackH
                    * (trackH / (float) (trackH + profileViewMaxScroll))));
            int travel = Math.max(0, trackH - barH);
            int barY = contentTop + Math.round(travel
                    * (profileViewScroll / (float) Math.max(1, profileViewMaxScroll)));
            int barX = x + width - m.dp(4);
            Theme.rounded(context, barX, contentTop, m.dp(2), trackH, m.radius(1),
                    Theme.alpha(Theme.BORDER, 120));
            Theme.rounded(context, barX, barY, m.dp(2), barH, m.radius(1),
                    Theme.alpha(Theme.ACCENT, 150));
        }

        context.enableScissor(x + 1, contentTop, x + width - 1, contentBottom);
        if (detail.modules().isEmpty()) {
            UiFont.SMALL.drawBaseline(context, textRenderer, hud ? "Нет активных виджетов" : "Нет включённых модулей",
                    x + pad, contentTop + Math.round(UiFont.SMALL.capHeight()), Theme.TEXT_DIM);
        }
        int cursor = contentTop - profileViewScroll;
        for (ProfileService.ProfileModule module : detail.modules()) {
            UiFont.TAB_BOLD.drawBaseline(context, textRenderer,
                    UiFont.TAB_BOLD.trim(textRenderer, hud ? module.name().replace("Widget", "") : module.name(), width - pad * 2 - m.dp(10)),
                    x + pad, cursor + Math.round(UiFont.TAB_BOLD.capHeight()), Theme.TEXT);
            cursor += nameH;
            for (ProfileService.ProfileSetting setting : module.settings()) {
                int baseline = cursor + Math.round(UiFont.SMALL.capHeight());
                int valueRight = x + width - pad;
                int labelX = x + pad + m.dp(10);
                int labelMax = Math.max(m.dp(24),
                        (int) ((valueRight - labelX) * 0.44f));
                String caption = hud ? switch (setting.label()) {
                    case "Offset X" -> "Смещение X";
                    case "Offset Y" -> "Смещение Y";
                    case "HUD Anchor" -> "Привязка";
                    case "Layout" -> "Оформление";
                    case "Scale", "Panel Zoom", "Widget Scale" -> "Масштаб";
                    default -> setting.label();
                } : setting.label();
                String label = UiFont.SMALL.trim(textRenderer, caption, labelMax);
                UiFont.SMALL.drawBaseline(context, textRenderer, label, labelX, baseline,
                        Theme.TEXT_DIM);
                int valueMax = Math.max(m.dp(16), valueRight
                        - (labelX + UiFont.SMALL.width(textRenderer, label) + m.dp(6)));
                UiFont.SMALL.drawRightBaseline(context, textRenderer,
                        UiFont.SMALL.trim(textRenderer, setting.value(), valueMax),
                        valueRight, baseline, Theme.TEXT);
                cursor += lineH;
            }
            cursor += blockGap;
        }
        context.disableScissor();
    }

    private void drawProfileOverlays(DrawContext context, int mouseX, int mouseY) {
        if (tab != Tab.CONFIGS) {
            resetProfileOverlays();
            return;
        }
        if (profileMenuOpen || profileRenaming != null || profileViewName != null)
            context.fill(wx + 1, wy + 1, wx + ww - 1, wy + wh - 1, 0x66000000);
        drawProfileView(context, mouseX, mouseY);
        drawProfileMenu(context, mouseX, mouseY);
        drawProfileRename(context, mouseX, mouseY);
    }

    private void resetProfileOverlays() {
        profileMenuOpen = false;
        profileMenuTarget = null;
        profileDeleteArmed = null;
        profileRenaming = null;
        profileRenameReplaceAll = false;
        profileRenameBuffer.setLength(0);
        profileViewName = null;
        profileViewScroll = 0;
        profileViewMaxScroll = 0;
        profileCards.clear();
        profileCreateCards.clear();
    }

    /** Configs page hit test: left applies, right opens the menu; "+ Новый" only creates. */
    private boolean profilePageClick(Click click) {
        if (tab != Tab.CONFIGS) {
            return false;
        }
        ProfileService profiles = ProfileService.INSTANCE;
        if (profiles == null) {
            return false;
        }
        double mouseX = click.x();
        double mouseY = click.y();
        if (!inside(mouseX, mouseY, contentX, profileGridClipTop, contentW,
                profileGridClipBottom - profileGridClipTop)) {
            return false;
        }
        // Each section owns a dashed "+ Новый" card; it creates a profile of that
        // section's kind (combat: every non-HUD module off, HUD: every widget off).
        for (ProfileCreateCard create : profileCreateCards) {
            Rect rect = create.rect();
            if (!inside(mouseX, mouseY, rect.x(), rect.y(), rect.w(), rect.h())) {
                continue;
            }
            // "+ Новый" has no context menu: only a left click, and it creates an
            // empty profile of the section's kind at once.
            if (click.button() == 0) {
                createProfileCard(profiles, create.kind());
            }
            return true;
        }
        for (ProfileCard card : profileCards) {
            Rect rect = card.rect();
            if (!inside(mouseX, mouseY, rect.x(), rect.y(), rect.w(), rect.h())) {
                continue;
            }
            if (click.button() == 1) {
                openProfileMenu(card.name(), mouseX, mouseY);
                Theme.uiSound();
            } else if (click.button() == 0) {
                showToast(profiles.applyProfile(card.name()));
                Theme.uiSound();
            }
            return true;
        }
        return false;
    }

    private void drawModules(DrawContext context, int mouseX, int mouseY) {
        List<Module> modules = filteredModules();
        String section = searchText.isEmpty() ? (favoritesOnly ? "ИЗБРАННОЕ" : category.label.toUpperCase(Locale.ROOT)) : "ПОИСК";
        String count = searchText.isEmpty() ? moduleCount(modules.size()) : modules.size() + " найдено";
        drawSection(context, section, count);

        shown.clear();
        shown.addAll(modules);
        int panelW = Math.min(m.dp(360), Math.max(m.dp(240), Math.round(contentW * 0.42f)));
        int panelX = contentX + contentW - contentPad - panelW;
        int listH0 = listBottom - listTop;
        int cardX = contentX + contentPad;
        int cardW = Math.max(80, contentW - 2 * contentPad - panelW - m.dp(8));
        int gap = m.dp(3);
        int total = 0;
        for (Module module : modules) {
            ModuleCard card = card(module);
            card.layoutCollapsed(m, 0, 0, cardW);
            total += card.height() + gap;
        }
        int listH = listBottom - listTop;
        maxScroll = Math.max(0, total - gap - listH);
        scroll = GuiMetrics.clamp(scroll, 0, maxScroll);
        scrollPx = smoothScroll();

        if (modules.isEmpty() && favoritesOnly && searchText.isEmpty()) {
            UiFont.BODY.draw(context, textRenderer, "Нажми звезду рядом с модулем", cardX, listTop, Theme.TEXT_DIM);
        }
        int y = listTop - scrollPx;
        context.enableScissor(contentX + 1, listTop, wx + ww - 1, listBottom);
        for (Module module : modules) {
            ModuleCard card = card(module);
            card.favorite = favorites.contains(module.name);
            card.query = searchText.strip().toLowerCase(Locale.ROOT);
            card.layoutCollapsed(m, cardX, y, cardW);
            card.render(context, mouseX, mouseY, textRenderer, false);
            y += card.height() + gap;
        }
        context.disableScissor();

        drawSidePanel(context, mouseX, mouseY, modules, panelX, listTop, panelW, listH0);

        if (modules.isEmpty()) {
            int emptyCenter = listTop + Math.max(m.dp(20), listH / 3)
                    + Math.round(UiFont.BODY.capHeight() / 2f);
            UiFont.BODY.drawCenteredY(context, textRenderer, "Ничего не найдено",
                    contentX + contentW / 2, emptyCenter, Theme.TEXT_DIM);
            UiFont.SMALL.drawCenteredY(context, textRenderer, "Попробуй другое название или описание",
                    contentX + contentW / 2, emptyCenter + m.dp(14), Theme.TEXT_DIM);
        }
        drawScrollbar(context);
        updateDescriptionTip(context, mouseX, mouseY, modules);
    }

    private void updateDescriptionTip(DrawContext context, int mouseX, int mouseY, List<Module> modules) {
        ModuleCard.DescTip found = null;
        if (mouseY >= listTop && mouseY < listBottom) {
            for (Module module : modules) {
                ModuleCard.DescTip tip = card(module).descriptionTip();
                if (tip != null && tip.y() + tip.lineH() > listTop) {
                    found = tip;
                    break;
                }
            }
        }
        if (found != null) {
            String key = found.title() + '\u0000' + found.text();
            if (!key.equals(tipHoverKey)) {
                tipHoverKey = key;
                tipHoverAt = System.currentTimeMillis();
            }
        } else {
            tipHoverKey = "";
        }
        boolean show = found != null && System.currentTimeMillis() - tipHoverAt >= 200;
        if (show) {
            lastTooltip = found;
        }
        tooltipAnim.target(show ? 1f : 0f);
        float alpha = tooltipAnim.value();
        if (lastTooltip == null) {
            return;
        }
        if (alpha <= 0.01f) {
            lastTooltip = null;
            return;
        }
        drawDescriptionTip(context, lastTooltip, alpha);
    }

    private void resetTooltip() {
        lastTooltip = null;
        tipHoverKey = "";
        tipHoverAt = 0;
        tooltipAnim.snap(0f);
    }

    private void drawDescriptionTip(DrawContext context, ModuleCard.DescTip tip, float alpha) {
        int pad = m.dp(9);
        int accentW = Math.max(1, m.dp(2));
        int accentGap = m.dp(8);
        int maxBoxW = Math.min(m.dp(380), ww - 2 * m.dp(24));
        int textMax = Math.max(m.dp(80), maxBoxW - pad * 2 - accentW - accentGap);
        List<String> lines = wrapDescription(tip.text(), textMax);

        int lineH = Math.max(m.dp(10), Math.round(UiFont.BODY.lineHeight()));
        int titleCap = Math.round(UiFont.TAB_BOLD.capHeight());
        int titleH = titleCap + m.dp(2);
        int titleGap = m.dp(5);
        int bodyW = 0;
        for (String line : lines) {
            bodyW = Math.max(bodyW, UiFont.BODY.width(textRenderer, line));
        }
        int titleW = UiFont.TAB_BOLD.width(textRenderer, tip.title());
        int tagW = UiFont.SMALL.width(textRenderer, tip.tag());
        int contentW = Math.max(bodyW, titleW + m.dp(12) + tagW);
        int boxW = Math.min(maxBoxW, contentW + pad * 2 + accentW + accentGap);
        int boxH = pad * 2 + titleH + titleGap + lines.size() * lineH;

        int boxX = GuiMetrics.clamp(tip.x(), wx + m.dp(10), wx + ww - m.dp(10) - boxW);
        int gapY = m.dp(6);
        int boxY = tip.y() + tip.lineH() + gapY;
        if (boxY + boxH > statusY - m.dp(6)) {
            boxY = tip.cardTop() - boxH - gapY;
        }
        boxY = GuiMetrics.clamp(boxY, wy + titleH + tabsH + m.dp(4),
                statusY - m.dp(6) - boxH);

        int radius = m.radius(Theme.RADIUS - 1);
        int fill = 0xFF000000 | (Theme.SURFACE_ALT & 0xFFFFFF);
        int border = Theme.mix(Theme.BORDER, Theme.ACCENT, 0.16f);
        Theme.rounded(context, boxX - 2, boxY + 3, boxW + 4, boxH + 4, radius + 2,
                Theme.alpha(0xFF000000, Math.round(0x26 * alpha)));
        Theme.rounded(context, boxX - 1, boxY + 1, boxW + 2, boxH + 2, radius + 1,
                Theme.alpha(0xFF000000, Math.round(0x3A * alpha)));
        Theme.rounded(context, boxX, boxY, boxW, boxH, radius,
                Theme.alpha(border, Math.round(255f * alpha)));
        Theme.rounded(context, boxX + 1, boxY + 1, boxW - 2, boxH - 2,
                Math.max(0, radius - 1), Theme.alpha(fill, Math.round(252f * alpha)));
        Theme.gradient(context, boxX + m.dp(6), boxY + pad, accentW, boxH - pad * 2,
                m.radius(1), Theme.ACCENT, Math.round(235f * alpha),
                Math.round(50f * alpha), false);

        int textX = boxX + pad + accentW + accentGap;
        int titleBaseline = boxY + pad + titleCap;
        UiFont.TAB_BOLD.drawBaseline(context, textRenderer, tip.title(), textX, titleBaseline,
                Theme.alpha(Theme.TEXT, Math.round(255f * alpha)));
        UiFont.SMALL.drawRightBaseline(context, textRenderer, tip.tag(), boxX + boxW - pad,
                titleBaseline, Theme.alpha(Theme.TEXT_DIM, Math.round(210f * alpha)));

        int bodyTop = boxY + pad + titleH + titleGap;
        int bodyColor = 0xFF000000 | (Theme.mix(Theme.TEXT, Theme.TEXT_DIM, 0.35f) & 0xFFFFFF);
        for (int i = 0; i < lines.size(); i++) {
            UiFont.BODY.drawBaseline(context, textRenderer, lines.get(i), textX,
                    bodyTop + i * lineH + Math.round(UiFont.BODY.capHeight()),
                    Theme.alpha(bodyColor, Math.round(245f * alpha)));
        }
    }

    private List<String> wrapDescription(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (word.isEmpty()) {
                continue;
            }
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && UiFont.BODY.width(textRenderer, candidate) > maxWidth) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return lines;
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
        drawSection(context, "HUD", "элементы экрана");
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
        card.layoutCollapsed(m, 0, 0, cardW);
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
        updateDescriptionTip(context, mouseX, mouseY, List.of(hud));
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

        if (!toast.isEmpty() && System.currentTimeMillis() - toastAt <= 7000) return;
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

    private void showToast(String message) {
        toast = message == null ? "" : message;
        toastAt = System.currentTimeMillis();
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
        int slide = Math.round((1f - in) * m.dp(3));
        String text = UiFont.BODY.trim(textRenderer, toast, Math.max(m.dp(120), ww * 2 / 3));
        int textW = UiFont.BODY.width(textRenderer, text);
        int boxW = textW + m.dp(16);
        int boxH = m.dp(16);
        int boxY = statusY + (wy + wh - statusY - boxH) / 2 + slide;
        int boxX = contentX + (contentW - boxW) / 2;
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

    private static boolean clickGuiListed(Module module) {
        return module instanceof com.he.cheatclient.module.extras.Nametags || !ModuleManager.isHudElement(module);
    }

    private static List<Module> clickGuiCategory(Category category) {
        return CheatClient.MODULES.all().stream()
                .filter(module -> module.category == category && clickGuiListed(module)).toList();
    }

    private List<Module> filteredModules() {
        String query = searchText.toLowerCase(Locale.ROOT).trim();
        if (query.isEmpty()) {
            if (favoritesOnly) return CheatClient.MODULES.all().stream()
                    .filter(module -> favorites.contains(module.name) && clickGuiListed(module)).toList();
            // Nametags also has a module settings entry for the shared overhead inspector.
            return clickGuiCategory(category);
        }
        List<Module> result = new ArrayList<>();
        for (Module module : CheatClient.MODULES.all()) {
            if (!clickGuiListed(module)) {
                continue;
            }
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
        // The rename field is modal: Enter saves, Esc cancels, clicks are swallowed
        // so the card grid underneath cannot apply a profile by accident.
        if (profileRenaming != null) {
            return true;
        }
        // The HUD editor button sits in the titlebar, so it has to answer first. The
        // live media pill is drawn under the GUI and its hit rectangle can cover this
        // part of the titlebar on scaled-down windows (high GUI scale): a media-first
        // check returned true for that hidden pill and the HUD button never opened.
        int hudBtnX = searchRect.x() + searchRect.w() + m.dp(6);
        if (mouseX >= hudBtnX && mouseX < hudBtnX + m.dp(38)
                && mouseY >= searchRect.y() && mouseY < searchRect.y() + searchRect.h()) {
            HudEditor.setOpen(false);
            client.setScreen(new HudEditScreen(this));
            return true;
        }
        // The media player is not shown over the ClickGUI, so its panel must not claim
        // any click here either: every click belongs to the GUI elements below.
        if (HudEditor.click(mouseX, mouseY)) {
            return true;
        }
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
        // A click that missed every menu item closes the profile menu and is
        // consumed, so it can never leak through to the card grid and apply a profile.
        boolean hadMenu = profileMenuOpen;
        profileMenuOpen = false;
        profileMenuTarget = null;
        profileDeleteArmed = null;
        if (hadMenu && click.button() != 1) {
            return true;
        }
        if (profileViewName != null) {
            // The preview popover owns clicks inside it; a click outside closes it.
            if (!inside(mouseX, mouseY, profileViewRect.x(), profileViewRect.y(),
                    profileViewRect.w(), profileViewRect.h())) {
                profileViewName = null;
            }
            return true;
        }
        if (tab == Tab.CONFIGS) {
            if (profilePageClick(click)) {
                return true;
            }
            return super.mouseClicked(click, doubled)
                    || inside(mouseX, mouseY, wx, wy, ww, wh);
        }
        if (tab == Tab.MODULES) {
            if (inside(mouseX, mouseY, panelRect.x(), panelRect.y(), panelRect.w(), panelRect.h())
                    && panelModule != null
                    && card(panelModule).clickRows(mouseX, mouseY, click.button())) {
                return true;
            }
            for (int i = shown.size() - 1; i >= 0; i--) {
                if (click.button() == 0 && mouseY >= listTop && mouseY < listBottom
                        && card(shown.get(i)).starHit(mouseX, mouseY)) {
                    star(shown.get(i));
                    return true;
                }
                if (mouseY >= listTop && mouseY < listBottom
                        && card(shown.get(i)).mouseClicked(mouseX, mouseY, click.button())) {
                    // Settings live in one shared panel, so opening a second module has
                    // to close the first — otherwise the panel keeps showing the old one.
                    if (click.button() == 1) {
                        Module opened = shown.get(i);
                        for (Module module : shown) {
                            if (module != opened) {
                                card(module).collapse();
                            }
                        }
                        panelScroll = 0f;
                    }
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
        HudEditor.release();
        for (ModuleCard card : cards.values()) {
            card.mouseReleased();
        }
        if (panelModule != null) {
            card(panelModule).releaseRows();
        }
        if (hudCard != null) {
            hudCard.mouseReleased();
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (HudEditor.drag(click.x(), click.y())) {
            return true;
        }
        if (inside(click.x(), click.y(), panelRect.x(), panelRect.y(), panelRect.w(), panelRect.h())
                && panelModule != null && card(panelModule).dragRows(click.x(), click.y())) {
            return true;
        }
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
        // Wheel over the profile preview scrolls its module list.
        if (profileViewName != null
                && inside(mouseX, mouseY, profileViewRect.x(), profileViewRect.y(),
                        profileViewRect.w(), profileViewRect.h())
                && profileViewMaxScroll > 0.5f) {
            profileViewScroll = GuiMetrics.clamp(profileViewScroll
                            - (int) Math.round(verticalAmount * Math.max(m.dp(18), m.rowH * 2)),
                    0, profileViewMaxScroll);
            return true;
        }
        // Wheel over the side panel scrolls its settings, not the module list.
        if (tab == Tab.MODULES
                && inside(mouseX, mouseY, panelRect.x(), panelRect.y(), panelRect.w(), panelRect.h())
                && panelMaxScroll > 0.5f) {
            panelScroll = Math.max(0f, Math.min(panelMaxScroll, panelScroll - (float) verticalAmount * Math.max(m.dp(18), m.rowH * 2)));
            return true;
        }
        if (mouseX < contentX || mouseX >= wx + ww || mouseY < listTop || mouseY >= listBottom) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        // Wheel always scrolls the list. Sliders are click/drag only, so hovering
        // a label can never nudge a setting by accident.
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
        if (profileRenaming != null) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitProfileRename();
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                cancelProfileRename();
            } else if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (profileRenameReplaceAll) {
                    profileRenameBuffer.setLength(0);
                } else if (profileRenameBuffer.length() > 0) {
                    profileRenameBuffer.setLength(profileRenameBuffer.length() - 1);
                }
                profileRenameReplaceAll = false;
            }
            return true;
        }
        if (profileViewName != null && key == GLFW.GLFW_KEY_ESCAPE) {
            profileViewName = null;
            return true;
        }
        if (profileMenuOpen && key == GLFW.GLFW_KEY_ESCAPE) {
            closeProfileMenu();
            return true;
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
        if (profileRenaming != null) {
            String typed = input.asString();
            if (typed.length() == 1) {
                char typedChar = typed.charAt(0);
                // File names: letters, digits and underscore only.
                if (Character.isLetterOrDigit(typedChar) || typedChar == '_') {
                    if (profileRenameReplaceAll) {
                        profileRenameBuffer.setLength(0);
                        profileRenameReplaceAll = false;
                    }
                    if (profileRenameBuffer.length() < 32) {
                        profileRenameBuffer.append(typedChar);
                    }
                }
            }
            return true;
        }
        if (profileMenuOpen) {
            return true;
        }
        if (!searchFocused) {
            // An inline number editor in an expanded card eats the keystroke first.
            for (ModuleCard card : cards.values()) {
                if (card.charTyped(input)) {
                    return true;
                }
            }
            if (hudCard != null && hudCard.charTyped(input)) {
                return true;
            }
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
        rememberSelection();
        CheatClient.CONFIG.save();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void rememberSelection() {
        if (CheatClient.CONFIG != null) {
            CheatClient.CONFIG.setGuiSelection(tab.name(), category.name());
        }
    }

    private static Tab tabByName(String name) {
        for (Tab value : Tab.values()) {
            if (value.name().equals(name)) {
                return value;
            }
        }
        return Tab.MODULES;
    }

    private static Category categoryByName(String name) {
        for (Category value : Category.values()) {
            if (value.name().equals(name)) {
                return value;
            }
        }
        return Category.COMBAT;
    }

    private enum Tab {
        MODULES("Модули"),
        ACCOUNTS("Аккаунты"),
        CONFIGS("Конфиги"),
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