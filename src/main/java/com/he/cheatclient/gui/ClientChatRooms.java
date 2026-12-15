package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.extras.ClientChat;
import com.he.cheatclient.relay.RelayClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Group controls live in their own screen: a password cannot reach the chat editor. */
public final class ClientChatRooms extends Screen {
    private static final int W = 592, H = 354;
    private static final RelayClient RELAY = RelayClient.INSTANCE;
    private final Screen parent;
    private final long opened = System.nanoTime();
    private final float[] hover = new float[14];
    private long previous = opened;
    private long version = RELAY.sessionVersion(), initialJoins;
    private TextFieldWidget name, password;
    private String leave;
    private boolean create, submitting;
    private int x, y;
    private float scale, dt;
    private List<RelayClient.Room> visible = List.of();
    private record Box(int x, int y, int w, int h) {
        boolean inside(double px, double py) {
            return px >= x && py >= y && px < x + w && py < y + h;
        }
    }

    public ClientChatRooms(Screen parent) {
        super(Text.literal("Закрытые группы"));
        this.parent = parent;
    }

    @Override protected void init() {
        scale = Math.min(1f, Math.min((width - 8f) / W, (height - 8f) / H));
        x = (width - px(W)) / 2;
        y = (height - px(H)) / 2;
        if (name == null) {
            name = editor("Название группы", 32);
            password = editor("Пароль", 128);
        }
        focus(name);
    }

