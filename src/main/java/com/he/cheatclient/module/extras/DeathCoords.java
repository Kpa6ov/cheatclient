package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.setting.BoolSetting;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

/** Prints the position where the local player died and optionally copies it. */
public class DeathCoords extends Module {
    private static DeathCoords INSTANCE;

    private final BoolSetting clipboard = add(new BoolSetting("Clipboard", true));
    private final BoolSetting dimension = add(new BoolSetting("Dimension", true));

    private volatile boolean reported;
    private volatile String pendingCoords;
    private volatile String pendingDimension;

    public DeathCoords() {
        super("DeathCoords", "Shows your death coordinates in chat", Category.MISC);
        INSTANCE = this;
    }

    /**
     * Called from the network handler when the server reports the local player's
     * death. Packet handlers may run off the render thread, so only plain fields
     * are captured here; the chat line is sent from {@link #onTick()}.
     */
    public static void onDeathMessage(int playerId) {
        DeathCoords module = INSTANCE;
        if (module == null || !module.isEnabled() || MultiSessionManager.isBackground()) {
            return;
        }
        if (module.mc.player == null || module.mc.player.getId() != playerId) {
            return;
        }
        module.capture();
    }

    @Override
    public void onTick() {
        if (mc.player == null) {
            reset();
            return;
        }
        if (pendingCoords != null) {
            flush();
            return;
        }
        if (mc.player.getHealth() <= 0) {
            capture();
            flush();
        } else {
            reported = false;
        }
    }

    private void capture() {
        if (reported || mc.player == null) {
            return;
        }
        reported = true;
        pendingCoords = mc.player.getBlockX() + ", " + mc.player.getBlockY() + ", "
                + mc.player.getBlockZ();
        pendingDimension = dimensionName();
    }

    /** Runs on the client thread: safe to touch chat and the clipboard. */
    private void flush() {
        String coords = pendingCoords;
        String dimensionName = pendingDimension;
        pendingCoords = null;
        pendingDimension = null;
        if (coords == null || mc.player == null || mc.inGameHud == null || mc.world == null) {
            return;
        }

        Text line = Text.literal("[DeathCoords] ")
                .setStyle(Style.EMPTY.withColor(0xFF8A8C94))
                .append(Text.literal(coords).setStyle(Style.EMPTY.withColor(0xFFE8E8EC)));
        if (dimensionName != null) {
            line = line.copy().append(Text.literal(" • " + dimensionName)
                    .setStyle(Style.EMPTY.withColor(0xFF8A8C94)));
        }

        Style copyStyle = Style.EMPTY.withColor(0xFF6BD98A)
                .withClickEvent(new ClickEvent.CopyToClipboard(coords))
                .withHoverEvent(new HoverEvent.ShowText(Text.literal("Скопировать координаты")));
        line = line.copy().append(Text.literal(" [copy]").setStyle(copyStyle));

        mc.inGameHud.getChatHud().addMessage(line);
        if (clipboard.get()) {
            mc.keyboard.setClipboard(coords);
        }
    }

    private String dimensionName() {
        if (!dimension.get() || mc.world == null) {
            return null;
        }
        String id = mc.world.getRegistryKey().getValue().toString();
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    private void reset() {
        reported = false;
        pendingCoords = null;
        pendingDimension = null;
    }

    @Override
    public void onDisable() {
        reset();
    }
}
