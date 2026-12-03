package com.he.cheatclient.command;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.util.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Messages starting with "-" are handled locally and never leave the client,
 * so the server cannot see them.
 */
public final class ChatCommands {
    private static final String HELP = """
            Local commands (Tab to autocomplete):
            -friend — friends
            -acc — multiple accounts
            -cfg — config profiles
            Type a command without arguments for details.""";
    private static final String FRIEND_HELP = """
            -friend — friends (Tab to autocomplete):
            add <name> — add a friend
            remove <name> — remove a friend
            list — show all friends""";
    private static final String ACC_HELP = """
            -acc — multiple accounts (Tab to autocomplete):
            add <name> — add to the roster
            remove <name> — remove from the roster
            list — sessions and roster
            server [host:port] — set the join address
            connect [name or all] — connect accounts
            quick <name> — connect and switch
            stop [name or all] — disconnect accounts
            switch <name> — make an account active
            chat <text> — send as the active account
            chatall <text> — send as every account""";
    private static final String CFG_HELP = """
            -cfg — config profiles (Tab to autocomplete):
            save <name> — snapshot the current state
            load <name> — apply a profile
            delete <name> — remove a profile
            list — show all profiles
            next / prev — cycle profiles
            bind <server> <name> — auto-load on a server
            unbind <server> — remove a binding
            bindings — list server bindings
            auto [on/off] — toggle auto-load
            announce [on/off] — toggle autoload chat messages
            status — show the current profile state""";

    private ChatCommands() {
    }

    /** Registered on ClientSendMessageEvents.ALLOW_CHAT; false cancels sending. */
    public static boolean handle(String message) {
        String trimmed = message.trim();
        if (!trimmed.startsWith("-")) {
            return true;
        }
        String[] parts = trimmed.split("\\s+");
        switch (parts[0].toLowerCase(Locale.ROOT)) {
            case "-friend", "-f" -> friends(parts);
            case "-acc", "-multi", "-account" -> accounts(parts);
            case "-cfg", "-config", "-profile" -> configs(parts);
            case "-update", "-up" -> updates(parts);
            case "-help" -> reply(HELP);
            default -> reply("Unknown command. Try -help");
        }
        return false;
    }

    private static void updates(String[] parts) {
        String action = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
        switch (action) {
            case "install" -> {
                String result = com.he.cheatclient.util.Updater.download();
                reply(result);
                if (com.he.cheatclient.util.Updater.staged()) {
                    printChanges();
                    com.he.cheatclient.module.misc.AutoUpdate module =
                            CheatClient.MODULES == null ? null
                                    : CheatClient.MODULES.get(com.he.cheatclient.module.misc.AutoUpdate.class);
                    if (module != null && module.autoInstall()) {
                        com.he.cheatclient.util.Updater.applyOnExit();
                        reply("Установка запущена: файл сменится после закрытия игры");
                    }
                }
            }
            case "notes", "changes" -> printChanges();
            default -> {
                reply("Версия: " + com.he.cheatclient.util.Updater.currentVersion()
                        + " · проверяю обновление...");
                com.he.cheatclient.module.misc.AutoUpdate module =
                        CheatClient.MODULES == null ? null
                                : CheatClient.MODULES.get(com.he.cheatclient.module.misc.AutoUpdate.class);
                if (module != null) {
                    module.checkNow();
                } else {
                    com.he.cheatclient.util.Updater.check(
                            com.he.cheatclient.util.Updater.DEFAULT_MANIFEST, ChatCommands::reply);
                }
            }
        }
    }

    /** Change lines of the newest build, one chat line each. */
    private static void printChanges() {
        java.util.List<String> changes = com.he.cheatclient.util.Updater.pendingChanges();
        if (changes.isEmpty()) {
            changes = com.he.cheatclient.util.Updater.latestChanges();
        }
        if (changes.isEmpty()) {
            reply("Список изменений не опубликован для этой версии");
            return;
        }
        reply("Изменения в " + com.he.cheatclient.util.Updater.latestVersion() + ":");
        for (String change : changes) {
            reply(" • " + change);
        }
    }

    private static void accounts(String[] parts) {
        Multiacc multiacc = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(Multiacc.class);
        if (multiacc == null) {
            reply("Multiacc unavailable");
            return;
        }
        if (!multiacc.isEnabled()) {
            reply("Enable Multiacc in the ClickGUI first");
            return;
        }
        if (parts.length < 2) {
            reply(ACC_HELP);
            return;
        }
        String action = parts[1].toLowerCase(Locale.ROOT);
        String argument = join(parts, 2);
        switch (action) {
            case "add" -> reply(multiacc.addAccount(argument));
            case "remove" -> reply(multiacc.removeAccount(argument));
            case "list" -> reply(multiacc.status());
            case "server" -> reply(multiacc.server(argument));
            case "connect" -> reply(multiacc.connect(argument));
            case "quick" -> reply(multiacc.connectAndSwitch(argument));
            case "stop" -> reply(multiacc.stop(argument));
            case "switch", "play" -> reply(multiacc.switchAccount(argument));
            case "chat" -> reply(multiacc.chat(argument, false));
            case "chatall" -> reply(multiacc.chat(argument, true));
            default -> reply(ACC_HELP);
        }
    }

