package com.he.cheatclient.module.render;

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
        super("StaffWidget", "Игроки в ванише и отмеченный стафф", 40, 70);
    }

    public int widgetWidth() {
        return 150;
    }

    public int widgetHeight() {
        return 14;
    }

    public void renderWidget(DrawContext context, boolean preview) {
        int x = screenX();
        int y = screenY();
        var tr = MinecraftClient.getInstance().textRenderer;
        if (preview) {
            UiFont.SMALL.draw(context, tr, "VANISH", x, y, Theme.TEXT_DIM);
            UiFont.SMALL_BOLD.drawRight(context, tr, "Admin_1", x + widgetWidth(), y, 0xFFE05A5A);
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
        if (found.isEmpty()) {
            return;
        }
        UiFont.SMALL.draw(context, tr, "STAFF", x, y, Theme.TEXT_DIM);
        int row = 0;
        for (String name : found) {
            if (row > 4) {
                break;
            }
            UiFont.SMALL_BOLD.drawRight(context, tr, name, x + widgetWidth(), y + row * 12, 0xFFE05A5A);
            row++;
        }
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
