package com.he.cheatclient.gui;

import com.he.cheatclient.relay.RelayClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Client chat window: message log on the left, the roster of connected friends
 * on the right. Clicking a name shows which server that player is on.
 */
public class ClientChatScreen extends Screen {
    private static final int ROW_H = 11;
    private static final int SIDE_W = 168;
    private static final int HEADER_H = 22;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private TextFieldWidget field;
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int sideX;
    private int sideY;
    private int sideH;
    private String selected;

    public ClientChatScreen() {
        super(Text.literal("Client chat"));
    }

    private RelayClient relay() {
        return RelayClient.INSTANCE;
    }

    @Override
    protected void init() {
        panelX = 24;
        panelY = 24;
        panelW = width - 48;
        panelH = height - 48;

        sideX = panelX + panelW - SIDE_W - 8;
        sideY = panelY + HEADER_H + 4;
        sideH = panelH - HEADER_H - 12;

        int fieldWidth = Math.max(80, sideX - panelX - 16);
        field = new TextFieldWidget(textRenderer, panelX + 8, panelY + panelH - 26,
                fieldWidth, 18, Text.literal("Message"));
        field.setMaxLength(256);
        field.setPlaceholder(Text.literal("message to the client chat"));
        addDrawableChild(field);
        setInitialFocus(field);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0x90000000);
        Theme.panel(context, panelX, panelY, panelW, panelH, Theme.RADIUS, Theme.BACKGROUND);

        RelayClient relay = relay();
        int accent = relay.connected() ? Theme.MODULE_ON : Theme.DANGER;
        Theme.circle(context, panelX + 12, panelY + 11, 2.5f, accent);
        UiFont.TAB_BOLD.draw(context, textRenderer, "client chat", panelX + 20, panelY + 6, Theme.TEXT);
        UiFont.SMALL.draw(context, textRenderer, relay.status(), panelX + 96, panelY + 7, Theme.TEXT_DIM);
        if (!relay.selfNick().isBlank()) {
            String self = "you: " + relay.selfNick();
            UiFont.SMALL.drawRight(context, textRenderer, self,
                    panelX + panelW - 10, panelY + 7, Theme.TEXT_DIM);
        }

        drawLog(context);
        drawOnline(context, mouseX, mouseY);
        super.render(context, mouseX, mouseY, delta);
    }

    private void drawLog(DrawContext context) {
        List<RelayClient.Line> lines = relay().lines();
        int left = panelX + 10;
        int top = panelY + HEADER_H + 6;
        int bottom = panelY + panelH - 34;
        int visible = Math.max(1, (bottom - top) / ROW_H);
        int maxWidth = sideX - left - 12;

        if (lines.isEmpty()) {
            UiFont.SMALL.draw(context, textRenderer,
                    relay().connected() ? "no messages yet" : "not connected",
                    left, top, Theme.TEXT_DIM);
            return;
        }

        int count = Math.min(visible, lines.size());
        for (int index = 0; index < count; index++) {
            RelayClient.Line line = lines.get(lines.size() - 1 - index);
            int y = bottom - (index + 1) * ROW_H;
            boolean mine = line.from().equalsIgnoreCase(relay().selfNick());
            int color = line.system() ? Theme.TEXT_DIM : mine ? Theme.ACCENT : Theme.TEXT;
            String prefix = TIME.format(Instant.ofEpochMilli(line.time())) + "  ";
            UiFont.SMALL.draw(context, textRenderer, prefix, left, y, Theme.TEXT_DIM);
            String body = UiFont.SMALL.trim(textRenderer,
                    line.from() + ": " + line.text(), Math.max(40, maxWidth - 34));
            UiFont.SMALL.draw(context, textRenderer, body, left + 34, y, color);
        }
    }

    private void drawOnline(DrawContext context, int mouseX, int mouseY) {
        List<RelayClient.Presence> peers = relay().online();
        Theme.rounded(context, sideX, sideY, SIDE_W, sideH, 4, Theme.SURFACE);
        UiFont.SMALL_BOLD.draw(context, textRenderer, "online  " + peers.size(),
                sideX + 8, sideY + 6, Theme.TEXT_DIM);

        int rowTop = sideY + 22;
        int rows = Math.max(1, (sideH - 22) / 16);
        for (int index = 0; index < Math.min(rows, peers.size()); index++) {
            RelayClient.Presence peer = peers.get(index);
            int y = rowTop + index * 16;
            boolean hovered = mouseX >= sideX + 4 && mouseX <= sideX + SIDE_W - 4
                    && mouseY >= y - 2 && mouseY <= y + 14;
            boolean picked = peer.uuid().equals(selected);
            if (picked || hovered) {
                Theme.rounded(context, sideX + 4, y - 2, SIDE_W - 8, 15, 3,
                        picked ? Theme.MODULE_HOVER : Theme.alpha(Theme.TEXT, 12));
            }
            UiFont.SMALL_BOLD.draw(context, textRenderer, peer.name(), sideX + 10, y, Theme.TEXT);
            String where = peer.server() == null || peer.server().isBlank() ? peer.mode() : peer.server();
            UiFont.SMALL.draw(context, textRenderer, where, sideX + 10, y + 7, Theme.TEXT_DIM);
        }

        if (peers.isEmpty()) {
            UiFont.SMALL.draw(context, textRenderer, "nobody connected",
                    sideX + 8, rowTop, Theme.TEXT_DIM);
        }

        RelayClient.Presence picked = picked(peers);
        if (picked != null) {
            int y = sideY + sideH - 34;
            UiFont.SMALL.draw(context, textRenderer, picked.server(),
                    sideX + 8, y, Theme.TEXT);
            String detail = picked.mode() + " · " + minutes(picked.since());
            UiFont.SMALL.draw(context, textRenderer, detail, sideX + 8, y + 10, Theme.TEXT_DIM);
        }
    }

    private RelayClient.Presence picked(List<RelayClient.Presence> peers) {
        if (selected == null) {
            return null;
        }
        for (RelayClient.Presence peer : peers) {
            if (peer.uuid().equals(selected)) {
                return peer;
            }
        }
        return null;
    }

    private static String minutes(long since) {
        long seconds = Math.max(0, (System.currentTimeMillis() - since) / 1000L);
        return (seconds / 60) + "m";
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) {
            List<RelayClient.Presence> peers = relay().online();
            int rowTop = sideY + 22;
            int rows = Math.max(1, (sideH - 22) / 16);
            if (click.x() >= sideX + 4 && click.x() <= sideX + SIDE_W - 4) {
                for (int index = 0; index < Math.min(rows, peers.size()); index++) {
                    int y = rowTop + index * 16;
                    if (click.y() >= y - 2 && click.y() <= y + 14) {
                        selected = peers.get(index).uuid();
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) {
            String message = field.getText().trim();
            if (!message.isEmpty()) {
                relay().sendChat(message);
                field.setText("");
            }
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