    private static void configs(String[] parts) {
        if (CheatClient.CONFIG == null) {
            reply("Configs unavailable");
            return;
        }
        if (parts.length < 2) {
            reply(CFG_HELP);
            return;
        }
        String action = parts[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "save", "create", "capture" -> {
                if (parts.length < 3) {
                    reply("Usage: -cfg save <name>");
                    return;
                }
                reply(CheatClient.CONFIG.saveProfile(join(parts, 2)));
            }
            case "load", "use" -> {
                if (parts.length < 3) {
                    reply("Usage: -cfg load <name>");
                    return;
                }
                reply(CheatClient.CONFIG.loadProfile(join(parts, 2)));
            }
            case "delete", "remove" -> {
                if (parts.length < 3) {
                    reply("Usage: -cfg delete <name>");
                    return;
                }
                reply(CheatClient.CONFIG.deleteProfile(join(parts, 2)));
            }
            case "list", "profiles" -> listProfiles();
            case "next" -> reply(CheatClient.CONFIG.cycleProfile(1));
            case "prev", "previous" -> reply(CheatClient.CONFIG.cycleProfile(-1));
            case "bind" -> {
                if (parts.length < 4) {
                    reply("Usage: -cfg bind <server> <profile>");
                    return;
                }
                reply(CheatClient.CONFIG.bindServer(parts[2], join(parts, 3)));
            }
            case "unbind" -> {
                if (parts.length < 3) {
                    reply("Usage: -cfg unbind <server>");
                    return;
                }
                reply(CheatClient.CONFIG.unbindServer(parts[2]));
            }
            case "bindings" -> listBindings();
            case "auto" -> {
                boolean value = parts.length < 3
                        ? !CheatClient.CONFIG.profileAutoLoad()
                        : parseOn(parts[2], CheatClient.CONFIG.profileAutoLoad());
                CheatClient.CONFIG.setProfileAutoLoad(value);
                reply("AutoLoad " + (value ? "on" : "off"));
            }
            case "announce" -> {
                boolean value = parts.length < 3
                        ? !CheatClient.CONFIG.profileAnnounce()
                        : parseOn(parts[2], CheatClient.CONFIG.profileAnnounce());
                CheatClient.CONFIG.setProfileAnnounce(value);
                reply("Announce " + (value ? "on" : "off"));
            }
            case "status" -> {
                String active = CheatClient.CONFIG.activeProfile();
                StringBuilder text = new StringBuilder("Profiles:");
                text.append("\nActive: ").append(active.isEmpty() ? "none" : active);
                text.append("\nAutoLoad: ").append(CheatClient.CONFIG.profileAutoLoad() ? "on" : "off");
                text.append("\nAnnounce: ").append(CheatClient.CONFIG.profileAnnounce() ? "on" : "off");
                text.append("\nBindings: ").append(CheatClient.CONFIG.serverBindings().size());
                reply(text.toString());
            }
            default -> reply(CFG_HELP);
        }
    }

    private static void listProfiles() {
        List<String> names = CheatClient.CONFIG.profiles();
        if (names.isEmpty()) {
            reply("No profiles yet. Save one with -cfg save <name>");
            return;
        }
        String active = CheatClient.CONFIG.activeProfile();
        StringBuilder text = new StringBuilder("Profiles (").append(names.size()).append("):");
        for (String name : names) {
            text.append("\n• ").append(name);
            if (name.equals(active)) {
                text.append(" (active)");
            }
        }
        reply(text.toString());
    }

    private static void listBindings() {
        Map<String, String> bindings = CheatClient.CONFIG.serverBindings();
        if (bindings.isEmpty()) {
            reply("No server bindings");
            return;
        }
        StringBuilder text = new StringBuilder("Server bindings (").append(bindings.size()).append("):");
        new TreeMap<>(bindings).forEach((server, profile) ->
                text.append("\n• ").append(server).append(" -> ").append(profile));
        reply(text.toString());
    }

    private static boolean parseOn(String raw, boolean fallback) {
        if (raw.equalsIgnoreCase("on") || raw.equalsIgnoreCase("true") || raw.equals("1")) {
            return true;
        }
        if (raw.equalsIgnoreCase("off") || raw.equalsIgnoreCase("false") || raw.equals("0")) {
            return false;
        }
        return fallback;
    }

    private static String join(String[] parts, int from) {
        return parts.length <= from ? "" : String.join(" ", Arrays.copyOfRange(parts, from, parts.length));
    }

    private static void friends(String[] parts) {
        if (parts.length < 2) {
            reply(FRIEND_HELP);
            return;
        }
        String action = parts[1].toLowerCase(Locale.ROOT);
        if (action.equals("list")) {
            listFriends();
            return;
        }
        if (parts.length < 3) {
            reply(FRIEND_HELP);
            return;
        }
        String name = parts[2];
        if (action.equals("add")) {
            reply(Friends.add(name) ? "Added friend " + name : name + " is already a friend");
        } else if (action.equals("remove")) {
            reply(Friends.remove(name) ? "Removed friend " + name : name + " is not a friend");
        } else {
            reply(FRIEND_HELP);
            return;
        }
        CheatClient.CONFIG.save();
    }

    private static void listFriends() {
        List<String> names = Friends.all();
        if (names.isEmpty()) {
            reply("Friends: none\nAdd one with -friend add <name>");
            return;
        }
        StringBuilder text = new StringBuilder("Friends (").append(names.size()).append("):");
        for (String name : names) {
            text.append("\n• ").append(name);
        }
        reply(text.toString());
    }

    /**
     * Every line becomes its own chat message: a single message with "\n" is
     * rendered as one long line and is hard to read. The first line carries the
     * prefix, the rest are indented so the reply reads as one block.
     */
    public static void reply(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.inGameHud == null || message == null) {
            return;
        }
        boolean first = true;
        for (String raw : message.split("\\R", -1)) {
            String line = raw.stripTrailing();
            if (line.isEmpty()) {
                continue;
            }
            Text text;
            if (first) {
                text = Text.literal("[CheatClient] ").formatted(Formatting.GRAY)
                        .append(Text.literal(line));
                first = false;
            } else {
                text = Text.literal("  ").append(Text.literal(line));
            }
            client.inGameHud.getChatHud().addMessage(text);
        }
    }
}
