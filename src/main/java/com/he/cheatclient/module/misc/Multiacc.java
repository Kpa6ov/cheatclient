package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.MultiaccScreen;
import com.he.cheatclient.multi.GameSession;
import com.he.cheatclient.multi.MultiSessionManager;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.StringListSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.client.network.ServerInfo;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Runs several offline accounts in one client. Only the active account renders and
 * receives ticks; background accounts keep their connection, chunks and AntiAFK.
 */
public class Multiacc extends Module {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    /** Not connected to any server. */
    public static final int OFFLINE_COLOR = 0xFF7A7A82;
    /** Online, but on a different server than the active account. */
    public static final int OTHER_SERVER_COLOR = 0xFFE0C05A;
    /** Online on the same server as the active account. */
    public static final int SAME_SERVER_COLOR = 0xFF6BD98A;

    public final StringListSetting accounts = add(
            new StringListSetting("Accounts", List.of()).editable(false));
    public final TextSetting server = add(new TextSetting("Server", ""));
    public final KeybindSetting menuKey = add(new KeybindSetting("Menu Key", GLFW.GLFW_KEY_RIGHT_CONTROL));
    public final KeybindSetting chatKey = add(new KeybindSetting("Chat Key", GLFW.GLFW_KEY_RIGHT_ALT));
    public final BoolSetting autoRespawn = add(new BoolSetting("Auto Respawn", true));
    public final BoolSetting backgroundAntiAfk = add(new BoolSetting("Background AntiAFK", true));
    public final NumberSetting backgroundViewDistance = add(new NumberSetting("Background View Distance", 3, 1, 16, 1));

    private final MultiSessionManager manager = new MultiSessionManager();

    public Multiacc() {
        super("Multiacc", "Several offline accounts in one window; switch without reconnecting", Category.MULTIACC);
        MultiSessionManager.INSTANCE = manager;
    }

    public MultiSessionManager manager() {
        return manager;
    }

    @Override
    public void onEnable() {
        manager.adoptCurrent();
    }

    @Override
    public void onDisable() {
        // Background accounts stop; the active connection stays until the user disconnects.
        manager.stopBackground();
    }

    @Override
    public void onTick() {
        manager.adoptCurrent();
        manager.tick();
    }

    @Override
    public boolean onModuleRightClick() {
        mc.setScreen(new MultiaccScreen());
        return true;
    }

    public String help() {
        return "add|remove|list|server|connect|quick|stop|switch|chat|chatall";
    }

    public String addAccount(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            return "Name must be 3-16 letters, digits or _";
        }
        if (accounts.get().size() >= 5) {
            return "Max 5 accounts";
        }
        if (findAccount(name) != null) {
            return name + " is already in the roster";
        }
        List<String> names = new ArrayList<>(accounts.get());
        names.add(name);
        accounts.set(names);
        CheatClient.CONFIG.save();
        return "Added " + name;
    }

    public String removeAccount(String name) {
        if (manager.find(name) != null) {
            return "Disconnect " + name + " first";
        }
        List<String> names = new ArrayList<>(accounts.get());
        String existing = findAccount(name);
        if (existing == null) {
            return name + " is not in the roster";
        }
        names.remove(existing);
        accounts.set(names);
        CheatClient.CONFIG.save();
        return "Removed " + existing;
    }

    public String server(String address) {
        if (address == null || address.isBlank()) {
            String current = currentAddress();
            return current.isBlank() ? "Server is not set" : "Server: " + current;
        }
        server.set(address);
        CheatClient.CONFIG.save();
        return "Server: " + address;
    }

    public String connect(String target) {
        String address = currentAddress();
        if (address.isBlank()) {
            return "Set server first: -acc server <host:port>";
        }
        if (target == null || target.isBlank() || target.equalsIgnoreCase("all")) {
            if (accounts.get().isEmpty()) {
                return "Roster is empty: -acc add <name>";
            }
            int started = 0;
            String failure = null;
            for (String name : accounts.get()) {
                if (manager.find(name) != null) {
                    continue;
                }
                String result = manager.connect(name, address);
                if (result.startsWith("Connecting")) {
                    started++;
                } else {
                    failure = result;
                }
            }
            if (failure != null) {
                return failure;
            }
            return started == 0 ? "All accounts are already connected" : "Connecting " + started + " account(s)";
        }
        String existing = findAccount(target);
        if (existing == null) {
            return "Not in roster: " + target;
        }
        return manager.connect(existing, address);
    }

    public String stop(String target) {
        if (target == null || target.isBlank() || target.equalsIgnoreCase("all")) {
            manager.stopAll();
            return "All accounts stopped";
        }
        return manager.stop(target);
    }

    public String switchAccount(String target) {
        return manager.switchTo(target);
    }

    /** Connects the account and switches to it as soon as its world is ready. */
    public String connectAndSwitch(String target) {
        if (target == null || target.isBlank()) {
            return "Usage: -acc quick <name>";
        }
        String address = currentAddress();
        if (address.isBlank()) {
            return "Set server first: -acc server <host:port>";
        }
        String existing = findAccount(target);
        if (existing == null) {
            return "Not in roster: " + target;
        }
        return manager.connectAndSwitch(existing, address);
    }

    public String chat(String text, boolean all) {
        return manager.chat(text, all);
    }

    public String status() {
        StringBuilder text = new StringBuilder();
        List<GameSession> sessions = sessions();
        if (sessions.isEmpty()) {
            text.append("Accounts: none connected");
        } else {
            text.append("Accounts (").append(sessions.size()).append("):");
            GameSession active = manager.active();
            for (GameSession session : sessions) {
                text.append("\n• ").append(session.name);
                if (session == active) {
                    text.append(" (active)");
                } else if (session.playable()) {
                    text.append(" (online)");
                } else {
                    text.append(" (loading)");
                }
            }
        }
        List<String> roster = accounts.get();
        text.append("\nRoster (").append(roster.size()).append("): ");
        text.append(roster.isEmpty() ? "empty" : String.join(", ", roster));
        return text.toString();
    }

    public List<GameSession> sessions() {
        return manager.sessions;
    }

    /** Gray offline, yellow on another server, green on the active account's server. */
    public int colorOf(GameSession session) {
        if (session == null || !session.playable()) {
            return OFFLINE_COLOR;
        }
        GameSession active = manager.active();
        String here = active != null && active.address != null && !active.address.isBlank()
                ? active.address
                : currentAddress();
        String there = session.address == null ? "" : session.address;
        return here.isBlank() || !here.equalsIgnoreCase(there) ? OTHER_SERVER_COLOR : SAME_SERVER_COLOR;
    }

    private String findAccount(String name) {
        for (String account : accounts.get()) {
            if (account.equalsIgnoreCase(name)) {
                return account;
            }
        }
        return null;
    }

    public String currentAddress() {
        if (!server.get().isBlank()) {
            return server.get().trim();
        }
        ServerInfo info = mc.getCurrentServerEntry();
        return info != null ? info.address : "";
    }
}
