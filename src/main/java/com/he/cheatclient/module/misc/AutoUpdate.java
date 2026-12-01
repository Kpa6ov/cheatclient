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

    private boolean checkedThisSession;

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

    public void checkNow() {
        Updater.check(manifest.get(), ChatCommands::reply);
    }

    /** Called once after the modules and config are ready. */
    public void onClientStarted() {
        if (checkedThisSession || !checkOnStart.get()) {
            return;
        }
        checkedThisSession = true;
        checkNow();
    }

    @Override
    public void onEnable() {
        checkNow();
    }

    @Override
    public void onDisable() {
        checkedThisSession = false;
    }
}
