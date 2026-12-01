package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.ModeSetting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Selector for {@link com.he.cheatclient.config.ConfigManager} snapshots. The
 * ModeSetting is the UI: cycling it in the ClickGUI applies the profile, and the
 * two keybinds do the same without opening the GUI.
 */
public class Profiles extends Module {
    public static Profiles INSTANCE;

    private final ModeSetting profile = add(new ModeSetting("Profile", "None", "None"));
    private final KeybindSetting next = add(new KeybindSetting("Next", GLFW.GLFW_KEY_RIGHT_BRACKET));
    private final KeybindSetting previous = add(new KeybindSetting("Previous", GLFW.GLFW_KEY_LEFT_BRACKET));
    private final BoolSetting autoLoad = add(new BoolSetting("AutoLoad", true));
    private final BoolSetting announce = add(new BoolSetting("Announce", true));

    private boolean suppress;

    public Profiles() {
        super("Profiles", "Named hvh configs with per-server auto-load", Category.MISC);
        INSTANCE = this;
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (suppress) {
            return;
        }
        String selected = profile.get();
        if (selected.equals("None")) {
            if (!CheatClient.CONFIG.activeProfile().isEmpty()) {
                CheatClient.CONFIG.clearActive();
            }
            return;
        }
        if (!selected.equalsIgnoreCase(CheatClient.CONFIG.activeProfile())) {
            if (!CheatClient.CONFIG.hasProfile(selected)) {
                // The file was removed outside the game; reset instead of retrying every tick.
                setActive("None");
                if (announce.get()) {
                    ChatCommands.reply("Profile " + selected + " is missing");
                }
                return;
            }
            String result = CheatClient.CONFIG.loadProfile(selected);
            if (announce.get()) {
                ChatCommands.reply(result);
            }
        }
    }

    /** Keybinds are global: they work even when the ClickGUI is closed. */
    public static boolean handleKey(int key) {
        Profiles profiles = INSTANCE;
        if (profiles == null || !profiles.isEnabled()) {
            return false;
        }
        if (profiles.next.isBound() && key == profiles.next.get()) {
            ChatCommands.reply(CheatClient.CONFIG.cycleProfile(1));
            return true;
        }
        if (profiles.previous.isBound() && key == profiles.previous.get()) {
            ChatCommands.reply(CheatClient.CONFIG.cycleProfile(-1));
            return true;
        }
        return false;
    }

    public void refreshModes() {
        if (CheatClient.CONFIG == null) {
            return;
        }
        List<String> names = new ArrayList<>();
        names.add("None");
        names.addAll(CheatClient.CONFIG.profiles());
        suppress = true;
        profile.setModes(names.toArray(new String[0]));
        suppress = false;
    }

    public void setActive(String name) {
        suppress = true;
        profile.set(name);
        suppress = false;
    }

    public String selected() {
        return profile.get();
    }

    public boolean autoLoad() {
        return autoLoad.get();
    }

    public void setAutoLoad(boolean value) {
        autoLoad.set(value);
    }

    public boolean announce() {
        return announce.get();
    }
}
