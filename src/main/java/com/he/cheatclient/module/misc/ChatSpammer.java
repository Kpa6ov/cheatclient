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
    private final NumberSetting delayTicks = add(new NumberSetting("DelayTicks", 100, 10, 6000, 5));
    private final BoolSetting random = add(new BoolSetting("Random", true));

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
        if (System.currentTimeMillis() - lastFileCheck > 1000) {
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
        String message = random.get()
                ? pool.get((int) (Math.random() * pool.size()))
                : pool.get(index++ % pool.size());
        mc.player.networkHandler.sendChatMessage(message);
    }

    private void loadFile() {
        Path path = Path.of(file.get());
        if (!path.isAbsolute()) {
            path = FabricLoader.getInstance().getConfigDir().resolve(path);
        }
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
