package com.he.cheatclient.module.misc;

import com.he.cheatclient.command.ChatCommands;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.TextSetting;
import com.he.cheatclient.util.Updater;

/** Checks a public manifest for a newer build and installs it on exit. */
public class AutoUpdate extends Module {
    private static AutoUpdate INSTANCE;

    private final TextSetting manifest = add(new TextSetting("Manifest", Updater.DEFAULT_MANIFEST));
    private final BoolSetting checkOnStart = add(new BoolSetting("Check On Start", true));
    private final BoolSetting autoInstall = add(new BoolSetting("Auto Install", false));

    private boolean started;

    public AutoUpdate() {
        super("AutoUpdate", "Downloads newer builds from the release manifest", Category.MISC);
        INSTANCE = this;
    }

    public static AutoUpdate instance() {
        return INSTANCE;
    }

    public boolean autoInstall() {
        return autoInstall.get();
    }

    public String manifestUrl() {
        return manifest.get();
    }

    public void checkNow() {
        Updater.check(manifestUrl(), ChatCommands::reportUpdate);
    }

    /** Called once for every client, including when the module starts disabled. */
    public void onClientStarted() {
        onClientStarted(false);
    }

    public void onClientStarted(boolean showedResult) {
        if (started) return;
        started = true;
        if (isEnabled() && checkOnStart.get()) {
            Updater.check(manifestUrl(), autoInstall(), !showedResult, ChatCommands::reportUpdate);
        }
    }

    @Override
    public void onEnable() {
        // ConfigManager restores enabled flags before client startup. Do not bypass
        // Check On Start or accidentally initiate two checks during that restoration.
        if (started) checkNow();
    }
}
