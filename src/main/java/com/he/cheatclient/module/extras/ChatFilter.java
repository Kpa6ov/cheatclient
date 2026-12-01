package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.StringListSetting;
import net.minecraft.text.Text;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Hides or censors incoming chat lines that match one of the configured patterns. */
public class ChatFilter extends Module {
    private static ChatFilter INSTANCE;

    private final StringListSetting filters = add(new StringListSetting("Filters", List.of()));
    private final BoolSetting regex = add(new BoolSetting("Regex", false));
    private final BoolSetting caseSensitive = add(new BoolSetting("Case Sensitive", false));
    private final ModeSetting action = add(new ModeSetting("Action", "Hide", "Hide", "Censor"));

    public ChatFilter() {
        super("ChatFilter", "Hides or censors chat lines by patterns", Category.MISC);
        INSTANCE = this;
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
}
