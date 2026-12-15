package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Staff radar. The reliable signal is a mismatch: a player exists in the world but is
 * gone from the tab list, which is exactly what a partial vanish does. Full vanish
 * (entity removed) cannot be seen from the client at all.
 */
public final class StaffWidget extends HudWidget {
    private final BoolSetting vanished = add(new BoolSetting("Vanished", true));
    private final BoolSetting warning = add(new BoolSetting("Chat Warning", false));
    private final TextSetting names = add(new TextSetting("Staff Names", ""));

    private final Set<String> announced = new HashSet<>();

    public StaffWidget() {
        super("StaffWidget", "Игроки в ванише и отмеченный стафф", 40, -120);
    }

    public int widgetWidth() {
        return 150;
    }

    public int widgetHeight() {
        return dynamicHeight;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        int x = screenX();
        if (preview) {
            setRows(2);
            int y = screenY();
            row(context, x, y, "Admin_1", 0xFFE05A5A);
            row(context, x, y + HudStyle.HEIGHT + 2, "Helper_2", 0xFFE0C05A);
            return;
        }
        List<String> found = new ArrayList<>();
        if (vanished.get()) {
            found.addAll(vanishedPlayers());
        }
        for (String staff : names.get().split(",")) {
            String trimmed = staff.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            for (PlayerEntity player : mc.world.getPlayers()) {
                if (player != mc.player
                        && player.getName().getString().equalsIgnoreCase(trimmed)
                        && !found.contains(trimmed)) {
                    found.add(trimmed);
                }
            }
        }
        if (warning.get()) {
            for (String name : found) {
                if (announced.add(name)) {
                    com.he.cheatclient.command.ChatCommands.reply("Стафф/ваниш: " + name);
                }
            }
        }
        setRows(Math.min(5, found.size()));
        int rowY = screenY();
        int shown = 0;
        for (String name : found) {
            if (shown > 4) {
                break;
            }
            row(context, x, rowY, name, 0xFFE05A5A);
            rowY += HudStyle.HEIGHT + 2;
            shown++;
        }
        setRows(shown);
    }

    private void row(DrawContext context, int x, int y, String name, int color) {
        int textX = HudStyle.begin(appearance, context, x, y, widgetWidth(), HudStyle.Icon.SHIELD, 0xFFE05A5A);
        UiFont.HUD.drawBaseline(context, MinecraftClient.getInstance().textRenderer, name,
                textX, UiFont.HUD.baselineInBox(y, HudStyle.HEIGHT), Theme.TEXT);
        HudStyle.end(context, x, y, widgetWidth(), "STAFF", color);
    }

    /** Players present in the world but missing from the server tab list. */
    private List<String> vanishedPlayers() {
        List<String> result = new ArrayList<>();
        if (mc.getNetworkHandler() == null) {
            return result;
        }
        Set<String> tab = new HashSet<>();
        for (var entry : mc.getNetworkHandler().getPlayerList()) {
            if (entry.getProfile() != null) {
                tab.add(entry.getProfile().name().toLowerCase(Locale.ROOT));
            }
        }
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player) {
                continue;
            }
            String name = player.getName().getString().toLowerCase(Locale.ROOT);
            if (!tab.contains(name)) {
                result.add(player.getName().getString());
            }
        }
        return result;
    }
}