    private TextFieldWidget editor(String label, int limit) {
        // Input model only. These widgets are not rendered, narrated or registered as children.
        TextFieldWidget field = new TextFieldWidget(textRenderer, 0, 0, 256, 20, Text.literal(label));
        field.setMaxLength(limit);
        field.setTextPredicate(s -> s.codePoints().noneMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT || c == '§'));
        return field;
    }

    private int px(int v) { return Math.round(v * scale); }
    private Box box(int left, int top, int w, int h) { return new Box(x + px(left), y + px(top), px(w), px(h)); }
    private void focus(TextFieldWidget field) {
        name.setFocused(field == name);
        password.setFocused(field == password);
        leave = null;
    }
    private static boolean current() {
        ClientChat chat = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(ClientChat.class);
        return chat != null && chat.currentRelaySettings();
    }
    private boolean enabled() {
        return current() && version == RELAY.sessionVersion() && RELAY.groupsAvailable() && !RELAY.groupPending();
    }
    private void submit() {
        if (!enabled()) return;
        initialJoins = RELAY.successfulJoins();
        submitting = create ? RELAY.createGroup(name.getText(), password.getText())
                : RELAY.joinGroup(name.getText(), password.getText());
        password.setText("");
        focus(password);
    }

    @Override public void tick() {
        if (version != RELAY.sessionVersion() || !current()) {
            password.setText("");
            submitting = false;
            leave = null;
            version = RELAY.sessionVersion();
        }
        if (submitting && !RELAY.groupPending()) {
            submitting = false;
            if (RELAY.successfulJoins() != initialJoins) close();
        }
    }

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        long now = System.nanoTime();
        dt = Math.min(50f, (now - previous) / 1_000_000f);
        previous = now;
        float progress = Math.min(1f, (now - opened) / 150_000_000f);
        y = (height - px(H)) / 2 + Math.round(px(6) * (1f - progress));
        ctx.fill(0, 0, width, height, Theme.alpha(0, Math.round(120 * progress)));
        float old = UiFont.scale();
        UiFont.setScale(scale);
        try {
            int radius = px(Theme.RADIUS);
            Theme.panel(ctx, x, y, px(W), px(H), radius, Theme.BACKGROUND);
            label(ctx, UiFont.TITLE_BOLD, "Закрытые группы", box(18, 12, 340, 26), Theme.TEXT);
            button(ctx, box(484, 12, 90, 26), "Назад · Esc", 0, false, true, mx, my);
            ctx.fill(x + 1, y + px(50), x + px(W) - 1, y + px(50) + 1, Theme.BORDER);
            ctx.fill(x + px(230), y + px(50), x + px(230) + 1, y + px(H) - 1, Theme.BORDER);

            visible = RELAY.rooms();
            for (int i = 0; i < visible.size(); i++) {
                RelayClient.Room room = visible.get(i);
                Box row = row(i);
                boolean selected = room.id().equals(RELAY.activeRoom());
                fill(ctx, row, i + 1, selected, true, mx, my);
                label(ctx, UiFont.TAB_BOLD, room.name(), box(24, 64 + i * 31, 143, 26),
                        selected ? Theme.ACCENT : Theme.TEXT);
                if (room.unread() > 0) {
                    Box badge = box(172, 67 + i * 31, 34, 20);
                    Theme.pill(ctx, badge.x, badge.y, badge.w, badge.h, Theme.alpha(Theme.ACCENT, 34));
                    centered(ctx, badge, String.valueOf(room.unread()), Theme.ACCENT);
                }
            }

            boolean canSubmit = enabled();
            boolean privateRoom = !RelayClient.PUBLIC.equals(RELAY.activeRoom());
            button(ctx, box(248, 64, 159, 28), "Войти", 10, !create, true, mx, my);
            button(ctx, box(415, 64, 159, 28), "Создать", 11, create, true, mx, my);
            label(ctx, UiFont.BODY, "Название группы", box(248, 105, 326, 16), Theme.TEXT_DIM);
            field(ctx, name, box(248, 125, 326, 30), "1–32 символа", false);
            label(ctx, UiFont.BODY, "Пароль", box(248, 164, 326, 16), Theme.TEXT_DIM);
            field(ctx, password, box(248, 184, 326, 30), "От 8 символов", true);
            label(ctx, UiFont.SMALL, "TLS защищает канал. Сервер видит сообщения.",
                    box(248, 222, 326, 18), Theme.TEXT_DIM);
            label(ctx, UiFont.SMALL, "Пароль не сохраняется. Пустая группа живёт сутки.",
                    box(248, 240, 326, 18), Theme.TEXT_DIM);
            label(ctx, UiFont.BODY, current() ? RELAY.groupStatus() : "Проверьте подключение к relay",
                    box(248, 266, 326, 20), canSubmit ? Theme.TEXT : Theme.WARNING);
            if (privateRoom) {
                button(ctx, box(248, 304, 156, 30), leave != null ? "Подтвердить выход" : "Покинуть группу",
                        12, leave != null, canSubmit, mx, my);
            }
            button(ctx, box(414, 304, 160, 30), create ? "Создать группу" : "Войти в группу",
                    13, true, canSubmit, mx, my);
        } finally { UiFont.setScale(old); }
    }

    private Box row(int i) { return box(14, 64 + i * 31, 202, 26); }

    private void fill(DrawContext c, Box b, int i, boolean selected, boolean enabled, int mx, int my) {
        float change = dt / 120f;
        hover[i] = Math.clamp(hover[i] + (enabled && b.inside(mx, my) ? change : -change), 0f, 1f);
        int color = selected && enabled ? Theme.mix(Theme.SURFACE, Theme.ACCENT, 0.18f) : Theme.SURFACE;
        int radius = px(Theme.RADIUS);
        Theme.rounded(c, b.x, b.y, b.w, b.h, radius, Theme.mix(color, Theme.TEXT, hover[i] * 0.07f));
        if (selected && enabled) Theme.border(c, b.x, b.y, b.w, b.h, radius, Theme.alpha(Theme.ACCENT, 128));
    }

    private void button(DrawContext c, Box b, String value, int i, boolean selected, boolean enabled, int mx, int my) {
        fill(c, b, i, selected, enabled, mx, my);
        centered(c, b, value, !enabled ? Theme.TEXT_DIM : selected ? Theme.ACCENT : Theme.TEXT);
    }

    private void centered(DrawContext c, Box b, String value, int color) {
        UiFont font = UiFont.TAB_BOLD;
        font.drawCenteredBaseline(c, textRenderer, font.trim(textRenderer, value, b.w - px(10)),
                b.x + b.w / 2, font.baselineInBox(b.y, b.h), color);
    }

    private void label(DrawContext c, UiFont font, String value, Box b, int color) {
        font.drawBaseline(c, textRenderer, font.trim(textRenderer, value, b.w), b.x,
                font.baselineInBox(b.y, b.h), color);
    }

    private void field(DrawContext c, TextFieldWidget input, Box b, String hint, boolean secret) {
        int radius = px(Theme.RADIUS);
        Theme.rounded(c, b.x, b.y, b.w, b.h, radius, Theme.SURFACE);
        Theme.border(c, b.x, b.y, b.w, b.h, radius, input.isFocused() ? Theme.ACCENT : Theme.BORDER);
        String raw = input.getText();
        int at = input.getCursor();
        String value = secret ? "•".repeat(raw.length()) : raw;
        UiFont font = UiFont.NAME;
        int pad = px(10), available = b.w - 2 * pad;
        String start = font.tail(textRenderer, value.substring(0, at), available - 2);
        String shown = start + value.substring(at);
        c.enableScissor(b.x + pad, b.y, b.x + b.w - pad, b.y + b.h);
        try {
            font.drawBaseline(c, textRenderer, value.isEmpty() ? hint : shown, b.x + pad,
                    font.baselineInBox(b.y, b.h), value.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT);
            if (input.isFocused() && (System.nanoTime() / 500_000_000L) % 2 == 0) {
                int cursor = b.x + pad + font.width(textRenderer, start);
                c.fill(cursor, b.y + px(8), cursor + 1, b.y + b.h - px(8), Theme.ACCENT);
            }
        } finally { c.disableScissor(); }
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0) return true;
        double mx = click.x(), my = click.y();
        if (box(484, 12, 90, 26).inside(mx, my)) { close(); return true; }
        if (RELAY.groupPending()) return true;
        for (int i = 0; i < visible.size(); i++) {
            if (row(i).inside(mx, my) && RELAY.selectRoom(visible.get(i).id())) { close(); return true; }
        }
        if (box(248, 64, 326, 28).inside(mx, my)) {
            create = mx >= x + px(411);
            password.setText("");
            focus(name);
        } else if (box(248, 125, 326, 30).inside(mx, my)) focus(name);
        else if (box(248, 184, 326, 30).inside(mx, my)) focus(password);
        else if (box(414, 304, 160, 30).inside(mx, my)) submit();
        else if (enabled() && box(248, 304, 156, 30).inside(mx, my)
                && !RelayClient.PUBLIC.equals(RELAY.activeRoom())) {
            if (!RELAY.activeRoom().equals(leave)) leave = RELAY.activeRoom();
            else if (RELAY.leaveGroup(leave)) close();
        } else leave = null;
        return true;
    }

    @Override public boolean keyPressed(KeyInput input) {
        if (input.isEscape()) { close(); return true; }
        if (RELAY.groupPending()) return true;
        if (input.isTab()) focus(name.isFocused() ? password : name);
        else if (input.isEnter()) {
            if (name.isFocused()) focus(password);
            else submit();
        } else if (!password.isFocused() || !(input.isCopy() || input.isCut())) {
            (name.isFocused() ? name : password).keyPressed(input);
        }
        return true;
    }

    @Override public boolean charTyped(CharInput input) {
        if (!RELAY.groupPending()) (name.isFocused() ? name : password).charTyped(input);
        return true;
    }

    @Override public void removed() {
        if (password != null) password.setText("");
    }
    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
