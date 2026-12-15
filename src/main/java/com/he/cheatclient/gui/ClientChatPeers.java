package com.he.cheatclient.gui;

import com.he.cheatclient.relay.ClientChatIcon;
import com.he.cheatclient.relay.ClientChatPresence;
import com.he.cheatclient.relay.ClientChatTarget;
import com.he.cheatclient.relay.RelayClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.texture.NativeImage;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** The right rail owns its scroll, hit boxes and transient server textures; it never pings peers. */
final class ClientChatPeers {
    private static final int ICON_LIMIT = 12;
    private static final String JOIN = "Присоединиться";
    private static final RelayClient RELAY = RelayClient.INSTANCE;
    private final LinkedHashMap<String, WorldIcon> icons = new LinkedHashMap<>(16, 0.75f, true);
    private final List<Row> rows = new ArrayList<>();
    private Rect panel = new Rect(0, 0, 0, 0), menu;
    private ClientChatTarget selected;
    private int screenWidth, screenHeight, menuWidth, menuHeight, menuGap, menuMin;
    private int stride, maxScroll;
    private double scroll, aim;
    private long lastFrame, hoverStart;
    private String previousHover = "", room = "";
    private long session;

    private record Row(Rect hit, RelayClient.Presence peer) {}

    private record Rect(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        static Rect clamp(int x, int y, int w, int h, int windowW, int windowH) {
            w = Math.min(w, windowW);
            h = Math.min(h, windowH);
            return new Rect(Math.max(0, Math.min(x, windowW - w)), Math.max(0, Math.min(y, windowH - h)), w, h);
        }
    }

    private static int dp(int px) { return Math.round(px * UiFont.scale()); }

