package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** Prefixes every chat line with the local time. */
public class ChatTimestamp extends Module {
    private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static ChatTimestamp INSTANCE;

    private final BoolSetting seconds = add(new BoolSetting("Seconds", false));
    private final BoolSetting brackets = add(new BoolSetting("Brackets", true));
    private final ColorSetting color = add(new ColorSetting("Color", 0xFF8A8C94));

    public ChatTimestamp() {
        super("ChatTimestamp", "Adds the local time to every chat line", Category.MISC);
        INSTANCE = this;
    }

    /** @return the message with a time prefix, or the original message when the module is off */
    public static Text apply(Text message) {
        ChatTimestamp module = INSTANCE;
        if (module == null || !module.isEnabled()) {
            return message;
        }

        String stamp = (module.seconds.get() ? SECONDS : MINUTES).format(LocalTime.now());
        if (module.brackets.get()) {
            stamp = "[" + stamp + "]";
        }
        stamp += " ";

        Text prefix = Text.literal(stamp)
                .setStyle(Style.EMPTY.withColor(TextColor.fromRgb(module.color.get() & 0xFFFFFF)));
        return Text.empty().append(prefix).append(message);
    }
}
