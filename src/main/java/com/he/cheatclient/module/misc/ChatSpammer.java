package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;
import com.he.cheatclient.setting.TextSetting;
import com.he.cheatclient.util.TimerUtil;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class ChatSpammer extends Module {
    private final StringListSetting messages = add(new StringListSetting("Messages", List.of("gg", "nice")));
    private final TextSetting file = add(new TextSetting("File", "chatspammer.txt"));
    private final BoolSetting openFile = add(new BoolSetting("Open File", false));
    private final NumberSetting delayTicks = add(new NumberSetting("DelayTicks", 100, 10, 6000, 5));

    private final TimerUtil timer = new TimerUtil();
    private int index;
    private long fileStamp = Long.MIN_VALUE;
    private long lastFileCheck;

    public ChatSpammer() {
        super("ChatSpammer", "Sends chat messages from config/chatspammer.txt", Category.MISC);
    }

    @Override
    public void onEnable() {
        loadFile();
    }

    @Override
    public void onTick() {
        if (openFile.get()) {
            openFile.set(false);
            open();
        }        if (System.currentTimeMillis() - lastFileCheck > 1000) {
            lastFileCheck = System.currentTimeMillis();
            loadFile();
        }
        if (mc.player == null || messages.get().isEmpty()) {
            return;
        }
        if (!timer.hasElapsed(TimerUtil.jitter(delayTicks.get() * 50.0, 0.2))) {
            return;
        }

        List<String> pool = messages.get();
        String message = pool.get(index++ % pool.size());
        mc.player.networkHandler.sendChatMessage(message);
    }

    /** Opens the file in the system editor; the toggle exists because settings are rows. */
    private void open() {
        Path path = resolvePath();
        try {
            if (Files.notExists(path)) {
                Files.createDirectories(path.getParent());
                Files.writeString(path, "# one message per line\n", StandardCharsets.UTF_8);
            }
            java.awt.Desktop.getDesktop().open(path.toFile());
        } catch (IOException | UnsupportedOperationException exception) {
            CheatClient.LOGGER.warn("ChatSpammer could not open " + path, exception);
        }
    }

    private Path resolvePath() {
        Path path = Path.of(file.get());
        return path.isAbsolute() ? path : FabricLoader.getInstance().getConfigDir().resolve(path);
    }

    private void loadFile() {
        Path path = resolvePath();
        if (Files.notExists(path)) {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, "# one message per line\n", StandardCharsets.UTF_8);
            } catch (IOException exception) {
                CheatClient.LOGGER.warn("ChatSpammer could not create " + path, exception);
            }
            return;
        }
        if (!Files.isReadable(path)) {
            return;
        }
        try {
            long stamp = Files.getLastModifiedTime(path).toMillis();
            if (stamp == fileStamp) {
                return;
            }
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8).stream()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
            messages.set(lines);
            fileStamp = stamp;
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("ChatSpammer could not read " + path, exception);
        }
    }
}
