package com.he.cheatclient.module.extras;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.StringListSetting;
import com.he.cheatclient.setting.TextSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Hides or censors incoming chat lines that match one of the configured patterns. */
public class ChatFilter extends Module {
    private static ChatFilter INSTANCE;

    private final StringListSetting filters = add(new StringListSetting("Filters", List.of()));
    private final TextSetting file = add(new TextSetting("File", "chatfilter.txt"));
    private final BoolSetting openFile = add(new BoolSetting("Open File", false));
    private final BoolSetting regex = add(new BoolSetting("Regex", false));
    private final BoolSetting caseSensitive = add(new BoolSetting("Case Sensitive", false));
    private final ModeSetting action = add(new ModeSetting("Action", "Hide", "Hide", "Censor"));

    private long fileStamp = Long.MIN_VALUE;
    private long lastFileCheck;

    public ChatFilter() {
        super("ChatFilter", "Скрывает или цензурит строки чата по списку слов", Category.MISC);
        INSTANCE = this;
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
        }
        if (System.currentTimeMillis() - lastFileCheck > 1000) {
            lastFileCheck = System.currentTimeMillis();
            loadFile();
        }
    }

    /**
     * Applies every configured pattern to the plain message text.
     *
     * @return the original message, a censored copy, or {@code null} when the line must be hidden
     */
    public static Text apply(Text message) {
        ChatFilter module = INSTANCE;
        if (module == null || !module.isEnabled()) {
            return message;
        }

        String output = message.getString();
        boolean changed = false;
        for (String entry : module.filters.get()) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            Pattern pattern = module.compile(entry);
            if (pattern == null) {
                continue;
            }
            Matcher matcher = pattern.matcher(output);
            if (!matcher.find()) {
                continue;
            }
            if (!module.action.is("Censor")) {
                return null;
            }
            output = matcher.replaceAll("***");
            changed = true;
        }

        if (!changed) {
            return message;
        }
        return Text.literal(output).setStyle(message.getStyle());
    }

    private Pattern compile(String entry) {
        int flags = caseSensitive.get() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        try {
            return Pattern.compile(regex.get() ? entry : Pattern.quote(entry), flags);
        } catch (PatternSyntaxException ignored) {
            // A half-typed regex must not break chat; skip it until it becomes valid.
            return null;
        }
    }

    private Path resolvePath() {
        Path path = Path.of(file.get());
        return path.isAbsolute() ? path : FabricLoader.getInstance().getConfigDir().resolve(path);
    }

    /** Opens the word list in the system editor; a row cannot be a button. */
    private void open() {
        Path path = resolvePath();
        try {
            if (Files.notExists(path)) {
                Files.createDirectories(path.getParent());
                Files.writeString(path, "# one pattern per line\n", StandardCharsets.UTF_8);
            }
            java.awt.Desktop.getDesktop().open(path.toFile());
        } catch (IOException | UnsupportedOperationException exception) {
            CheatClient.LOGGER.warn("ChatFilter could not open " + path, exception);
        }
    }

    private void loadFile() {
        Path path = resolvePath();
        if (Files.notExists(path)) {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, "# one pattern per line\n", StandardCharsets.UTF_8);
            } catch (IOException exception) {
                CheatClient.LOGGER.warn("ChatFilter could not create " + path, exception);
            }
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
            filters.set(lines);
            fileStamp = stamp;
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("ChatFilter could not read " + path, exception);
        }
    }
}
