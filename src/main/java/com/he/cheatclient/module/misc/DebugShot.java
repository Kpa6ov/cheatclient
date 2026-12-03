package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.util.ScreenshotRecorder;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Developer aid: saves the current frame to screenshots/ so the HUD can be inspected
 * from a file instead of described in words. Also can join the local test server on
 * start, which makes an automated "launch, look, compare" loop possible.
 */
public class DebugShot extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Key", GLFW.GLFW_KEY_F6));
    private final NumberSetting autoSeconds = add(new NumberSetting("Auto Seconds", 0, 0, 120, 5));
    private final BoolSetting autoConnect = add(new BoolSetting("Auto Connect", false));
    private final TextSetting server = add(new TextSetting("Server", "127.0.0.1:25566"));
    private final NumberSetting editorSeconds = add(new NumberSetting("Open Editor", 0, 0, 120, 5));
    private final NumberSetting inventorySeconds = add(new NumberSetting("Open Inventory", 0, 0, 120, 5));

    private boolean keyWasDown;
    private long connectedAt;
    private long lastShot;
    private boolean joined;
    private boolean editorOpened;
    private boolean inventoryOpened;

    public DebugShot() {
        super("DebugShot", "Снимок HUD в файл и автоподключение к стенду", Category.MISC);
    }

    @Override
    public void onTick() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (autoConnect.get() && !joined && client.currentScreen instanceof TitleScreen
                && client.getNetworkHandler() == null) {
            joined = true;
            connect(client);
        }
        if (client.player != null && connectedAt == 0L) {
            connectedAt = System.currentTimeMillis();
        }
        if (client.player != null && editorSeconds.get().intValue() > 0 && !editorOpened
                && System.currentTimeMillis() - connectedAt >= editorSeconds.get().longValue() * 1000L) {
            editorOpened = true;
            client.setScreen(new com.he.cheatclient.gui.HudEditScreen(null));
        }
        if (client.player != null && inventorySeconds.get().intValue() > 0 && !inventoryOpened
                && System.currentTimeMillis() - connectedAt >= inventorySeconds.get().longValue() * 1000L) {
            inventoryOpened = true;
            client.setScreen(new net.minecraft.client.gui.screen.ingame.InventoryScreen(client.player));
        }
        if (autoSeconds.get().intValue() > 0 && client.player != null
                && System.currentTimeMillis() - lastShot >= autoSeconds.get().longValue() * 1000L) {
            lastShot = System.currentTimeMillis();
            shot();
        }
        if (client.getWindow() == null || key.get() == GLFW.GLFW_KEY_UNKNOWN) {
            return;
        }
        boolean down = GLFW.glfwGetKey(client.getWindow().getHandle(), key.get()) == GLFW.GLFW_PRESS;
        if (down && !keyWasDown) {
            shot();
        }
        keyWasDown = down;
    }

    private void connect(MinecraftClient client) {
        try {
            String address = server.get();
            ServerInfo info = new ServerInfo("lab", address, ServerInfo.ServerType.OTHER);
            net.minecraft.client.gui.screen.multiplayer.ConnectScreen.connect(
                    new TitleScreen(), client, ServerAddress.parse(address), info, false, null);
        } catch (Throwable exception) {
            CheatClient.LOGGER.warn("DebugShot autoconnect failed", exception);
        }
    }

    /** Saves screenshots/hud-debug-<time>.png and reports the path in chat. */
    public void shot() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getFramebuffer() == null) {
            return;
        }
        String name = "hud-debug-" + new SimpleDateFormat("HHmmss", Locale.ROOT).format(new Date()) + ".png";
        try {
            ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(), 1,
                    text -> CheatClient.LOGGER.info("[shot] saved {}", name));
            CheatClient.LOGGER.info("[shot] {}", new File(client.runDirectory,
                    ScreenshotRecorder.SCREENSHOTS_DIRECTORY + File.separator + name).getAbsolutePath());
        } catch (Throwable exception) {
            CheatClient.LOGGER.warn("Screenshot failed", exception);
        }
    }
}
