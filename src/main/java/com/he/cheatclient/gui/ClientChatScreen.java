package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.ClientChat;
import com.he.cheatclient.relay.ClientChatPresence;
import com.he.cheatclient.relay.RelayClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.he.cheatclient.gui.ClientChatFormatting.*;

/** One client-only conversation. No Minecraft chat screen, commands, or chat network calls. */
public final class ClientChatScreen extends Screen {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final String[] COLORS_RU = {
            "Чёрный", "Тёмно-синий", "Тёмно-зелёный", "Бирюзовый",
            "Тёмно-красный", "Фиолетовый", "Золотой", "Серый",
            "Тёмно-серый", "Синий", "Зелёный", "Голубой",
            "Красный", "Розовый", "Жёлтый", "Белый"};
    private static final String[] LABELS = {"?", "B", "S", "U", "I"};
    private static final String[] EFFECTS_RU = {
            "Мерцание", "Полужирный", "Зачёркнутый", "Подчёркнутый", "Курсив"};
    private static final String SHARE_LABEL = "Показывать сервер";
    private static final String SHARE_HINT = "Участники общего чата и групп увидят название,"
            + "\nадрес и значок вашего публичного сервера.";
    private static final String PUBLIC = RelayClient.PUBLIC;
    private final RelayClient relay = RelayClient.INSTANCE;
    private final ClientChatPeers peers = new ClientChatPeers();
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, String> drafts = new HashMap<>();
    private final Map<String, Anim> transitions = new HashMap<>();
    private final Anim open = new Anim(0, 150);
    private final Map<RelayClient.Line, Message> layout = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<RelayClient.Line, Message> entry) {
            return size() > 200;
        }
    };
    private record Message(String time, String author, int indent, List<Row> rows) {}
    private record Hit(int left, int top, int right, int bottom, Runnable action) {
        boolean contains(double x, double y) {
            return x >= left && x < right && y >= top && y < bottom;
        }
    }

    private GuiMetrics m;
    private TextFieldWidget field;
    private ClientChatBody body;
    private Style style = DEFAULT;
    private String room;
    private long session;
    private boolean chooseRoom;
    private String feedback = "", tooltip = "";
    private long feedbackUntil;
    private int panelX, panelY;
    private int mouseX, mouseY;
    private int roomScroll, roomMax, maxScroll, target;
    private float scroll;
    private int newCount;
    private long countUntil;
    private boolean firstView = true;
    private boolean tooSmall;

    public ClientChatScreen() {
        super(Text.literal("Чат клиента"));
        // F7 chooses the lobby. init() is also called for resizes and modal returns.
        relay.selectRoom(PUBLIC);
        room = relay.activeRoom();
        session = relay.sessionVersion();
        open.target(1);
    }

    private ClientChat module() {
        return CheatClient.MODULES == null ? null : CheatClient.MODULES.get(ClientChat.class);
    }

    @Override protected void init() {
        String draft = field == null ? "" : field.getText();
        int cursor = field == null ? 0 : field.getCursor();
        float fit = Math.min(1f, Math.min((width - 8) / 980f, (height - 8) / 600f));
        m = GuiMetrics.of(Math.min(fit, fit * Theme.uiScale));
        tooSmall = m.u * client.getWindow().getScaleFactor() < .8f;
        panelX = (width - dp(980)) / 2;
        panelY = (height - dp(600)) / 2;
        body = new ClientChatBody(textRenderer);
        hits.clear();
        layout.clear();
        ClientChat chat = module();
        style = restored(chat == null ? "" : chat.messageStyle.get());
        field = new ClientChatField(textRenderer, x(238), y(532), dp(409), dp(28), m.u,
                this::error, () -> feedbackUntil = 0);
        field.setText(draft);
        field.setCursor(cursor, false);
        addDrawableChild(field);
        setInitialFocus(field);
        syncRoom();
    }

    private int dp(int value) { return m.dp(value); }
    private int x(int value) { return panelX + dp(value); }
    private int y(int value) { return panelY + dp(value); }
    private int radius() { return m.radius(Math.max(2, Theme.RADIUS - 3)); }

    private void error(String reason) {
        feedback = reason;
        feedbackUntil = System.nanoTime() + 3_000_000_000L;
    }

    private void changeStyle(char code) {
        style = style.toggle(code);
        feedbackUntil = 0;
        ClientChat chat = module();
        if (chat != null) {
            chat.messageStyle.set(style.prefix());
            if (CheatClient.CONFIG != null) CheatClient.CONFIG.save();
        }
        setFocused(field);
    }

    String readingRoom() {
        return !tooSmall && !chooseRoom && target == 0 && scroll < .5f && room.equals(relay.activeRoom())
                && session == relay.sessionVersion() ? room : null;
    }

    private boolean syncRoom() {
        synchronized (relay) {
            return syncRoom(relay.sessionVersion(), relay.activeRoom());
        }
    }

    /** Never move a private draft (including pasted content) to another room. */
    private boolean syncRoom(long version, String selected) {
        boolean lost = session != version;
        if (!lost && selected.equals(room)) return false;
        if (lost) {
            drafts.clear();
            // The lobby is now a different destination, not a fallback for group input.
            if (!PUBLIC.equals(room) && PUBLIC.equals(selected)) chooseRoom = !relay.lastChangeWasLeave();
        } else {
            if (field.getText().isEmpty()) drafts.remove(room);
            else drafts.put(room, field.getText());
        }
        session = version;
        room = selected;
        if (!PUBLIC.equals(room)) chooseRoom = false;
        field.setText(drafts.getOrDefault(room, ""));
        layout.clear();
        transitions.clear();
        hits.clear();
        peers.dismiss();
        scroll = target = 0;
        feedbackUntil = 0;
        firstView = true;
        return true;
    }

    private void select(String id) {
        if (relay.selectRoom(id)) {
            chooseRoom = false;
            syncRoom();
            setFocused(field);
        } else error("Эта беседа уже недоступна");
    }

    private void send() {
        if (syncRoom() || chooseRoom || peers.menuOpen()) return;
        if (!allowed(field.getText())) {
            error("Не отправлено: уберите переносы и скрытые символы");
            return;
        }
        String message = wire(style, field.getText());
        if (message == null) {
            error(style.prefix().length() + field.getText().strip().length() > LIMIT
                    ? "Сократите текст: лимит 256 вместе с оформлением" : "Введите текст сообщения");
            return;
        }
        ClientChat chat = module();
        if (chat == null || !chat.isEnabled() || !chat.currentRelaySettings()
                || session != relay.sessionVersion() || !relay.sendChat(room, message)) {
            error("Не отправлено. Проверьте подключение и выбранную беседу");
            return;
        }
        drafts.remove(room);
        field.setText("");
        scroll = target = 0;
        feedbackUntil = 0;
        setFocused(field);
    }

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        // Consume unread only through the very same snapshot that we render.
        // Frames arriving afterwards remain unread, even while the screen opens.
        RelayClient.View view = client.currentScreen == this && readingRoom() != null
                ? relay.viewReading(room, session) : relay.view();
        syncRoom(view.version(), view.roomId());
        hits.clear();
        tooltip = "";
        float previousScale = UiFont.scale();
        try {
            mouseX = mx;
            mouseY = my;
            float appear = open.value();
            ctx.fill(0, 0, width, height, Theme.alpha(0, Math.round(180 * appear)));
            if (tooSmall) {
                UiFont.setScale(1f);
                UiFont.BODY.drawCenteredY(ctx, textRenderer, "Увеличьте окно", width / 2, height / 2, Theme.TEXT);
                return;
            }
            UiFont.setScale(m.u);
            panelY = (height - dp(600)) / 2 + Math.round((1 - appear) * dp(10));
            field.setY(y(532));
            Theme.panel(ctx, panelX, panelY, dp(980), dp(600), m.radius(Theme.RADIUS + 4), Theme.BACKGROUND);
            for (int line : new int[]{46, 86, 572}) ctx.fill(x(1), y(line), x(979), y(line) + 1, Theme.BORDER);
            ctx.fill(x(214), y(46), x(214) + 1, y(572), Theme.BORDER);
            ctx.fill(x(766), y(86), x(766) + 1, y(572), Theme.BORDER);
            header(ctx);
            List<RelayClient.Room> rooms = view.rooms();
            RelayClient.Room current = rooms.stream().filter(r -> r.id().equals(room)).findFirst().orElse(null);
            if (firstView) {
                newCount = current == null ? 0 : current.unread();
                countUntil = System.nanoTime() + 4_000_000_000L;
                firstView = false;
            }
            rooms(ctx, rooms, current);
            int logBottom = composer(ctx);
            log(ctx, logBottom, view.lines());
            footer(ctx);
            if (!chooseRoom) super.render(ctx, mx, my, delta);
            peers.render(ctx, textRenderer, mx, my, x(767), y(87), dp(212), dp(484), view);
            if (!tooltip.isEmpty() && !peers.menuOpen()) drawTooltip(ctx);
        } finally {
            UiFont.setScale(previousScale);
        }
    }

    private void header(DrawContext ctx) {
        Theme.rounded(ctx, x(12), y(11), dp(24), dp(24), radius(), Theme.ACCENT);
        UiFont.SMALL_BOLD.drawCenteredY(ctx, textRenderer, "cc", x(24), y(23), Theme.BACKGROUND);
        label(ctx, UiFont.TITLE_BOLD, "Чат клиента", 46, 8, 152, 17, Theme.TEXT);
        label(ctx, UiFont.HUD, "Только участники ClientChat", 46, 25, 173, 12, Theme.TEXT_DIM);
        Theme.circle(ctx, x(233), y(23), dp(3), relay.connected() ? Theme.ACCENT : Theme.DANGER);
        label(ctx, UiFont.BODY, relay.status(), 244, 11, 306, 24, Theme.TEXT_DIM);
        ClientChat chat = module();
        if (chat != null) shareToggle(ctx, chat);
        String self = relay.selfNick();
        String display = self.isBlank() ? "Вы" : "Вы  ·  " + self;
        UiFont.TAB_BOLD.drawRightBaseline(ctx, textRenderer, UiFont.TAB_BOLD.trim(textRenderer, display, dp(176)),
                x(926), UiFont.TAB_BOLD.baselineInBox(y(6), dp(18)), Theme.TEXT);
        if (chat != null) {
            String state = chat.isEnabled() ? ClientChatPresence.localStatus() : "Чат выключен";
            UiFont.SMALL.drawRightBaseline(ctx, textRenderer, UiFont.SMALL.trim(textRenderer, state, dp(176)),
                    x(926), UiFont.SMALL.baselineInBox(y(24), dp(16)), Theme.TEXT_DIM);
            if (mouseX >= x(750) && mouseX < x(928) && mouseY >= y(24) && mouseY < y(42)) tooltip = state;
        }
        button(ctx, "close", "×", 942, 11, 26, 24, false, "Закрыть чат · Esc", this::close);
    }

    private void shareToggle(DrawContext ctx, ClientChat chat) {
        final int left = 560, top = 11, w = 178, h = 24;
        boolean selected = chat.showServer.get();
        boolean hovered = hit(left, top, w, h, () -> {
            chat.setShareServer(!chat.showServer.get());
            if (CheatClient.CONFIG != null) CheatClient.CONFIG.save();
        });
        float fade = anim("share-hover", hovered, 120);
        Anim toggle = transitions.computeIfAbsent("share-active", key -> new Anim(selected ? 1f : 0f, 160));
        toggle.target(selected ? 1f : 0f);
        float active = toggle.value();
        Theme.rounded(ctx, x(left), y(top), dp(w), dp(h), radius(), Theme.SURFACE);
        Theme.border(ctx, x(left), y(top), dp(w), dp(h), radius(), Theme.mix(Theme.BORDER, Theme.ACCENT, .55f * fade));
        label(ctx, UiFont.BODY, SHARE_LABEL, left + 10, top, w - 56, h, Theme.TEXT);
        final int trackLeft = left + w - 42, trackTop = top + 4;
        int track = Theme.mix(Theme.SURFACE_ALT, Theme.ACCENT, active);
        boolean square = Theme.RADIUS <= 2;
        int trackW = dp(32), trackH = dp(17), knob = dp(11);
        int trackX = x(trackLeft), trackY = y(trackTop);
        int border = Theme.mix(Theme.BORDER, Theme.ACCENT, active);
        if (square) {
            Theme.rounded(ctx, trackX, trackY, trackW, trackH, m.radius(2), track);
            Theme.border(ctx, trackX, trackY, trackW, trackH, m.radius(2), border);
        } else {
            Theme.pillOutlined(ctx, trackX, trackY, trackW, trackH, track, border);
        }
        int knobX = trackX + dp(2) + Math.round((trackW - knob - 2 * dp(2)) * active);
        int knobY = trackY + (trackH - knob) / 2;
        int knobColor = Theme.mix(Theme.TEXT_DIM, Theme.BACKGROUND, active);
        if (square) Theme.rounded(ctx, knobX, knobY, knob, knob, m.radius(1), knobColor);
        else Theme.circle(ctx, knobX + knob / 2f, knobY + knob / 2f, knob / 2f, knobColor);
        if (hovered) tooltip = SHARE_HINT;
    }

    private void rooms(DrawContext ctx, List<RelayClient.Room> rooms, RelayClient.Room current) {
        label(ctx, UiFont.SMALL_BOLD, "БЕСЕДЫ", 18, 54, 152, 24, Theme.TEXT_DIM);
        label(ctx, UiFont.NAME_BOLD, current == null ? "Общий" : current.name(), 228, 54, 340, 24, Theme.TEXT);
        String scope = current != null && current.privateRoom() ? "Закрытая группа" : "Общий чат";
        if (newCount > 0 && System.nanoTime() < countUntil) scope = "Непрочитанных: " + newCount;
        UiFont.BODY.drawRightBaseline(ctx, textRenderer, UiFont.BODY.trim(textRenderer, scope, dp(172)),
                x(752), UiFont.BODY.baselineInBox(y(54), dp(24)), Theme.ACCENT);
        label(ctx, UiFont.BODY, "ПКМ по игроку · Присоединиться", 780, 54, 187, 24, Theme.TEXT_DIM);
        int visible = 12;
        roomMax = Math.max(0, rooms.size() - visible);
        roomScroll = Math.min(roomMax, roomScroll);
        for (int i = roomScroll; i < Math.min(rooms.size(), roomScroll + visible); i++) {
            RelayClient.Room item = rooms.get(i);
            int top = 96 + (i - roomScroll) * 34;
            boolean selected = item.id().equals(room) && !chooseRoom;
            boolean hovered = hit(10, top, 194, 32, () -> select(item.id()));
            float active = anim("room:" + item.id(), selected, 150);
            float hover = anim("room-hover:" + item.id(), hovered, 120);
            Theme.rounded(ctx, x(10), y(top), dp(194), dp(32), radius(),
                    Theme.alpha(Theme.ACCENT, Math.round(36 * active + 16 * hover)));
            if (active > 0) ctx.fill(x(10), y(top+7), x(10) + Math.max(1, dp(2)), y(top+25),
                    Theme.alpha(Theme.ACCENT, Math.round(255 * active)));
            int color = selected ? Theme.ACCENT : Theme.TEXT_DIM;
            UiFont.ICONS.drawCenteredY(ctx, textRenderer, item.privateRoom() ? "\ue897" : "\ue0cb",
                    x(26), y(top+16), color);
            label(ctx, UiFont.NAV, item.name(), 40, top, 126, 32, selected ? Theme.TEXT : Theme.TEXT_DIM);
            if (item.unread() > 0) {
                String count = item.unread() > 99 ? "99+" : String.valueOf(item.unread());
                Theme.pill(ctx, x(170), y(top+7), dp(28), dp(18), Theme.alpha(Theme.ACCENT, 40));
                UiFont.SMALL_BOLD.drawCenteredY(ctx, textRenderer, count, x(184), y(top+16), Theme.ACCENT);
            }
            if (hovered) tooltip = item.name();
        }
        if (roomMax > 0) {
            int thumb = Math.max(8, visible * 406 / rooms.size());
            int offset = (406 - thumb) * roomScroll / roomMax;
            Theme.pill(ctx, x(208), y(96 + offset), Math.max(1, dp(2)), dp(thumb), Theme.TEXT_DIM);
        }
        button(ctx, "groups", "Группы  +", 10, 532, 194, 28, false,
                "Создать группу, войти или выйти", () -> client.setScreen(new ClientChatRooms(this)));
        if (!relay.groupsAvailable()) {
            label(ctx, UiFont.HUD, "Группы недоступны на этом сервере", 12, 506, 190, 22, Theme.WARNING);
        }
    }

    private Message measure(RelayClient.Line line) {
        String author = line.system() ? "" : UiFont.NAME_BOLD.trim(textRenderer, line.from(), dp(125)) + ":";
        int indent = author.isEmpty() ? dp(43) : dp(50) + UiFont.NAME_BOLD.width(textRenderer, author);
        List<Run> runs = line.system() ? List.of(new Run(line.text(), DEFAULT)) : parse(line.text());
        return new Message(TIME.format(Instant.ofEpochMilli(line.time())), author, indent,
                wrap(runs, dp(514) - indent, body::width));
    }

    private void log(DrawContext ctx, int bottom, List<RelayClient.Line> lines) {
        int top = y(96), left = x(228), rowH = dp(18), gap = dp(6);
        if (lines.isEmpty()) {
            int mid = (top + bottom) / 2;
            UiFont.ICONS.drawCenteredY(ctx, textRenderer, "\ue0cb", x(490), mid - dp(21), Theme.ACCENT);
            UiFont.NAME_BOLD.drawCenteredY(ctx, textRenderer, relay.connected() ? "Здесь пока тихо" : "Нет подключения",
                    x(490), mid, Theme.TEXT);
            UiFont.BODY.drawCenteredY(ctx, textRenderer, relay.connected() ? "Отправьте первое сообщение" : "Проверьте настройки ClientChat",
                    x(490), mid + dp(18), Theme.TEXT_DIM);
            maxScroll = target = 0;
            scroll = 0;
            return;
        }
        int total = 0;
        for (var line : lines) total += layout.computeIfAbsent(line, this::measure).rows.size() * rowH + gap;
        maxScroll = Math.max(0, total - (bottom - top));
        target = Math.min(target, maxScroll);
        scroll += (target - scroll) * .25f;
        if (Math.abs(scroll - target) < .5f) scroll = target;
        int cursor = bottom + Math.round(scroll);
        ctx.enableScissor(left, top, x(752), bottom);
        try {
            for (int i = lines.size() - 1; i >= 0 && cursor > top; i--) {
                RelayClient.Line line = lines.get(i);
                Message message = layout.get(line);
                cursor -= message.rows.size() * rowH;
                if (cursor < bottom) {
                    int baseline = UiFont.NAME.baselineInBox(cursor, rowH);
                    UiFont.SMALL.drawBaseline(ctx, textRenderer, message.time, left, baseline, Theme.TEXT_DIM);
                    boolean mine = !relay.selfId().isEmpty() && relay.selfId().equals(line.senderId());
                    UiFont.NAME_BOLD.drawBaseline(ctx, textRenderer, message.author, left + dp(43), baseline,
                            mine ? Theme.ACCENT : Theme.TEXT_DIM);
                    for (Row row : message.rows) {
                        if (baseline - rowH > bottom) break;
                        if (baseline + rowH >= top) body.draw(ctx, row, left + message.indent, baseline);
                        baseline += rowH;
                    }
                }
                cursor -= gap;
            }
        } finally {
            ctx.disableScissor();
        }
        if (maxScroll > 0) {
            int thumb = Math.max(dp(12), (bottom - top) * (bottom - top) / total);
            int at = bottom - thumb - Math.round((bottom - top - thumb) * scroll / maxScroll);
            Theme.pill(ctx, x(748), at, Math.max(1, dp(3)), thumb, Theme.BORDER);
        }
    }

    private int composer(DrawContext ctx) {
        if (chooseRoom) {
            button(ctx, "lost", "Группа больше не открыта. Перейти в «Общий»", 228, 532, 524, 28,
                    false, "Приватный черновик удалён", () -> select(PUBLIC));
            return y(520);
        }
        String prefix = style.prefix();
        String draft = field.getText().strip();
        List<Row> preview = wrap(parse(prefix + (draft.isEmpty() ? "Пример сообщения" : draft)),
                dp(502), body::width);
        int rowH = dp(18);
        int previewTop = y(519) - rowH * preview.size();
        int toolY = 519 - 18 * preview.size() - 48;
        int divider = y(toolY - 12);
        ctx.fill(x(228), divider, x(752), divider + 1, Theme.BORDER);
        int swatch = dp(16);
        // UiShape rounds each circle's origin. Snap once and keep both diameters
        // and the selection bar the same parity, including at fractional UI scales.
        float snap = (swatch & 1) * .5f;
        float outerRadius = swatch * .5f;
        float innerRadius = outerRadius - m.radius(2);
        int markerInset = dp(3);
        for (int i = 0; i < COLORS.length(); i++) {
            int left = 228 + i * 18;
            char code = COLORS.charAt(i);
            boolean hovered = hit(left, toolY, 18, 24, () -> changeStyle(code));
            float glow = anim("color-hover-" + code, hovered, 120);
            float active = anim("color-" + code, style.color() == i, 160);
            float mid = x(left + 9) + snap, center = y(toolY + 12) + snap;
            Theme.circle(ctx, mid, center, outerRadius,
                    Theme.mix(Theme.BORDER, Theme.TEXT, Math.max(active, glow * .65f)));
            Theme.circle(ctx, mid, center, innerRadius, ClientChatBody.PALETTE[i]);
            if (active > 0) {
                int start = (int) (mid - outerRadius);
                int markerY = Math.max(y(toolY + 22), (int) (center + outerRadius));
                ctx.fill(start + markerInset, markerY, start + swatch - markerInset, markerY + 1,
                        Theme.alpha(Theme.ACCENT, Math.round(255 * active)));
            }
            if (hovered) tooltip = COLORS_RU[i] + " · &" + code + "  ·  Повторно: убрать цвет";
        }
        for (int i = 0; i < EFFECTS.length(); i++) {
            char code = EFFECTS.charAt(i);
            int left = 528 + i * 30;
            button(ctx, "effect-" + code, LABELS[i], left, toolY, 26, 24, style.has(code),
                    EFFECTS_RU[i] + " · &" + code, () -> changeStyle(code));
            if (code == 'm' || code == 'n') {
                int lineY = y(toolY + (code == 'm' ? 12 : 18));
                ctx.fill(x(left+9), lineY, x(left+17), lineY+1, style.has(code) ? Theme.ACCENT : Theme.TEXT);
            }
        }
        button(ctx, "reset", "Сброс", 684, toolY, 68, 24, false, "Сбросить сохранённое оформление · &r",
                () -> changeStyle('r'));
        label(ctx, UiFont.HUD, "ПРЕДПРОСМОТР", 228, toolY + 28, 180, 18, Theme.TEXT_DIM);
        int size = prefix.length() + draft.length();
        UiFont.HUD.drawRightBaseline(ctx, textRenderer, size + " / " + LIMIT, x(752),
                UiFont.HUD.baselineInBox(y(toolY+28), dp(18)), size > LIMIT ? Theme.DANGER : Theme.TEXT_DIM);
        ctx.enableScissor(x(228), previewTop, x(752), y(523));
        try {
            int baseline = UiFont.NAME.baselineInBox(previewTop, rowH);
            for (Row row : preview) {
                body.draw(ctx, row, x(228), baseline);
                baseline += rowH;
            }
        } finally {
            ctx.disableScissor();
        }
        Theme.rounded(ctx, x(228), y(532), dp(429), dp(28), radius(), Theme.SURFACE);
        Theme.border(ctx, x(228), y(532), dp(429), dp(28), radius(),
                Theme.alpha(Theme.ACCENT, field.isFocused() ? 130 : 50));
        button(ctx, "send", "Отправить", 663, 532, 89, 28, true, "Отправить в эту беседу · Enter", this::send);
        return divider - dp(10);
    }

    private void footer(DrawContext ctx) {
        boolean warning = System.nanoTime() < feedbackUntil;
        String hint = warning ? feedback : "Кнопки сохраняют стиль  ·  Коды &a &l &r действуют в сообщении  ·  && печатает &";
        label(ctx, UiFont.HUD, hint, 12, 572, 722, 28, warning ? Theme.WARNING : Theme.TEXT_DIM);
        UiFont.HUD.drawRightBaseline(ctx, textRenderer, "Enter  ·  Отправить      Esc  ·  Закрыть", x(968),
                UiFont.HUD.baselineInBox(y(572), dp(28)), Theme.TEXT_DIM);
    }

    private void label(DrawContext ctx, UiFont font, String text, int left, int top, int width, int height, int color) {
        font.drawBaseline(ctx, textRenderer, font.trim(textRenderer, text, dp(width)),
                x(left), font.baselineInBox(y(top), dp(height)), color);
    }

    private boolean hit(int left, int top, int w, int h, Runnable action) {
        Hit hit = new Hit(x(left), y(top), x(left+w), y(top+h), action);
        hits.add(hit);
        return hit.contains(mouseX, mouseY) && !peers.menuOpen();
    }

    private float anim(String key, boolean active, int duration) {
        Anim anim = transitions.computeIfAbsent(key, k -> new Anim(0, duration));
        anim.target(active ? 1f : 0f);
        return anim.value();
    }

    private void button(DrawContext ctx, String id, String label, int left, int top, int w, int h,
                        boolean selected, String hint, Runnable action) {
        boolean hovered = hit(left, top, w, h, action);
        float highlight = anim("hover-" + id, hovered, 120);
        float active = anim("active-" + id, selected, 160);
        int border = Theme.mix(Theme.BORDER, Theme.ACCENT, Math.max(active, highlight * .65f));
        Theme.rounded(ctx, x(left), y(top), dp(w), dp(h), radius(),
                Theme.mix(Theme.SURFACE, Theme.ACCENT, .15f * active + .08f * highlight));
        Theme.border(ctx, x(left), y(top), dp(w), dp(h), radius(), border);
        UiFont font = "close".equals(id) ? UiFont.CLOSE : UiFont.TAB_BOLD;
        font.drawCenteredY(ctx, textRenderer, font.trim(textRenderer, label, dp(w-8)),
                x(left + w / 2), y(top + h / 2), selected ? Theme.ACCENT : Theme.TEXT);
        if (hovered) tooltip = hint;
    }

    private void drawTooltip(DrawContext ctx) {
        final int pad = dp(10), lineHeight = Math.max(1, dp(13)), maxText = Math.min(dp(360), width - 2 * pad - 2);
        if (maxText <= 0) return;
        List<String> lines = tooltip.lines()
                .map(line -> UiFont.SMALL.trim(textRenderer, line, maxText)).toList();
        if (lines.isEmpty()) return;
        int w = lines.stream().mapToInt(line -> UiFont.SMALL.width(textRenderer, line)).max().orElse(0) + 2 * pad;
        int h = lines.size() * lineHeight + 2 * dp(6);
        int left = Math.clamp(mouseX - w / 2, 1, Math.max(1, width - w - 1));
        int preferred = SHARE_HINT.equals(tooltip) ? y(48) : mouseY > h + pad ? mouseY - h - dp(8) : mouseY + pad;
        int top = Math.clamp(preferred, 1, Math.max(1, height - h - 1));
        ctx.createNewRootLayer();
        Theme.panel(ctx, left, top, w, h, radius(), Theme.alpha(Theme.HEADER, 255));
        for (int i = 0; i < lines.size(); i++) {
            int baseline = UiFont.SMALL.baselineInBox(top + dp(6) + i * lineHeight, lineHeight);
            UiFont.SMALL.drawBaseline(ctx, textRenderer, lines.get(i), left + pad, baseline, Theme.TEXT);
        }
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (tooSmall || syncRoom()) return true;
        if (peers.mouseClicked(click)) return true;
        if (click.button() == 0) {
            for (Hit hit : hits) {
                if (hit.contains(click.x(), click.y())) {
                    hit.action.run();
                    return true;
                }
            }
        }
        if (!chooseRoom && field.isMouseOver(click.x(), click.y())) return super.mouseClicked(click, doubled);
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (tooSmall || syncRoom() || peers.mouseScrolled(mx, my, vertical) || peers.menuOpen()) return true;
        if (my < y(86) || my >= y(572)) return false;
        int ticks = (int) Math.signum(vertical);
        if (mx >= panelX && mx < x(214)) roomScroll = Math.clamp(roomScroll - ticks, 0, roomMax);
        else if (mx >= x(214) && mx < x(766)) target = Math.clamp(target + ticks * dp(54), 0, maxScroll);
        else return false;
        return true;
    }

    @Override public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (!peers.dismiss()) close();
            return true;
        }
        if (tooSmall || syncRoom() || chooseRoom || peers.menuOpen()) return true;
        if (input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) {
            send();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override public boolean charTyped(CharInput input) {
        if (tooSmall || syncRoom() || chooseRoom || peers.menuOpen()) return true;
        return super.charTyped(input);
    }

    @Override public void removed() {
        peers.close();
        super.removed();
    }

    @Override public boolean shouldPause() { return false; }
}