    void render(DrawContext c, TextRenderer tr, int mx, int my, int x, int y, int w, int h, RelayClient.View state) {
        if (!room.equals(state.roomId()) || session != state.version()) {
            close();
            room = state.roomId();
            session = state.version();
        }
        Rect currentPanel = new Rect(x, y, w, h);
        if (menu != null && !panel.equals(currentPanel)) dismiss();
        panel = currentPanel;
        screenWidth = c.getScaledWindowWidth();
        screenHeight = c.getScaledWindowHeight();
        menuWidth = dp(160);
        menuHeight = dp(36);
        menuGap = Math.max(3, dp(8));
        menuMin = Math.max(20, dp(112));
        rows.clear();
        var people = state.peers();
        if (selected != null && people.stream().noneMatch(peer -> peer.uuid().equals(selected.peer())
                && !peer.server().isEmpty() && peer.server().equals(selected.address()))) dismiss();
        // Release obsolete server artwork as soon as the last peer withdraws or changes it.
        icons.entrySet().removeIf(entry -> {
            String key = entry.getKey();
            if (key.isEmpty() || people.stream().anyMatch(peer -> key.equals(peer.iconBase64()))) return false;
            entry.getValue().close();
            return true;
        });
        int pad = dp(10), left = x + pad, right = x + w - pad;
        int top = y + dp(40), bottom = y + h - pad, view = bottom - top;
        if (view < 1 || right <= left) return;
        Theme.rounded(c, x, y, w, h, dp(Theme.RADIUS), Theme.SURFACE);
        String count = Integer.toString(people.size());
        int baseline = UiFont.SMALL_BOLD.baselineInBox(y, top - y);
        UiFont.SMALL_BOLD.drawBaseline(c, tr,
                UiFont.SMALL_BOLD.trim(tr, "УЧАСТНИКИ", right - left - UiFont.SMALL.width(tr, count) - 2 * pad),
                left + dp(8), baseline, Theme.TEXT_DIM);
        UiFont.SMALL.drawRightBaseline(c, tr, count, right - dp(8), baseline, Theme.ACCENT);
        c.fill(left, top - 1, right, top, Theme.BORDER);

        long now = System.nanoTime();
        double dt = Math.clamp((now - lastFrame) / 1e6, 0, 50);
        lastFrame = now;
        stride = Math.max(1, dp(34));
        maxScroll = Math.max(0, people.size() * stride - view);
        aim = Math.clamp(aim, 0, maxScroll);
        scroll = Math.clamp(scroll + (aim - scroll) * (1 - Math.exp(-dt / 52)), 0, maxScroll);
        int offset = (int) Math.round(scroll);
        Row hovered = null;
        int rowAnchor = 0;
        c.enableScissor(left, top, right, bottom);
        try {
            if (people.isEmpty()) {
                String hint = RELAY.connected() ? "Пока никого нет" : "Нет соединения";
                UiFont.BODY.drawCenteredY(c, tr, UiFont.BODY.trim(tr, hint, right - left),
                        (left + right) / 2, top + stride / 2, Theme.TEXT_DIM);
            }
            for (int i = offset / stride; i < people.size(); i++) {
                int rowY = top + i * stride - offset;
                if (rowY >= bottom) break;
                RelayClient.Presence peer = people.get(i);
                int rowH = dp(32), y1 = Math.max(rowY, top), y2 = Math.min(bottom, rowY + rowH);
                if (y1 >= y2) continue;
                Rect hit = new Rect(left, y1, right - left, y2 - y1);
                var row = new Row(hit, peer);
                rows.add(row);
                boolean hover = menu == null && hit.contains(mx, my);
                boolean picked = selected != null && peer.uuid().equals(selected.peer());
                if (hover) {
                    hovered = row;
                    rowAnchor = Math.clamp(rowY + rowH / 2, top, bottom - 1);
                    if (!peer.uuid().equals(previousHover)) hoverStart = now;
                }
                if (picked || hover) {
                    float t = picked ? 1f : Math.min(1f, (now - hoverStart) / 120_000_000f);
                    Theme.rounded(c, left, rowY, hit.w, rowH, dp(7), Theme.alpha(Theme.ACCENT,
                            Math.round(36 * (1 - (float) Math.pow(1 - t, 3)))));
                }
                int labelX = left + dp(22), edge = right - dp(8);
                Theme.circle(c, left + dp(10), rowY + rowH / 2f, dp(3),
                        ClientChatTarget.inWorld(peer.mode()) ? Theme.ACCENT : Theme.TEXT_DIM);
                String duration = UiFont.HUD.trim(tr, ClientChatPresence.duration(peer.elapsedPlayMs()), hit.w / 2);
                String nick = ClientChatPresence.label(peer.name());
                int limit = edge - labelX - UiFont.HUD.width(tr, duration) - dp(8);
                int line = UiFont.TAB_BOLD.baselineInBox(rowY, rowH);
                UiFont.TAB_BOLD.drawBaseline(c, tr, UiFont.TAB_BOLD.trim(tr, nick, limit), labelX, line, Theme.TEXT);
                UiFont.HUD.drawRightBaseline(c, tr, duration, edge, line, picked ? Theme.ACCENT : Theme.TEXT_DIM);
            }
        } finally {
            c.disableScissor();
        }
        previousHover = hovered == null ? "" : hovered.peer.uuid();
        if (maxScroll > 0) {
            int thumb = Math.min(view, Math.max(dp(20), (int) ((long) view * view / (view + maxScroll))));
            int position = top + (int) Math.round((view - thumb) * scroll / maxScroll);
            Theme.pill(c, right + dp(2), position, dp(4), thumb, Theme.BORDER);
        }
        if (menu != null) {
            c.createNewRootLayer();
            menu = Rect.clamp(menu.x, menu.y, menu.w, menu.h, screenWidth, screenHeight);
            boolean usable = ClientChatJoin.available(MinecraftClient.getInstance(), selected);
            Theme.panel(c, menu.x, menu.y, menu.w, menu.h, dp(7), Theme.alpha(Theme.SURFACE_ALT, 255));
            String action = usable ? JOIN : "Переход недоступен";
            UiFont.TAB_BOLD.drawCenteredY(c, tr, UiFont.TAB_BOLD.trim(tr, action, menu.w - 2 * pad),
                    menu.x + menu.w / 2, menu.y + menu.h / 2,
                    usable ? (menu.contains(mx, my) ? Theme.ACCENT : Theme.TEXT) : Theme.TEXT_DIM);
        } else if (hovered != null) {
            c.createNewRootLayer();
            card(c, tr, hovered.peer, rowAnchor);
        }
    }

    private void card(DrawContext c, TextRenderer tr, RelayClient.Presence peer, int rowAnchor) {
        String address = peer.server();
        String name = ClientChatPresence.serverTitle(peer);
        String detail = !address.isEmpty() ? address : peer.elapsedPlayMs() < 0
                ? "Время сессии неизвестно" : "В игре: " + ClientChatPresence.duration(peer.elapsedPlayMs());
        int size = dp(40), pad = Math.max(2, dp(10));
        int gap = Math.max(3, dp(8));
        int wanted = Math.max(UiFont.TAB_BOLD.width(tr, name), UiFont.SMALL.width(tr, detail));
        int preferred = Math.clamp(wanted + size + 3 * pad, dp(224), dp(360));
        int min = Math.max(20, dp(112));
        int width = ClientChatPeerCard.width(panel.x, panel.x + panel.w, gap, preferred, min, screenWidth);
        if (width < min) return;
        // A compact rail never gives the icon space the address needs.
        size = width >= dp(144) ? Math.min(size, width / 4) : 0;
        int inset = size > 0 ? 2 * pad + size : pad;
        int budget = width - inset - pad;
        int lineH = Math.max(1, dp(12));
        List<String> addressRows = ClientChatPeerCard.wrap(detail, budget, row -> UiFont.SMALL.width(tr, row));
        int h = Math.max(size, lineH * (1 + addressRows.size())) + 2 * pad;
        var box = ClientChatPeerCard.place(panel.x, panel.x + panel.w, rowAnchor, gap,
                width, h, min, screenWidth, screenHeight);
        if (box == null) return;
        Theme.panel(c, box.x(), box.y(), box.w(), box.h(), dp(8), Theme.alpha(Theme.HEADER, 255));
        if (size > 0) {
            WorldIcon image = icon(address.isEmpty() ? "" : peer.iconBase64());
            c.drawTexture(RenderPipelines.GUI_TEXTURED, image.getTextureId(), box.x() + pad,
                    box.y() + (box.h() - size) / 2, 0f, 0f, size, size, 64, 64, 64, 64);
        }
        int left = box.x() + inset;
        int textTop = box.y() + (box.h() - lineH * (1 + addressRows.size())) / 2;
        UiFont.TAB_BOLD.drawBaseline(c, tr, UiFont.TAB_BOLD.trim(tr, name, budget), left,
                UiFont.TAB_BOLD.baselineInBox(textTop, lineH), Theme.TEXT);
        c.enableScissor(box.x() + pad, box.y(), box.x() + box.w() - pad, box.y() + box.h());
        try {
            for (int i = 0; i < addressRows.size(); i++) {
                UiFont.SMALL.drawBaseline(c, tr, addressRows.get(i), left,
                        UiFont.SMALL.baselineInBox(textTop + (i + 1) * lineH, lineH), Theme.TEXT_DIM);
            }
        } finally {
            c.disableScissor();
        }
    }

    private WorldIcon icon(String data) {
        String key = data == null || data.length() > 32768 ? "" : data;
        WorldIcon cached = icons.get(key);
        if (cached != null) return cached;
        if (icons.size() >= ICON_LIMIT) icons.pollFirstEntry().getValue().close();
        var manager = MinecraftClient.getInstance().getTextureManager();
        WorldIcon icon = WorldIcon.forServer(manager, "clientchat-" + UUID.randomUUID());
        BufferedImage picture = ClientChatIcon.decode(key);
        if (picture != null) {
            int size = ClientChatIcon.SIZE;
            NativeImage nativeIcon = new NativeImage(NativeImage.Format.RGBA, size, size, false);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) nativeIcon.setColorArgb(x, y, picture.getRGB(x, y));
            }
            icon.load(nativeIcon);
        }
        icons.put(key, icon);
        return icon;
    }

    boolean mouseScrolled(double x, double y, double amount) {
        if (menu != null) return true;
        if (!panel.contains(x, y)) return false;
        aim = Math.clamp(aim - amount * stride * 2, 0, maxScroll);
        return true;
    }

    boolean mouseClicked(Click click) {
        if (menu != null) {
            boolean open = click.button() == 0 && menu.contains(click.x(), click.y());
            ClientChatTarget target = selected;
            dismiss();
            if (open) new ClientChatJoin(MinecraftClient.getInstance(), target).open();
            return true;
        }
        if (!panel.contains(click.x(), click.y())) return false;
        if (click.button() == 1) {
            for (Row row : rows) {
                if (!row.hit.contains(click.x(), click.y())) continue;
                if (row.peer.server().isEmpty()) break;
                selected = new ClientChatTarget(room, session, row.peer.uuid(),
                        row.peer.server(), System.currentTimeMillis());
                var box = ClientChatPeerCard.place(panel.x, panel.x + panel.w,
                        row.hit.y + row.hit.h / 2, menuGap, menuWidth, menuHeight,
                        menuMin, screenWidth, screenHeight);
                menu = box == null ? Rect.clamp((int) click.x(), (int) click.y(), menuWidth, menuHeight,
                        screenWidth, screenHeight) : new Rect(box.x(), box.y(), box.w(), box.h());
                break;
            }
        }
        return true;
    }

    boolean menuOpen() { return menu != null; }

    boolean dismiss() {
        if (menu == null) return false;
        selected = null;
        menu = null;
        return true;
    }

    void close() {
        dismiss();
        rows.clear();
        icons.values().forEach(WorldIcon::close);
        icons.clear();
        aim = scroll = 0;
        previousHover = "";
    }
}
